<!--
  ParseProgress.vue（M2.8）

  进度页 + 审核交互合并。
  - SSE 实时进度（断线重放 lastSequenceNo）
  - 30s 倒计时
  - 章节列表 + 审核指令面板（MERGE/SPLIT/RENAME/DELETE/APPROVE）

  路由：
  - /client/parse/progress         → 任务选择器（无 jobId 参数时）
  - /client/parse/progress/:jobId  → 指定任务的实时进度详情

  设计要点：
  - 顶部接入 ParseTabs，三个页面（上传/进度/结果）互相独立、随时可跳转
  - 无 jobId 时不再强制跳回上传页，而是显示任务选择器（解决"误认为只有上传页面需要展示"的问题）
-->
<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatDotRound, VideoPlay, Check, Delete, EditPen, Rank, Scissor, Document, Refresh } from '@element-plus/icons-vue'
import {
  getParseJob,
  streamParse,
  submitParseReview,
  confirmParseReview,
  listParseJobs,
  deleteParseJob,
  retryChapterOutline,
  type ParseJobDetail,
  type ParseSseEvent,
  type ChapterInstruction,
  type ChapterInstructionType,
  type ParseStage,
  type JobId,
} from '@/api/parser'
import ParseTabs from '@/components/ParseTabs.vue'
import LoginGuide from '@/components/LoginGuide.vue'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
// 解析链依赖登录数据（项目/任务），匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())
const rawJobId = computed(() => route.params.jobId)

/**
 * jobId 一律以 string 形式从 URL 参数读取 / 传给 API（novel_parse_job 主键为自增 BIGINT，
 * 位数不固定，不能用雪花 ID 的 \d{10,20} 假设，否则自增小 ID 会被误判为"无 jobId"）。
 *
 * 兜底逻辑：路由参数缺失或非纯数字串时返回空串（让调用方走"任务选择器"分支），
 * 而不是拼出 /parser/NaN/stream 让后端返回 6009。
 */
const jobId = computed<JobId | ''>(() => {
  const v = rawJobId.value
  if (v === undefined || v === null || v === '') return ''
  const s = String(v)
  return /^\d{1,20}$/.test(s) ? s : ''
})
const hasJobId = computed(() => jobId.value !== '')

const STAGE_LABELS: Record<ParseStage, string> = {
  PENDING: '待开始',
  UPLOADED: '已上传',
  CHAPTER_SPLIT: '切章中',
  REVIEW_WAITING: '待审核',
  CHAPTER_OUTLINE: '生成章纲',
  CHARACTER_EXTRACT: '抽取人物',
  BOOK_OUTLINE: '生成全书大纲',
  COMPLETED: '已完成',
  FAILED: '失败',
}
function statusTagType(stage: ParseStage): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
  if (stage === 'COMPLETED') return 'success'
  if (stage === 'FAILED') return 'danger'
  if (stage === 'CHAPTER_SPLIT' || stage === 'CHAPTER_OUTLINE' || stage === 'CHARACTER_EXTRACT' || stage === 'BOOK_OUTLINE') return 'warning'
  return 'info'
}

// ──── 任务选择器（无 jobId 时显示） ────
const jobs = ref<ParseJobDetail[]>([])
const jobsLoading = ref(false)
async function loadJobs() {
  jobsLoading.value = true
  try {
    const data = await listParseJobs({ page: 1, size: 50 })
    jobs.value = data as unknown as ParseJobDetail[]
  } catch (e) {
    console.warn('[ParseProgress] 加载任务列表失败', e)
  } finally {
    jobsLoading.value = false
  }
}
function goJob(id: number) {
  router.push(`/client/parse/progress/${id}`)
}

// ──── 任务详情 ────
const job = ref<ParseJobDetail | null>(null)
async function loadJob() {
  if (!hasJobId.value) return
  try {
    job.value = await getParseJob(jobId.value)
  } catch (e) {
    ElMessage.error('加载任务失败')
  }
}

