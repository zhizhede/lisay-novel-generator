<!--
  ParseResult.vue（M2.8）

  结果页：展示章纲列表 + 人物列表 + 全书大纲（如果有）。
-->
<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, User, Reading, ArrowLeft } from '@element-plus/icons-vue'
import { getParseJob, type ParseJobDetail } from '@/api/parser'

const route = useRoute()
const jobId = computed(() => Number(route.params.jobId))
const job = ref<ParseJobDetail | null>(null)
const loading = ref(false)

async function load() {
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

onMounted(() => load())
</script>

<template>
  <div class="parse-result">
    <el-page-header :icon="ArrowLeft" content="返回任务列表" @back="$router.push('/client/parse/upload')" />

    <el-card v-if="job" class="header-card" shadow="hover">
      <el-row :gutter="16">
        <el-col :span="8">
          <div class="stat">
            <el-icon :size="28" color="#67c23a"><Document /></el-icon>
            <div>
              <div class="label">章纲完成</div>
              <div class="value">{{ successChapters }} / {{ job.chapters?.length || 0 }}</div>
              <div v-if="failedChapters > 0" class="error">失败 {{ failedChapters }}</div>
            </div>
          </div>
        </el-col>
        <el-col :span="8">
          <div class="stat">
            <el-icon :size="28" color="#409eff"><User /></el-icon>
            <div>
              <div class="label">人物抽取</div>
              <div class="value">{{ job.characters?.length || 0 }} 个</div>
            </div>
          </div>
        </el-col>
        <el-col :span="8">
          <div class="stat">
            <el-icon :size="28" color="#e6a23c"><Reading /></el-icon>
            <div>
              <div class="label">状态</div>
              <el-tag size="large" :type="job.job.stage === 'COMPLETED' ? 'success' : 'warning'">
                {{ job.job.stage }}
              </el-tag>
            </div>
          </div>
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
  </div>
</template>

<style scoped>
.parse-result { max-width: 1440px; margin: 0 auto; }
.header-card { margin: 16px 0; background: linear-gradient(135deg, #f5f7fa 0%, #e8eef7 100%); }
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