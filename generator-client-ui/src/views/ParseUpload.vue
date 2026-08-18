<!--
  ParseUpload.vue（M2.8）

  上传页 + 任务列表合并。
  - 上传：拖选 TXT + 项目选择 + 启动
  - 列表：所有解析任务（含状态/进度）
  - 顶部接入 ParseTabs —— 上传 / 进度 / 结果 三个页面互相独立、随时可跳转
-->
<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { UploadFilled, Document, VideoPlay, Refresh, Delete } from '@element-plus/icons-vue'
import {
  uploadParse,
  listParseJobs,
  getParseJob,
  deleteParseJob,
  type ParseJobDetail,
  type ParseStage,
  type JobId,
} from '@/api/parser'
import { listMyProjects } from '@/api/my-novel'
import { listModels, type AiModelVO } from '@/api/ai'
import ParseTabs from '@/components/ParseTabs.vue'
import LoginGuide from '@/components/LoginGuide.vue'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
// 解析链依赖登录数据（项目/任务），匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

// ──── 项目列表 ────
interface Project {
  id: number
  // 修复：后端 NovelProjectDO 字段是 title，不是 name
  title?: string
  name?: string
}
const projects = ref<Project[]>([])
const projectId = ref<number | null>(null)
async function loadProjects() {
  try {
    const resp = await listMyProjects(1, 100)
    const data = resp as unknown as { records?: Project[] }
    projects.value = data.records || []
    if (projects.value.length > 0 && !projectId.value) {
      projectId.value = projects.value[0].id
    }
  } catch (e) {
    console.warn('[ParseUpload] 加载项目失败', e)
  }
}

// ──── 解析 AI 模型选择 ────
const models = ref<AiModelVO[]>([])
const selectedModelId = ref<number | null>(null)
async function loadModels() {
  try {
    models.value = await listModels()
    const def = models.value.find((m) => m.isDefault && m.modelType === 'CHAT')
    if (def) selectedModelId.value = def.id
    else if (models.value.length > 0) selectedModelId.value = models.value[0].id
  } catch (e) {
    console.warn('[ParseUpload] 加载模型列表失败', e)
  }
}

// ──── 上传表单 ────
const file = ref<File | null>(null)
const reviewTimeout = ref(30)
const enableRag = ref(true)
const uploading = ref(false)
const dragOver = ref(false)

/** 上传大小上限（100MB），与后端 spring.servlet.multipart.max-file-size 保持一致 */
const MAX_FILE_SIZE = 100 * 1024 * 1024

function checkFile(f: File): boolean {
  if (f.size > MAX_FILE_SIZE) {
    ElMessage.error(`文件过大（${(f.size / 1024 / 1024).toFixed(1)}MB），超过 100MB 限制，请压缩后重试`)
    return false
  }
  return true
}

function onFileChange(uploadFile: { raw?: File }) {
  const f = uploadFile?.raw
  if (f && checkFile(f)) {
    file.value = f
  }
}
function onDrop(e: DragEvent) {
  dragOver.value = false
  const f = e.dataTransfer?.files?.[0]
  if (f && (f.name.endsWith('.txt') || f.type === 'text/plain')) {
    if (checkFile(f)) {
      file.value = f
    }
  } else {
    ElMessage.warning('请上传 .txt 文件')
  }
}

/**
 * 错误响应可能包含后端返回的 code / data，
 * 用于判断"同名任务已存在"以跳转到对应任务详情。
 *
 * <p>[2026-08-19] 兼容两层错误形态：request.ts 拦截器 reject 的 Error 已挂
 * {@code code} 与 {@code response.data}（完整 Result 对象）；旧路径 / 网络层
 * Error 只有 message，退化为关键词 + jobId 正则兜底。</p>
 */
function extractDuplicateJobId(err: unknown): string | null {
  const e = err as {
    code?: number
    response?: { data?: { code?: number; message?: string } }
    message?: string
  }
  const respData = e?.response?.data
  const code = respData?.code ?? e?.code
  // 1) 有明确业务码：非 6208 直接放行（不是同名任务）
  if (code !== undefined && code !== 6208) return null // NOVEL_PARSE_DUPLICATE_FILE
  // 2) message 兜底：拿不到 code 时靠关键词判断，避免误吞其他错误
  const msg = String(respData?.message ?? e?.message ?? '')
  if (code === undefined && !/同名|jobId=/.test(msg)) return null
  // 后端 message 形如："已有同名解析任务在运行中（jobId=2085987667427332098, ...）"
  const match = msg.match(/jobId=(\d+)/)
  // 关键：返回字符串，保留 19 位精度
  return match ? match[1] : null
}