async function deleteCurrentJob() {
  if (!hasJobId.value || !job.value) return
  const stage = job.value.job.stage
  const isRunning = stage === 'UPLOADED' || stage === 'CHAPTER_SPLIT' ||
    stage === 'REVIEW_WAITING' || stage === 'CHAPTER_OUTLINE' ||
    stage === 'CHARACTER_EXTRACT' || stage === 'BOOK_OUTLINE'
  const isZombie = stage === 'PENDING'
  try {
    if (isRunning) {
      // [2026-08-19 放宽] 后端已允许删除运行中任务（软删 + 置 CANCELED 停止解析）
      await ElMessageBox.confirm(
        '任务正在解析中（stage=' + stage + '），删除后将停止解析且不可恢复。\n确定删除吗？',
        '删除运行中任务', { confirmButtonText: '仍要删除', cancelButtonText: '取消', type: 'warning' })
    } else if (isZombie) {
      await ElMessageBox.confirm(
        `任务 ${jobId.value} 处于 PENDING 状态（可能未真正启动），确定删除并清理吗？`,
        '清理僵尸任务', { type: 'warning' })
    } else {
      await ElMessageBox.confirm(
        `确定要软删除任务 ${jobId.value} 吗？此操作不可撤销。`,
        '确认删除', { type: 'warning' })
    }
  } catch { return }
  try {
    await deleteParseJob(jobId.value)
    ElMessage.success(`任务 ${jobId.value} 已删除`)
    disconnect()
    router.push('/client/parse/progress')
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('删除失败：' + msg)
  }
}

// ──── SSE 订阅 ────
const events = ref<Array<{ time: string; event: string; message: string; seq: number }>>([])
let lastSequenceNo = 0
let abortFn: (() => void) | null = null

// 正在重试的章节 id 集合（用于禁用按钮 + 显示 loading）
const retryingChapterIds = ref<Set<number>>(new Set())

function pushEvent(evt: ParseSseEvent) {
  const message = String(evt.payload?.message || evt.payload?.status || evt.event || '')
  events.value.push({
    time: new Date().toLocaleTimeString(),
    event: evt.event,
    message,
    seq: evt.sequenceNo,
  })
  if (events.value.length > 200) {
    events.value = events.value.slice(-200)
  }
  // 更新最后接收的 sequenceNo（用于断线重连）
  lastSequenceNo = Math.max(lastSequenceNo, evt.sequenceNo || 0)

  // ──── chapter_retry 特殊处理（单章重试事件，详见 DefaultParseEventPublisher）──
  if (evt.event === 'chapter_retry') {
    const cid = Number(evt.payload?.chapterId)
    const status = String(evt.payload?.status || '')
    if (cid > 0 && (status === 'SUCCESS' || status === 'FAILED' || status === 'REJECTED')) {
      // 重试结束：移除 loading 状态 + 全量刷新任务详情（让 outlineStatus 同步）
      retryingChapterIds.value.delete(cid)
      void loadJob()
      if (status === 'SUCCESS') {
        ElMessage.success(`章节 #${evt.payload?.chapterIndex ?? cid} 重试成功`)
      } else if (status === 'FAILED') {
        ElMessage.error(`章节 #${evt.payload?.chapterIndex ?? cid} 重试仍失败：${evt.payload?.message || ''}`)
      } else if (status === 'REJECTED') {
        ElMessage.warning(`章节 #${cid} 重试被拒绝：${evt.payload?.message || ''}`)
      }
    } else if (cid > 0 && status === 'STARTED') {
      // STARTED 已通过 retryingChapterIds 提前置位，这里只追加事件流
      void loadJob()
    }
    return
  }

  // 刷新任务详情（阶段/进度可能变了）
  void loadJob()
}

function connect() {
  if (!hasJobId.value) return
  if (abortFn) abortFn()
  abortFn = streamParse(
    jobId.value,
    lastSequenceNo,
    pushEvent,
    (err) => {
      ElMessage.error('SSE 连接失败：' + err.message)
      // 5 秒后自动重连
      setTimeout(() => connect(), 5000)
    },
  )
}

function disconnect() {
  if (abortFn) {
    abortFn()
    abortFn = null
  }
}

// ──── 倒计时 ────
const countdown = ref(0)
let countdownTimer: ReturnType<typeof setInterval> | null = null
function startCountdown(seconds: number) {
  if (countdownTimer) clearInterval(countdownTimer)
  countdown.value = seconds
  countdownTimer = setInterval(() => {
    if (countdown.value > 0) countdown.value--
    else if (countdownTimer) {
      clearInterval(countdownTimer)
      countdownTimer = null
    }
  }, 1000)
}

