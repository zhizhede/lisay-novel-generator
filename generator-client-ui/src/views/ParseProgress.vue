<!--
  ParseProgress.vue（M2.8）

  进度页 + 审核交互合并。
  - SSE 实时进度（断线重放 lastSequenceNo）
  - 30s 倒计时
  - 章节列表 + 审核指令面板（MERGE/SPLIT/RENAME/DELETE/APPROVE）
-->
<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatDotRound, VideoPlay, Check, Delete, EditPen, Rank, Scissor } from '@element-plus/icons-vue'
import {
  getParseJob,
  streamParse,
  submitParseReview,
  confirmParseReview,
  type ParseJobDetail,
  type ParseSseEvent,
  type ChapterInstruction,
  type ChapterInstructionType,
} from '@/api/parser'

const route = useRoute()
const router = useRouter()
const jobId = computed(() => Number(route.params.jobId))

// ──── 任务详情 ────
const job = ref<ParseJobDetail | null>(null)
async function loadJob() {
  try {
    job.value = await getParseJob(jobId.value)
  } catch (e) {
    ElMessage.error('加载任务失败')
  }
}

// ──── SSE 订阅 ────
const events = ref<Array<{ time: string; event: string; message: string; seq: number }>>([])
let lastSequenceNo = 0
let abortFn: (() => void) | null = null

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
  // 刷新任务详情（阶段/进度可能变了）
  void loadJob()
}

function connect() {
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

// ──── 生命周期 ────
onMounted(async () => {
  await loadJob()
  connect()
})
onBeforeUnmount(() => {
  if (abortFn) abortFn()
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
  </div>
</template>

<style scoped>
.parse-progress { max-width: 1440px; margin: 0 auto; }
.status-card { margin-bottom: 16px; background: linear-gradient(135deg, #f5f7fa 0%, #e8eef7 100%); }
.label { font-size: 12px; color: #909399; margin-bottom: 4px; }
.value { font-size: 14px; font-weight: 600; }
.countdown { display: flex; align-items: center; gap: 6px; color: #e6a23c; font-weight: 600; }
.event-list { max-height: 320px; overflow-y: auto; }
.event-item { display: flex; gap: 8px; padding: 4px 8px; font-size: 13px; border-bottom: 1px dashed #eee; align-items: center; }
.event-item .time { color: #909399; min-width: 80px; }
.event-item .msg { flex: 1; }
.event-item .seq { color: #c0c4cc; font-size: 12px; }
</style>