async function startParse() {
  if (!file.value) {
    ElMessage.warning('请先选择文件')
    return
  }
  if (!projectId.value) {
    ElMessage.warning('请选择项目')
    return
  }
  uploading.value = true
  try {
    // uploadParse 已通过 transformResponse 强制返回 string（雪花 ID 19 位超过 Number.MAX_SAFE_INTEGER）
    const rawJobId = await uploadParse({
      file: file.value,
      projectId: projectId.value,
      reviewTimeoutSeconds: reviewTimeout.value,
      enableRag: enableRag.value,
      // 用户指定解析 AI：null → 后端各阶段回退默认模型
      llmModelId: selectedModelId.value ?? undefined,
    })
    // 兜底再 String 一次（防上游类型漂移）
    const jobId: JobId = String(rawJobId)
    ElMessage.success(`解析任务已启动，jobId=${jobId}`)
    await loadJobs()
    router.push(`/client/parse/progress/${jobId}`)
  } catch (e: unknown) {
    // 1) 拦截同名文件重复上传：跳转到已有任务
    const dupJobId = extractDuplicateJobId(e)
    if (dupJobId) {
      try {
        await ElMessageBox.confirm(
          '当前项目已有同名解析任务（jobId=' + dupJobId + '），是否跳转到该任务的进度页？',
          '任务已存在',
          { confirmButtonText: '跳转查看', cancelButtonText: '留在上传页', type: 'info' },
        )
        router.push(`/client/parse/progress/${dupJobId}`)
      } catch {
        // 用户取消 → 留在上传页
      }
      return
    }
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('启动失败：' + msg)
  } finally {
    uploading.value = false
  }
}

// ──── 任务列表 ────
const jobs = ref<ParseJobDetail[]>([])
const loading = ref(false)
async function loadJobs() {
  loading.value = true
  try {
    const data = await listParseJobs({ page: 1, size: 20 })
    jobs.value = data as unknown as ParseJobDetail[]
  } catch (e) {
    console.warn('[ParseUpload] 加载任务失败', e)
  } finally {
    loading.value = false
  }
}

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

function viewProgress(jobId: JobId) {
  router.push(`/client/parse/progress/${jobId}`)
}
function viewResult(jobId: JobId) {
  router.push(`/client/parse/result/${jobId}`)
}
async function refreshJob(jobId: JobId) {
  await getParseJob(jobId)
  await loadJobs()
}
async function deleteJob(jobId: JobId) {
  const job = jobs.value.find((j) => j.job.id === jobId)
  const stage = job?.job.stage
  // 真正运行中（不允许删除）的 stage
  const isRunning = stage === 'UPLOADED' || stage === 'CHAPTER_SPLIT' ||
    stage === 'REVIEW_WAITING' || stage === 'CHAPTER_OUTLINE' ||
    stage === 'CHARACTER_EXTRACT' || stage === 'BOOK_OUTLINE'
  // PENDING 僵尸任务：后端允许直接删，前端给个友好提示
  const isZombie = stage === 'PENDING'

  try {
    if (isRunning) {
      // [2026-08-19 放宽] 后端已允许删除运行中任务（软删 + 置 CANCELED 停止解析）
      await ElMessageBox.confirm(
        '任务正在解析中（stage=' + stage + '），删除后将停止解析且不可恢复。\n确定删除吗？',
        '删除运行中任务',
        { confirmButtonText: '仍要删除', cancelButtonText: '取消', type: 'warning' },
      )
    } else if (isZombie) {
      await ElMessageBox.confirm(
        `任务 ${jobId} 处于 PENDING 状态（可能未真正启动），确定删除并清理吗？`,
        '清理僵尸任务', { type: 'warning' })
    } else {
      await ElMessageBox.confirm(`确定要软删除任务 ${jobId} 吗？此操作不可撤销（仅释放数据库唯一约束）。`, '确认删除', { type: 'warning' })
    }
  } catch {
    return // 用户取消
  }
  try {
    await deleteParseJob(jobId)
    ElMessage.success(`任务 ${jobId} 已删除`)
    await loadJobs()
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('删除失败：' + msg)
  }
}

onMounted(async () => {
  if (!isLoggedIn.value) return
  await loadModels()
  await loadProjects()
  await loadJobs()
})

const fileSizeText = computed(() => {
  if (!file.value) return ''
  const size = file.value.size
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
})
</script>