// ──── 审核指令 ────
const instruction = ref<ChapterInstruction>({
  type: 'APPROVE',
  chapterIds: [],
  newTitle: '',
  splitPoint: '',
  remark: '',
})
const submitting = ref(false)
async function submitInstruction() {
  if (!instruction.value.type) {
    ElMessage.warning('请选择指令类型')
    return
  }
  if (instruction.value.type !== 'APPROVE' && !instruction.value.chapterIds.length) {
    ElMessage.warning('请至少选择一个章节')
    return
  }
  submitting.value = true
  try {
    const result = await submitParseReview(jobId.value, instruction.value)
    ElMessage.success(result || '指令已应用')
    // 重置表单
    instruction.value = { type: 'APPROVE', chapterIds: [], newTitle: '', splitPoint: '', remark: '' }
    await loadJob()
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('应用失败：' + msg)
  } finally {
    submitting.value = false
  }
}

async function confirmAdvance() {
  try {
    await ElMessageBox.confirm('确认推进到下一阶段（章纲生成）？', '用户确认', { type: 'info' })
  } catch { return }
  try {
    await confirmParseReview(jobId.value)
    ElMessage.success('已推进到下一阶段')
    await loadJob()
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('确认失败：' + msg)
  }
}

// ──── 单章重试（以章节为单位） ────
//
//   触发条件：仅 outlineStatus=3（失败）的章节可重试；
//   后端 POST /api/client/parser/{jobId}/chapters/{chapterId}/retry-outline
//   立即返回 202，LLM 调用在线程池异步执行。
//
//   状态同步：通过 SSE chapter_retry 事件回推 STARTED → SUCCESS/FAILED/REJECTED，
//   pushEvent() 监听该事件并自动 loadJob() 刷新该行状态。
//
//   按钮 disabled 状态：retryingChapterIds 集合跟踪正在重试的章节，
//   防止用户连点导致重复请求。

async function retryOutline(row: { id: number; chapterIndex?: number; outlineStatus?: number }) {
  if (row.outlineStatus !== 3) {
    ElMessage.warning('仅失败的章节可重试')
    return
  }
  if (retryingChapterIds.value.has(row.id)) return

  try {
    await ElMessageBox.confirm(
      `确定重试章节 #${row.chapterIndex} 的章纲生成吗？\n（异步执行，完成后会通过消息通知）`,
      '单章重试',
      {
        type: 'warning',
        confirmButtonText: '开始重试',
        cancelButtonText: '取消',
        // 修弹窗定位：Element Plus 默认不居中，弹窗会偏向页面顶部对齐。
        // 传 center: true 让弹窗视口居中（Options API 官方支持）。
        center: true,
      }
    )
  } catch { return }

  // 乐观置位：立即加入 retryingChapterIds，让按钮显示 loading
  retryingChapterIds.value.add(row.id)
  try {
    await retryChapterOutline(jobId.value, row.id)
    ElMessage.info(`章节 #${row.chapterIndex} 重试中...`)
  } catch (e: unknown) {
    // HTTP 失败：撤回 retryingChapterIds（SSE 不会到达）
    retryingChapterIds.value.delete(row.id)
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('重试请求失败：' + msg)
  }
}

// ──── 章节状态显示辅助（用于按钮 disabled 状态） ────
function isChapterRetrying(chapterId: number): boolean {
  return retryingChapterIds.value.has(chapterId)
}

// ──── 章节操作辅助 ────
const selectedChapters = ref<number[]>([])
function toggleChapter(id: number) {
  const i = selectedChapters.value.indexOf(id)
  if (i >= 0) selectedChapters.value.splice(i, 1)
  else selectedChapters.value.push(id)
}
function setInstructionType(type: ChapterInstructionType) {
  instruction.value.type = type
  instruction.value.chapterIds = type === 'APPROVE' ? [] : [...selectedChapters.value]
}
watch(selectedChapters, (val) => {
  if (instruction.value.type !== 'APPROVE') {
    instruction.value.chapterIds = [...val]
  }
})

// ──── 生命周期 / 路由参数变化响应 ────
async function enter(id: JobId) {
  disconnect()
  events.value = []
  lastSequenceNo = 0
  await loadJob()
  connect()
}

onMounted(async () => {
  if (!isLoggedIn.value) return
  if (hasJobId.value && jobId.value) {
    await enter(jobId.value)
  } else {
    // 无 jobId → 任务选择器
    await loadJobs()
  }
})

watch(() => route.params.jobId, async (newVal) => {
  if (newVal === undefined || newVal === '') {
    await loadJobs()
  } else {
    // 字符串传递，不转 Number（防 19 位 ID 丢精度）
    await enter(String(newVal))
  }
})

onBeforeUnmount(() => {
  disconnect()
  if (countdownTimer) clearInterval(countdownTimer)
})

