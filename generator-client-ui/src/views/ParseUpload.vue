<!--
  ParseUpload.vue（M2.8）

  上传页 + 任务列表合并。
  - 上传：拖选 TXT + 项目选择 + 启动
  - 列表：所有解析任务（含状态/进度）
-->
<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { UploadFilled, Document, VideoPlay, Refresh, CircleClose, Delete } from '@element-plus/icons-vue'
import {
  uploadParse,
  listParseJobs,
  getParseJob,
  type ParseJobDetail,
  type ParseStage,
} from '@/api/parser'
import { listMyProjects } from '@/api/my-novel'

const router = useRouter()

// ──── 项目列表 ────
interface Project {
  id: number
  name: string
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

// ──── 上传表单 ────
const file = ref<File | null>(null)
const reviewTimeout = ref(30)
const enableRag = ref(true)
const uploading = ref(false)
const dragOver = ref(false)

function onFileChange(uploadFile: { raw?: File }) {
  if (uploadFile?.raw) {
    file.value = uploadFile.raw
  }
}
function onDrop(e: DragEvent) {
  dragOver.value = false
  const f = e.dataTransfer?.files?.[0]
  if (f && (f.name.endsWith('.txt') || f.type === 'text/plain')) {
    file.value = f
  } else {
    ElMessage.warning('请上传 .txt 文件')
  }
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
    const jobId = await uploadParse({
      file: file.value,
      projectId: projectId.value,
      reviewTimeoutSeconds: reviewTimeout.value,
      enableRag: enableRag.value,
    })
    ElMessage.success(`解析任务已启动，jobId=${jobId}`)
    await loadJobs()
    router.push(`/client/parse/progress/${jobId}`)
  } catch (e: unknown) {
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

function viewProgress(jobId: number) {
  router.push(`/client/parse/progress/${jobId}`)
}
function viewResult(jobId: number) {
  router.push(`/client/parse/result/${jobId}`)
}
async function refreshJob(jobId: number) {
  await getParseJob(jobId)
  await loadJobs()
}
async function deleteJobLocal(jobId: number) {
  // 简化：仅前端隐藏（实际 DELETE 留 M2.9 集成测试）
  jobs.value = jobs.value.filter((j) => j.job.id !== jobId)
  ElMessage.success(`已从列表移除任务 ${jobId}（实际删除待后端 DELETE API）`)
}

onMounted(async () => {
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
    <!-- 上传卡片 -->
    <el-card class="upload-card" shadow="hover">
      <template #header>
        <span><el-icon><UploadFilled /></el-icon> 上传 TXT 启动解析</span>
      </template>
      <el-form label-width="120px">
        <el-form-item label="项目">
          <el-select v-model="projectId" placeholder="选择关联项目" style="width: 100%;">
            <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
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
            <el-button size="small" :icon="Refresh" @click="refreshJob(row.job.id)">刷新</el-button>
            <el-button size="small" type="danger" :icon="Delete" @click="deleteJobLocal(row.job.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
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