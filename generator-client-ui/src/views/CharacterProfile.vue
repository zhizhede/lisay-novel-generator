<script setup lang="ts">
/**
 * P4 角色档案生成 SSE 流式页面（2026-08-05 端到端 demo）。
 *
 * <h3>功能</h3>
 * <ul>
 *   <li>表单输入角色概念 + 留白权限 + 等级</li>
 *   <li>点击「开始生成」→ POST SSE → 5 层逐层推送实时显示</li>
 *   <li>每层显示：layer_start (灰色) → layer_done (绿色 JSON 卡片) 或 layer_failed (红色)</li>
 *   <li>最终汇总：COMPLETE/PARTIAL/FAILED + generated/total/failed 数</li>
 * </ul>
 *
 * <h3>后端</h3>
 * <p>{@code POST /api/client/novel/character-profile/generate-stream}</p>
 * <p>5 层 Skill（layer1~layer5）顺序调用，每层独立校验（ajv Schema v1-layer1~5）</p>
 */
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { generateProfileStream, type FinalStatus, type SseLayerDoneEvent } from '@/api/characterProfile'

// ============ 表单 ============
const characterConcept = ref(
  '一个 18 岁的高中男生，元气体质，跑步速度惊人，是弟弟的守护者。高中决赛因伤失败，从此再未踏足赛道。'
)
const blankPermission = ref<'CORE_LOCKED_SURFACE_LIMITED' | 'CORE_ANCHORED_SURFACE_OPEN'>(
  'CORE_LOCKED_SURFACE_LIMITED',
)
const coreType = ref<'STATIC' | 'EVOLVING'>('STATIC')
const level = ref<'L1' | 'L2' | 'L3' | 'L4'>('L1')
const workOrigin = ref('偶像梦幻祭')

// ============ 状态 ============
const isStreaming = ref(false)
const finalStatus = ref<FinalStatus | null>(null)
const generatedCount = ref(0)
const totalLayers = ref(5)
const failedCount = ref(0)

interface LayerState {
  layerNo: number
  skillCode: string
  status: 'pending' | 'streaming' | 'done' | 'failed'
  json?: string
  error?: string
  violations?: string[]
  elapsedMs?: number
  startedAt?: number
}

const layers = ref<LayerState[]>(
  Array.from({ length: 5 }, (_, i) => ({
    layerNo: i + 1,
    skillCode: `character.profile.generate.layer${i + 1}.v1`,
    status: 'pending' as const,
  })),
)

// ============ 进度 ============
const progress = computed(() => {
  const finished = layers.value.filter((l) => l.status === 'done' || l.status === 'failed').length
  return Math.round((finished / totalLayers.value) * 100)
})

// ============ 行为 ============
let abortFn: (() => void) | null = null

async function startGenerate() {
  if (!characterConcept.value.trim()) {
    ElMessage.warning('请输入角色概念')
    return
  }
  // 重置
  layers.value.forEach((l) => {
    l.status = 'pending'
    l.json = undefined
    l.error = undefined
    l.violations = undefined
    l.elapsedMs = undefined
    l.startedAt = undefined
  })
  finalStatus.value = null
  generatedCount.value = 0
  failedCount.value = 0
  isStreaming.value = true

  abortFn = generateProfileStream(
    {
      characterConcept: characterConcept.value,
      blankPermission: blankPermission.value,
      coreType: coreType.value,
      level: level.value,
      workOrigin: workOrigin.value,
    },
    {
      onLayerStart: (e) => {
        const layer = layers.value[e.layerNo - 1]
        layer.status = 'streaming'
        layer.startedAt = Date.now()
      },
      onLayerDone: (e: SseLayerDoneEvent) => {
        const layer = layers.value[e.layerNo - 1]
        layer.status = 'done'
        layer.json = e.json
        if (layer.startedAt) layer.elapsedMs = Date.now() - layer.startedAt
      },
      onLayerFailed: (e) => {
        const layer = layers.value[e.layerNo - 1]
        layer.status = 'failed'
        layer.error = e.error || e.violations?.join('; ') || '未知错误'
        layer.violations = e.violations
        if (layer.startedAt) layer.elapsedMs = Date.now() - layer.startedAt
      },
      onDone: (e) => {
        finalStatus.value = e.status
        generatedCount.value = e.generatedCount
        totalLayers.value = e.totalLayers
        failedCount.value = e.failedCount
        isStreaming.value = false
        if (e.status === 'COMPLETE') ElMessage.success('5 层全部生成成功')
        else if (e.status === 'PARTIAL') ElMessage.warning(`部分生成成功 (${e.generatedCount}/${e.totalLayers})`)
        else ElMessage.error('生成失败')
      },
      onError: (err) => {
        isStreaming.value = false
        ElMessage.error('SSE 错误: ' + err.message)
      },
    },
  )
}

function cancelGenerate() {
  abortFn?.()
  isStreaming.value = false
  ElMessage.info('已取消')
}

// 复制某层 JSON 到剪贴板
async function copyJson(layer: LayerState) {
  if (!layer.json) return
  try {
    await navigator.clipboard.writeText(layer.json)
    ElMessage.success(`Layer ${layer.layerNo} JSON 已复制`)
  } catch {
    ElMessage.error('复制失败')
  }
}
</script>

