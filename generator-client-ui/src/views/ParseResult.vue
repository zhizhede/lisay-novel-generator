<!--
  ParseResult.vue（M2.8）

  结果页：展示章纲列表 + 人物列表 + 全书大纲（如果有）。

  路由：
  - /client/parse/result         → 任务选择器（无 jobId 参数时）
  - /client/parse/result/:jobId  → 指定任务的解析结果详情

  设计要点：
  - 顶部接入 ParseTabs，三个页面（上传/进度/结果）互相独立、随时可跳转
  - 无 jobId 时不再强制跳回上传页，而是显示任务选择器（解决"误认为只有上传页面需要展示"的问题）
-->
<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, User, Reading, Refresh, Delete } from '@element-plus/icons-vue'
import {
  getParseJob,
  listParseJobs,
  deleteParseJob,
  type ParseJobDetail,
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
// 一律用 string 处理（novel_parse_job 主键为自增 BIGINT，位数不固定，不能用雪花 ID 的 \d{10,20} 假设）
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
    console.warn('[ParseResult] 加载任务列表失败', e)
  } finally {
    jobsLoading.value = false
  }
}
function goJob(id: JobId) {
  router.push(`/client/parse/result/${id}`)
}

// ──── 任务详情 ────
const job = ref<ParseJobDetail | null>(null)
const loading = ref(false)

async function load() {
  if (!hasJobId.value) return
  loading.value = true
  try {
    job.value = await getParseJob(jobId.value)
  } catch (e) {
    ElMessage.error('加载结果失败')
  } finally {
    loading.value = false
  }
}

const successChapters = computed(() =>
  (job.value?.chapters || []).filter((c) => c.outlineStatus === 2).length,
)
const failedChapters = computed(() =>
  (job.value?.chapters || []).filter((c) => c.outlineStatus === 3).length,
)

const importanceLabels = ['路人', '配角', '主角', '核心']

async function deleteCurrentJob() {
  if (!hasJobId.value || !job.value) return
  try {
    await ElMessageBox.confirm(
      `确定要软删除任务 ${jobId.value} 吗？此操作不可撤销（数据库唯一约束将释放）。`,
      '确认删除', { type: 'warning' })
  } catch { return }
  try {
    await deleteParseJob(jobId.value)
    ElMessage.success(`任务 ${jobId.value} 已删除`)
    router.push('/client/parse/result')
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : String(e)
    ElMessage.error('删除失败：' + msg)
  }
}

onMounted(async () => {
  if (!isLoggedIn.value) return
  if (hasJobId.value) {
    await load()
  } else {
    await loadJobs()
  }
})

watch(() => route.params.jobId, async (newVal) => {
  if (newVal === undefined || newVal === '') {
    await loadJobs()
  } else {
    await load()
  }
})
</script>