<template>
  <div class="parse-upload">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <!-- 顶部 Tab：上传 / 进度 / 结果 互相跳转 -->
    <ParseTabs active="upload" />

    <!-- 上传卡片 -->
    <el-card class="upload-card" shadow="hover">
      <template #header>
        <span><el-icon><UploadFilled /></el-icon> 上传 TXT 启动解析</span>
      </template>
      <el-form label-width="120px">
        <el-form-item label="项目">
          <el-select v-model="projectId" placeholder="选择关联项目" style="width: 100%;">
            <el-option v-for="p in projects" :key="p.id" :label="p.title || p.name || `项目 #${p.id}`" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="TXT 文件">
          <div
            class="dropzone"
            :class="{ 'dropzone-active': dragOver }"
            @dragover.prevent="dragOver = true"
            @dragleave="dragOver = false"
            @drop.prevent="onDrop"
          >
            <el-icon :size="32"><Document /></el-icon>
            <p v-if="!file">拖拽 .txt 到此处，或点击下方按钮选择文件</p>
            <p v-else>
              <strong>{{ file.name }}</strong>
              <span style="margin-left: 12px; color: #909399;">{{ fileSizeText }}</span>
            </p>
            <el-upload
              :auto-upload="false"
              :show-file-list="false"
              accept=".txt,text/plain"
              :on-change="onFileChange"
            >
              <el-button type="primary" plain size="small">选择文件</el-button>
            </el-upload>
          </div>
        </el-form-item>
        <el-form-item label="审核倒计时">
          <el-input-number v-model="reviewTimeout" :min="10" :max="120" :step="5" />
          <span style="margin-left: 12px; color: #909399; font-size: 13px;">秒（默认 30）</span>
        </el-form-item>
        <el-form-item label="解析 AI">
          <el-select v-model="selectedModelId" placeholder="选择解析用模型" clearable style="width: 100%;">
            <el-option
              v-for="m in models"
              :key="m.id"
              :label="`${m.modelName} (${m.modelCode})${m.isDefault ? ' · 默认' : ''}`"
              :value="m.id"
            />
          </el-select>
          <span style="margin-left: 12px; color: #909399; font-size: 13px;">切章 / 章纲 / 人物 / 全书大纲均使用该模型</span>
        </el-form-item>
        <el-form-item label="启用 RAG">
          <el-switch v-model="enableRag" />
        </el-form-item>
        <el-form-item>
          <el-button
            type="success"
            :icon="VideoPlay"
            :loading="uploading"
            :disabled="!file || !projectId"
            @click="startParse"
          >
            启动解析
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 任务列表 -->
    <el-card class="jobs-card" shadow="hover">
      <template #header>
        <div style="display: flex; justify-content: space-between; align-items: center;">
          <span><el-icon><Document /></el-icon> 我的解析任务</span>
          <el-button :icon="Refresh" size="small" @click="loadJobs" :loading="loading">刷新</el-button>
        </div>
      </template>
      <el-empty v-if="!jobs.length && !loading" description="还没有解析任务" />
      <el-table v-else :data="jobs" stripe>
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
            <el-progress :percentage="row.progress || 0" :status="row.job.stage === 'FAILED' ? 'exception' : (row.job.stage === 'COMPLETED' ? 'success' : '')" />
          </template>
        </el-table-column>
        <el-table-column label="章节" width="80">
          <template #default="{ row }">{{ row.job.totalChapters || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="240">
          <template #default="{ row }">
            <el-button v-if="row.job.stage !== 'COMPLETED'" size="small" @click="viewProgress(row.job.id)">
              进度
            </el-button>
            <el-button v-if="row.job.stage === 'COMPLETED'" size="small" type="success" @click="viewResult(row.job.id)">
              查看结果
            </el-button>
            <el-button v-if="row.job.stage === 'PENDING'" size="small" type="warning" plain @click="viewProgress(row.job.id)">
              清理
            </el-button>
            <el-button size="small" :icon="Refresh" @click="refreshJob(row.job.id)">刷新</el-button>
            <el-button size="small" type="danger" :icon="Delete" @click="deleteJob(row.job.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    </template>
  </div>
</template>

<style scoped>
.parse-upload { max-width: 1280px; margin: 0 auto; }
.upload-card, .jobs-card { margin-bottom: 16px; }
.dropzone {
  border: 2px dashed #dcdfe6;
  border-radius: 6px;
  padding: 24px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s;
}
.dropzone-active { border-color: #409eff; background: #ecf5ff; }
.dropzone p { margin: 8px 0; color: #606266; }
</style>