<template>
  <div class="page-container">
    <el-card shadow="never" class="header-card">
      <h2>P4 角色档案生成 · SSE 流式测试</h2>
      <p class="subtitle">
        后端 <code>POST /api/client/novel/character-profile/generate-stream</code> ·
        5 层 Skill 顺序生成 · 每层 ajv 校验 · 支持断点续传 (D-13)
      </p>
    </el-card>

    <el-card shadow="never" class="form-card">
      <el-form :inline="false" label-position="top">
        <el-form-item label="角色概念 (characterConcept)">
          <el-input
            v-model="characterConcept"
            type="textarea"
            :rows="3"
            placeholder="如：18 岁男生，元气体质，跑步速度惊人..."
          />
        </el-form-item>

        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="留白权限">
              <el-select v-model="blankPermission" style="width: 100%">
                <el-option label="CORE_LOCKED_SURFACE_LIMITED（标准青年）" value="CORE_LOCKED_SURFACE_LIMITED" />
                <el-option label="CORE_ANCHORED_SURFACE_OPEN（假面人格）" value="CORE_ANCHORED_SURFACE_OPEN" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="内核类型">
              <el-select v-model="coreType" style="width: 100%">
                <el-option label="STATIC（静态）" value="STATIC" />
                <el-option label="EVOLVING（演化）" value="EVOLVING" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="角色等级">
              <el-select v-model="level" style="width: 100%">
                <el-option label="L1（核心主角）" value="L1" />
                <el-option label="L2（重要配角）" value="L2" />
                <el-option label="L3（次要配角）" value="L3" />
                <el-option label="L4（速填版）" value="L4" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="原作溯源 (workOrigin)">
          <el-input v-model="workOrigin" placeholder="如：偶像梦幻祭" />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :disabled="isStreaming" @click="startGenerate">
            {{ isStreaming ? '生成中...' : '开始生成 5 层' }}
          </el-button>
          <el-button v-if="isStreaming" @click="cancelGenerate">取消</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 进度条 -->
    <el-card v-if="finalStatus" shadow="never" class="summary-card">
      <el-row :gutter="16" align="middle">
        <el-col :span="6">
          <el-tag
            :type="finalStatus === 'COMPLETE' ? 'success' : finalStatus === 'PARTIAL' ? 'warning' : 'danger'"
            size="large"
          >
            {{ finalStatus }}
          </el-tag>
        </el-col>
        <el-col :span="18">
          <el-progress
            :percentage="progress"
            :status="finalStatus === 'COMPLETE' ? 'success' : finalStatus === 'PARTIAL' ? 'warning' : 'exception'"
          />
          <span class="summary-meta">
            {{ generatedCount }}/{{ totalLayers }} 层成功 · {{ failedCount }} 层失败
          </span>
        </el-col>
      </el-row>
    </el-card>

    <!-- 5 层卡片 -->
    <el-card
      v-for="layer in layers"
      :key="layer.layerNo"
      shadow="never"
      class="layer-card"
      :class="`layer-${layer.status}`"
    >
      <div class="layer-header">
        <div class="layer-title">
          <span class="layer-no">Layer {{ layer.layerNo }}</span>
          <code class="layer-code">{{ layer.skillCode }}</code>
          <el-tag v-if="layer.status === 'streaming'" type="info" size="small">生成中</el-tag>
          <el-tag v-else-if="layer.status === 'done'" type="success" size="small">
            ✓ 完成 {{ layer.elapsedMs ? `(${layer.elapsedMs}ms)` : '' }}
          </el-tag>
          <el-tag v-else-if="layer.status === 'failed'" type="danger" size="small">✗ 失败</el-tag>
          <el-tag v-else type="info" size="small" effect="plain">等待</el-tag>
        </div>
        <el-button
          v-if="layer.json"
          link
          type="primary"
          @click="copyJson(layer)"
        >复制 JSON</el-button>
      </div>

      <pre v-if="layer.json" class="json-viewer">{{ layer.json }}</pre>

      <div v-else-if="layer.status === 'failed'" class="error-block">
        <strong>错误：</strong> {{ layer.error }}
        <div v-if="layer.violations?.length" class="violations">
          <div v-for="(v, i) in layer.violations" :key="i">· {{ v }}</div>
        </div>
      </div>

      <div v-else-if="layer.status === 'streaming'" class="streaming-block">
        <el-icon class="is-loading"><Loading /></el-icon>
        调用 AI 中（每层约 5-15 秒）...
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.page-container {
  max-width: 1100px;
  margin: 0 auto;
  padding: 16px;
}
.header-card {
  margin-bottom: 16px;
}
.subtitle {
  color: #909399;
  font-size: 13px;
  margin: 8px 0 0;
}
.form-card {
  margin-bottom: 16px;
}
.summary-card {
  margin-bottom: 16px;
}
.summary-meta {
  font-size: 12px;
  color: #909399;
  margin-left: 12px;
}
.layer-card {
  margin-bottom: 12px;
  transition: all 0.3s;
}
.layer-card.layer-streaming {
  border-left: 3px solid #409eff;
}
.layer-card.layer-done {
  border-left: 3px solid #67c23a;
}
.layer-card.layer-failed {
  border-left: 3px solid #f56c6c;
}
.layer-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}
.layer-title {
  display: flex;
  align-items: center;
  gap: 12px;
}
.layer-no {
  font-weight: 600;
  color: #303133;
}
.layer-code {
  font-size: 12px;
  color: #909399;
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 4px;
}
.json-viewer {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 12px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.5;
  max-height: 400px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
.error-block {
  background: #fef0f0;
  border: 1px solid #fbc4c4;
  color: #f56c6c;
  padding: 12px;
  border-radius: 4px;
  font-size: 13px;
}
.violations {
  margin-top: 8px;
  font-size: 12px;
  color: #c45656;
}
.streaming-block {
  color: #909399;
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px;
}
.is-loading {
  animation: rotating 2s linear infinite;
}
@keyframes rotating {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}
</style>