<template>
  <div class="parse-result">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <!-- 顶部 Tab：上传 / 进度 / 结果 互相跳转 -->
    <ParseTabs active="result" :job-id="hasJobId ? jobId : null" />

    <!-- 任务选择器（无 jobId 时显示） -->
    <el-card v-if="!hasJobId" class="selector-card" shadow="hover">
      <template #header>
        <div style="display: flex; justify-content: space-between; align-items: center;">
          <span><el-icon><Document /></el-icon> 选择一个解析任务查看结果</span>
          <el-button :icon="Refresh" size="small" @click="loadJobs" :loading="jobsLoading">刷新</el-button>
        </div>
      </template>
      <el-alert type="info" :closable="false" style="margin-bottom: 12px;">
        列表只展示已完成的解析任务；如需查看正在进行的任务，请点击上方"进度"标签。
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
        <el-table-column label="章节" width="80">
          <template #default="{ row }">{{ row.job.totalChapters || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140">
          <template #default="{ row }">
            <el-button size="small" type="success" :disabled="row.job.stage !== 'COMPLETED'" @click.stop="goJob(row.job.id)">
              查看结果
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 详情页（有 jobId 时） -->
    <template v-else>
      <el-card v-if="job" class="header-card" shadow="hover">
        <el-row :gutter="16" align="middle">
          <el-col :span="7">
            <div class="stat">
              <el-icon :size="28" color="#67c23a"><Document /></el-icon>
              <div>
                <div class="label">章纲完成</div>
                <div class="value">{{ successChapters }} / {{ job.chapters?.length || 0 }}</div>
                <div v-if="failedChapters > 0" class="error">失败 {{ failedChapters }}</div>
              </div>
            </div>
          </el-col>
          <el-col :span="7">
            <div class="stat">
              <el-icon :size="28" color="#409eff"><User /></el-icon>
              <div>
                <div class="label">人物抽取</div>
                <div class="value">{{ job.characters?.length || 0 }} 个</div>
              </div>
            </div>
          </el-col>
          <el-col :span="6">
            <div class="stat">
              <el-icon :size="28" color="#e6a23c"><Reading /></el-icon>
              <div>
                <div class="label">状态</div>
                <el-tag size="large" :type="job.job.stage === 'COMPLETED' ? 'success' : 'warning'">
                  {{ STAGE_LABELS[job.job.stage] || job.job.stage }}
                </el-tag>
              </div>
            </div>
          </el-col>
          <el-col :span="4" style="text-align: right;">
            <el-button type="danger" plain :icon="Delete" size="small" @click="deleteCurrentJob">删除任务</el-button>
          </el-col>
        </el-row>
      </el-card>

      <el-row :gutter="16" v-loading="loading">
        <!-- 章纲列表 -->
        <el-col :span="14">
          <el-card shadow="hover">
            <template #header><span><el-icon><Document /></el-icon> 章纲列表</span></template>
            <el-collapse>
              <el-collapse-item
                v-for="ch in job?.chapters || []"
                :key="ch.id"
                :title="`第 ${ch.chapterIndex} 章 ${ch.chapterTitle}`"
                :name="String(ch.id)"
              >
                <div v-if="ch.outlineContent" class="outline-content">{{ ch.outlineContent }}</div>
                <el-empty v-else-if="ch.outlineStatus === 3" description="章纲生成失败" />
                <el-empty v-else description="章纲待生成" :image-size="60" />
              </el-collapse-item>
            </el-collapse>
          </el-card>
        </el-col>

        <!-- 人物列表 -->
        <el-col :span="10">
          <el-card shadow="hover">
            <template #header><span><el-icon><User /></el-icon> 人物列表（{{ job?.characters?.length || 0 }}）</span></template>
            <el-empty v-if="!(job?.characters || []).length" description="暂无人物" />
            <div v-else class="character-list">
              <div v-for="c in job?.characters || []" :key="c.id" class="character-item">
                <div class="character-header">
                  <strong>{{ c.characterName }}</strong>
                  <el-tag size="small">{{ importanceLabels[c.importance] || '配角' }}</el-tag>
                  <el-tag v-if="c.isProtagonist" type="danger" size="small">主角</el-tag>
                </div>
                <p class="character-desc">{{ c.description || '（无描述）' }}</p>
              </div>
            </div>
          </el-card>
        </el-col>
      </el-row>
    </template>
    </template>
  </div>
</template>

<style scoped>
.parse-result { max-width: 1440px; margin: 0 auto; }
.selector-card { margin-bottom: 16px; }
.header-card { margin: 0 0 16px 0; background: linear-gradient(135deg, #f5f7fa 0%, #e8eef7 100%); }
.stat { display: flex; align-items: center; gap: 12px; }
.label { font-size: 12px; color: #909399; }
.value { font-size: 18px; font-weight: 600; color: #303133; }
.error { color: #f56c6c; font-size: 12px; }
.outline-content { white-space: pre-wrap; line-height: 1.7; color: #303133; }
.character-list { max-height: 600px; overflow-y: auto; }
.character-item { padding: 12px 0; border-bottom: 1px dashed #eee; }
.character-header { display: flex; gap: 8px; align-items: center; margin-bottom: 6px; }
.character-desc { color: #606266; font-size: 13px; margin: 0; }
</style>