const reviewActive = computed(() => job.value?.currentStage === 'REVIEW_WAITING')
const reviewDeadline = computed(() => {
  // 从最近的 REVIEW_WAIT 事件拿 deadline
  const last = [...events.value].reverse().find((e) => e.event === 'review_wait')
  return last ? null : null // 简化：实际可解析 deadline 字段
})
const isCompleted = computed(() => job.value?.job.stage === 'COMPLETED')
const isFailed = computed(() => job.value?.job.stage === 'FAILED')
</script>

<template>
  <div class="parse-progress">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <!-- 顶部 Tab：上传 / 进度 / 结果 互相跳转 -->
    <ParseTabs active="progress" :job-id="hasJobId ? jobId : null" />

    <!-- 任务选择器（无 jobId 时显示） -->
    <el-card v-if="!hasJobId" class="selector-card" shadow="hover">
      <template #header>
        <div style="display: flex; justify-content: space-between; align-items: center;">
          <span><el-icon><Document /></el-icon> 选择一个解析任务查看进度</span>
          <el-button :icon="Refresh" size="small" @click="loadJobs" :loading="jobsLoading">刷新</el-button>
        </div>
      </template>
      <el-alert type="info" :closable="false" style="margin-bottom: 12px;">
        没有自动跳到这里？点击上方"上传"标签可上传新文件，点击"结果"标签可查看已完成的解析结果。
      </el-alert>
      <el-empty v-if="!jobs.length && !jobsLoading" description="还没有解析任务，先去上传页启动一个吧" />
      <el-table v-else :data="jobs" stripe @row-click="(row: any) => goJob(row.job.id)" style="cursor: pointer;">
        <el-table-column label="ID" prop="job.id" width="80" />
        <el-table-column label="文件名" prop="job.fileName" show-overflow-tooltip />
        <el-table-column label="项目" prop="job.projectId" width="100" />
        <el-table-column label="阶段" width="140">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.job.stage)">{{ STAGE_LABELS[row.job.stage] || row.job.stage }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="进度" width="180">
          <template #default="{ row }">
            <el-progress :percentage="row.progress || 0" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click.stop="goJob(row.job.id)">查看进度</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 详情页（有 jobId 时） -->
    <template v-else>
      <!-- 状态条 -->
      <el-card v-if="job" class="status-card" shadow="hover">
        <el-row :gutter="16" align="middle">
          <el-col :span="4">
            <div class="label">任务 ID</div>
            <div class="value">{{ job.job.id }}</div>
          </el-col>
          <el-col :span="6">
            <div class="label">文件名</div>
            <div class="value">{{ job.job.fileName }}</div>
          </el-col>
          <el-col :span="4">
            <div class="label">阶段</div>
            <el-tag size="large">{{ job.currentStage || job.job.stage }}</el-tag>
          </el-col>
          <el-col :span="6">
            <div class="label">进度</div>
            <el-progress :percentage="job.progress || 0" />
          </el-col>
          <el-col :span="4">
            <div v-if="reviewActive" class="countdown">
              <el-icon><VideoPlay /></el-icon>
              <span>{{ countdown }}s 后自动继续</span>
            </div>
            <el-button v-else-if="isCompleted" type="success" @click="router.push(`/client/parse/result/${job.job.id}`)">
              查看结果
            </el-button>
          </el-col>
          <el-col :span="4">
            <el-button type="danger" plain :icon="Delete" size="small" @click="deleteCurrentJob">删除任务</el-button>
          </el-col>
        </el-row>
      </el-card>

      <el-row :gutter="16">
        <!-- 左侧：章节列表 -->
        <el-col :span="14">
          <el-card shadow="hover">
            <template #header>
              <span>章节列表（{{ job?.chapters?.length || 0 }}）</span>
            </template>
            <el-table :data="job?.chapters || []" stripe height="500" @selection-change="(rows: any[]) => selectedChapters = rows.map(r => r.id)">
              <el-table-column type="selection" width="40" />
              <el-table-column label="#" prop="chapterIndex" width="60" />
              <el-table-column label="标题" prop="chapterTitle" show-overflow-tooltip />
              <el-table-column label="字数" prop="charCount" width="80" />
              <el-table-column label="章纲状态" width="100">
                <template #default="{ row }">
                  <el-tag v-if="row.outlineStatus === 2" type="success" size="small">已完成</el-tag>
                  <el-tag v-else-if="row.outlineStatus === 1" type="warning" size="small">生成中</el-tag>
                  <el-tag v-else-if="row.outlineStatus === 3" type="danger" size="small">失败</el-tag>
                  <el-tag v-else size="small">待生成</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="审核" width="80">
                <template #default="{ row }">
                  <el-tag v-if="row.reviewStatus === 1" type="success" size="small">已审</el-tag>
                  <el-tag v-else-if="row.reviewStatus === 2" type="warning" size="small">已改</el-tag>
                  <el-tag v-else size="small">待审</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="100" fixed="right">
                <template #default="{ row }">
                  <!-- 仅 outlineStatus=3（失败）的章节显示重试按钮 -->
                  <el-button
                    v-if="row.outlineStatus === 3"
                    type="primary"
                    size="small"
                    plain
                    :icon="Refresh"
                    :loading="isChapterRetrying(row.id)"
                    @click.stop="retryOutline(row)"
                  >
                    {{ isChapterRetrying(row.id) ? '重试中' : '重试' }}
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-card>
        </el-col>

        <!-- 右侧：审核指令 -->
        <el-col :span="10">
          <el-card shadow="hover" class="instruction-card">
            <template #header>
              <span><el-icon><ChatDotRound /></el-icon> AI 对话框 / 审核指令</span>
            </template>
            <el-form label-width="80px">
              <el-form-item label="指令类型">
                <el-radio-group v-model="instruction.type" @change="setInstructionType">
                  <el-radio-button value="APPROVE"><el-icon><Check /></el-icon> 审核通过</el-radio-button>
                  <el-radio-button value="MERGE"><el-icon><Rank /></el-icon> 合并</el-radio-button>
                  <el-radio-button value="SPLIT"><el-icon><Scissor /></el-icon> 拆分</el-radio-button>
                  <el-radio-button value="RENAME"><el-icon><EditPen /></el-icon> 重命名</el-radio-button>
                  <el-radio-button value="DELETE"><el-icon><Delete /></el-icon> 删除</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item v-if="instruction.type === 'MERGE'" label="新标题">
                <el-input v-model="instruction.newTitle" placeholder="合并后的章节标题" />
              </el-form-item>
              <el-form-item v-if="instruction.type === 'SPLIT'" label="拆分位置">
                <el-input v-model="instruction.splitPoint" placeholder='从 "XXX" 这里切' />
              </el-form-item>
              <el-form-item v-if="instruction.type === 'RENAME'" label="新标题">
                <el-input v-model="instruction.newTitle" placeholder="新标题" />
              </el-form-item>
              <el-form-item label="备注">
                <el-input v-model="instruction.remark" type="textarea" :rows="2" placeholder="备注（可选）" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="submitting" @click="submitInstruction">应用指令</el-button>
                <el-button :icon="VideoPlay" @click="confirmAdvance">确认推进</el-button>
              </el-form-item>
            </el-form>
          </el-card>

          <el-card shadow="hover" style="margin-top: 16px;">
            <template #header>
              <span>事件流（SSE）</span>
            </template>
            <div class="event-list">
              <div v-for="(evt, idx) in events.slice(-30)" :key="idx" class="event-item">
                <span class="time">{{ evt.time }}</span>
                <el-tag size="small">{{ evt.event }}</el-tag>
                <span class="msg">{{ evt.message }}</span>
                <span class="seq">#{{ evt.seq }}</span>
              </div>
              <el-empty v-if="!events.length" description="等待 SSE 事件..." :image-size="60" />
            </div>
          </el-card>
        </el-col>
      </el-row>
    </template>
    </template>
  </div>
</template>

<style scoped>
.parse-progress { max-width: 1440px; margin: 0 auto; }
.status-card { margin-bottom: 16px; background: linear-gradient(135deg, #f5f7fa 0%, #e8eef7 100%); }
.selector-card { margin-bottom: 16px; }
.label { font-size: 12px; color: #909399; margin-bottom: 4px; }
.value { font-size: 14px; font-weight: 600; }
.countdown { display: flex; align-items: center; gap: 6px; color: #e6a23c; font-weight: 600; }
.event-list { max-height: 320px; overflow-y: auto; }
.event-item { display: flex; gap: 8px; padding: 4px 8px; font-size: 13px; border-bottom: 1px dashed #eee; align-items: center; }
.event-item .time { color: #909399; min-width: 80px; }
.event-item .msg { flex: 1; }
.event-item .seq { color: #c0c4cc; font-size: 12px; }
</style>
