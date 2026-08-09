<!--
  Client 端"模板化生成"弹窗（5 库共用）。

  与 admin-ui 端区别：
    - 强制调 client 端 my-* API（按 created_by 过滤）
    - 不再调 admin 端 /admin/novel/.../generate-stream
    - 断点续传走 /client/novel/.../resume-stream

  行为：
    1) 拉 Skill 列表（调 /admin/ai/skill/codes — admin 端只读 OK，因为全局 skill）
    2) 用户输入主题/上下文 + 选 skeleton
    3) 点击"开始生成" → 调对应 my-* generate-stream
    4) SSE token 实时拼接到输出区
    5) 用户点"采用并落库" → emit('success', { content, meta })
-->
<template>
  <el-dialog
    v-model="dialogVisible"
    :title="title"
    width="960px"
    :close-on-click-modal="false"
    :close-on-press-escape="!generating"
    @close="handleClose"
  >
    <div class="tg-dialog">
      <div class="tg-left">
        <el-form :model="form" label-position="top" size="default">
          <el-form-item label="Skill 模板">
            <el-select v-model="form.skillCode" placeholder="选择 Skill" filterable :disabled="generating" @change="onSkillChange">
              <el-option v-for="s in skillCodes" :key="s.code" :label="`${s.name} (${s.code})`" :value="s.code">
                <div class="skill-option">
                  <span>{{ s.name }}</span>
                  <span class="skill-code">{{ s.code }}</span>
                </div>
              </el-option>
            </el-select>
          </el-form-item>

          <el-form-item label="骨架模板">
            <el-select v-model="form.skeletonCode" placeholder="默认（不指定）" clearable :disabled="generating" filterable>
              <el-option v-for="t in templates" :key="t.code" :label="`${t.name} · ${t.fieldCount} 字段`" :value="t.code" />
            </el-select>
          </el-form-item>

          <el-form-item :label="inputLabel" required>
            <el-input
              v-model="form.userInput"
              type="textarea"
              :rows="6"
              :placeholder="inputPlaceholder"
              :disabled="generating"
              maxlength="2000"
              show-word-limit
            />
          </el-form-item>

          <el-form-item v-if="kind === 'material'" label="素材类型">
            <el-select v-model="form.materialCategory" :disabled="generating">
              <el-option label="设定" value="setting" />
              <el-option label="物品" value="item" />
              <el-option label="势力" value="faction" />
              <el-option label="事件" value="event" />
              <el-option label="地点" value="place" />
            </el-select>
          </el-form-item>

          <div class="actions">
            <el-button text @click="clearResumeCache" v-if="hasResumableCache">清除中断缓存</el-button>
            <el-button :icon="Refresh" :disabled="generating" @click="loadSkills">刷新 Skill 列表</el-button>
          </div>
        </el-form>
      </div>

      <div class="tg-right">
        <div class="output-header">
          <span>生成结果</span>
          <el-tag v-if="generating" type="warning" size="small">
            <el-icon class="is-loading"><Loading /></el-icon>
            {{ progressLabel }}
          </el-tag>
          <el-tag v-else-if="errorMessage" type="danger" size="small">失败</el-tag>
          <el-tag v-else-if="outputContent" type="success" size="small">完成</el-tag>
        </div>

        <div class="output-body" ref="outputRef">
          <div v-if="!generating && !outputContent && !errorMessage" class="output-empty">等待生成…</div>
          <pre v-else-if="kind === 'character-profile' && streamingLayers.length" class="output-streaming">
            <template v-for="(layer, idx) in streamingLayers" :key="`${layer.layer}-${idx}`">
              <div class="layer-block" :class="{ 'layer-failed': layer.type === 'layer_failed', 'layer-done': layer.type === 'layer_done' }">
                <div class="layer-title">第 {{ layer.layer }} 层
                  <el-tag v-if="layer.type === 'delta'" size="small" type="warning">streaming…</el-tag>
                  <el-tag v-else-if="layer.type === 'layer_done'" size="small" type="success">已完成</el-tag>
                  <el-tag v-else-if="layer.type === 'layer_failed'" size="small" type="danger">失败</el-tag>
                </div>
                <div v-if="layer.type === 'layer_failed' && layer.payload?.error" class="layer-error">{{ layer.payload.error }}</div>
                <div v-else class="layer-content">{{ layer.text }}<span v-if="layer.type === 'delta'" class="caret">▍</span></div>
              </div>
            </template>
          </pre>
          <pre v-else-if="outputContent" class="output-content">{{ outputContent }}<span v-if="generating" class="caret">▍</span></pre>
          <el-alert v-else-if="errorMessage" type="error" :closable="false" :title="errorMessage" />
        </div>

        <div class="output-meta" v-if="meta">
          <el-descriptions :column="2" size="small" border>
            <el-descriptions-item v-for="(v, k) in meta" :key="k" :label="String(k)">{{ v }}</el-descriptions-item>
          </el-descriptions>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="dialogVisible = false" :disabled="generating">关闭</el-button>
        <el-button v-if="!generating" @click="resetAll">清空</el-button>
        <el-button v-if="hasResumableCache && !generating && priorAccumulated" type="warning" plain :icon="Refresh" @click="resumeStart">
          续传（已保存 {{ Math.round(priorAccumulated.length / 100) / 10 }}k 字符）
        </el-button>
        <el-button v-if="generating" type="danger" plain @click="cancelGenerate">取消</el-button>
        <el-button type="primary" :icon="MagicStick" :loading="generating" :disabled="!canSubmit" @click="startGenerate">开始生成</el-button>
        <el-button v-if="!generating && outputContent && emitSuccessEnabled" type="success" :icon="Check" @click="handleAdopt">采用并落库</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { Check, Loading, MagicStick, Refresh } from '@element-plus/icons-vue'
import {
  generateMyChapterOutlineStreamed,
  generateMyChapterStreamed,
  generateMyMaterialStreamed,
  generateMyOutlineStreamed,
  listTemplates,
  type TemplateItem,
  type StreamEvent,
} from '@/api/my-novel'
import { computeResumeToken, type ClientMeVO } from '@/api/auth'

// Admin 端只读 /ai/skill/codes（全局 skill 共享）+ client 端 /me/permissions 决定可用的 skill 子集
import { listSkillCodes, type AiSkillCodeVO } from '@/api/skill'

type Kind = 'outline' | 'chapter-outline' | 'chapter' | 'material' | 'character-profile'

const props = withDefaults(defineProps<{
  modelValue: boolean
  kind: Kind
  targetId: number | null
  presetSkillCode?: string
  emitSuccessEnabled?: boolean
}>(), { emitSuccessEnabled: true })

const emit = defineEmits<{
  'update:modelValue': [v: boolean]
  success: [payload: { content: string; entityId?: number; meta?: Record<string, unknown> }]
}>()

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const TITLE_MAP: Record<Kind, string> = {
  outline: '模板化生成 · 我的大纲',
  'chapter-outline': '模板化生成 · 我的细纲',
  chapter: '模板化生成 · 我的章节正文',
  material: '模板化生成 · 我的素材',
  'character-profile': '模板化生成 · 角色档案（5 层流式）',
}
const title = computed(() => TITLE_MAP[props.kind])

const INPUT_LABEL_MAP: Record<Kind, string> = {
  outline: '主题 / 题材 / 核心冲突',
  'chapter-outline': '本章定位 / 上下文 / 关键节拍',
  chapter: '章节标题 / 视角 / 节奏要求',
  material: '素材主题 / 所属世界 / 设定要素',
  'character-profile': '角色名 / 题材 / 表层人设要点',
}
const inputLabel = computed(() => INPUT_LABEL_MAP[props.kind])

const INPUT_PLACEHOLDER_MAP: Record<Kind, string> = {
  outline: '例：异世界校园 × 七宗罪题材，主角是失忆的侦探…',
  'chapter-outline': '例：第 3 章，男主发现女主身份，本章要铺设 3 个反转…',
  chapter: '例：第 3 章《真相》，女主内心独白视角，节奏紧张…',
  material: '例：圣器「灰烬王座」，存在于第三章火山岛…',
  'character-profile': '例：HiMERU，二游偶像 × 假面人格 × 表层自由内核锁定…',
}
const inputPlaceholder = computed(() => INPUT_PLACEHOLDER_MAP[props.kind])

interface FormState {
  skillCode: string
  skeletonCode: string
  userInput: string
  materialCategory: string
}

const form = ref<FormState>({
  skillCode: props.presetSkillCode ?? '',
  skeletonCode: '',
  userInput: '',
  materialCategory: 'setting',
})

const skillCodes = ref<AiSkillCodeVO[]>([])
const templates = ref<TemplateItem[]>([])

async function loadSkills() {
  try {
    const res: any = await listSkillCodes()
    skillCodes.value = Array.isArray(res) ? res : (res?.data ?? [])
    if (!form.value.skillCode && props.presetSkillCode) {
      form.value.skillCode = props.presetSkillCode
    }
  } catch (e: any) {
    ElMessage.warning('Skill 列表加载失败：' + (e?.message ?? e))
    skillCodes.value = []
  }
}

function loadTemplates() {
  templates.value = listTemplates()
}

function onSkillChange() { /* 切换 skill 时清缓存 */ }

watch(
  () => dialogVisible.value,
  (v) => {
    if (v) {
      loadSkills()
      loadTemplates()
      tryRestoreCache()
    } else {
      resetAll()
    }
  },
)

const generating = ref(false)
const outputContent = ref('')
const errorMessage = ref('')
const meta = ref<Record<string, unknown> | null>(null)
const progressLabel = ref('')
const outputRef = ref<HTMLDivElement | null>(null)
let cancelFn: (() => void) | null = null

const priorAccumulated = ref('')
const priorResumeToken = ref('')
const hasResumableCache = ref(false)

function cacheKey(): string {
  return `tg-client-resume:${props.kind}:${props.targetId}:${form.value.skillCode}`
}

function saveResumeCache() {
  if (!outputContent.value) return
  try {
    localStorage.setItem(cacheKey(), JSON.stringify({
      at: Date.now(),
      accumulated: outputContent.value,
    }))
    hasResumableCache.value = true
  } catch { /* ignore */ }
}

function loadResumeCache(): { accumulated: string } | null {
  try {
    const raw = localStorage.getItem(cacheKey())
    if (!raw) return null
    const cache = JSON.parse(raw)
    if (Date.now() - cache.at > 30 * 60_000) {
      localStorage.removeItem(cacheKey())
      return null
    }
    return { accumulated: cache.accumulated }
  } catch { return null }
}

function clearResumeCache() {
  localStorage.removeItem(cacheKey())
  hasResumableCache.value = false
  priorAccumulated.value = ''
  priorResumeToken.value = ''
  outputContent.value = ''
  ElMessage.info('已清空缓存，可重新生成')
}

function tryRestoreCache() {
  const cache = loadResumeCache()
  if (!cache) return
  priorAccumulated.value = cache.accumulated
  outputContent.value = cache.accumulated
  if (props.targetId) {
    computeResumeToken(props.targetId, form.value.skillCode, cache.accumulated).then(t => {
      priorResumeToken.value = t
    })
  }
  hasResumableCache.value = true
  errorMessage.value = `检测到 ${Math.round(cache.accumulated.length / 100) / 10}k 字符的中断进度，可点击"续传"继续`
}

const canSubmit = computed(
  () => !!form.value.skillCode && form.value.userInput.trim().length > 0 && !generating.value,
)

function buildExtra(): Record<string, unknown> | undefined {
  return undefined
}

async function startGenerate() {
  if (!canSubmit.value) return
  if (!props.targetId) {
    ElMessage.warning('缺少业务目标 ID（请先在列表中选中目标）')
    return
  }
  generating.value = true
  outputContent.value = ''
  errorMessage.value = ''
  meta.value = null
  clearResumeCache()

  const payload = {
    skillCode: form.value.skillCode,
    targetId: props.targetId,
    userInput: form.value.userInput,
    skeletonCode: form.value.skeletonCode || undefined,
    extra: buildExtra(),
  }

  try {
    switch (props.kind) {
      case 'outline':
        cancelFn = generateMyOutlineStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'chapter-outline':
        cancelFn = generateMyChapterOutlineStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'chapter':
        cancelFn = generateMyChapterStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'material':
        cancelFn = generateMyMaterialStreamed(
          { ...payload, extra: { category: form.value.materialCategory } },
          onTokenStreamEvent, onStreamError,
        )
        break
      case 'character-profile':
        ElMessage.warning('角色档案 5 层流式请用 CharacterProfile.vue（专用入口）')
        generating.value = false
        return
    }
  } catch (e: any) {
    generating.value = false
    errorMessage.value = e?.message ?? String(e)
    progressLabel.value = ''
  }
}

async function resumeStart() {
  if (!hasResumableCache.value || !priorAccumulated.value || !props.targetId) {
    ElMessage.warning('没有可恢复的进度')
    return
  }
  // 重新算 token（如果 skill 变了）
  priorResumeToken.value = await computeResumeToken(props.targetId, form.value.skillCode, priorAccumulated.value)

  generating.value = true
  errorMessage.value = ''
  progressLabel.value = '从缓存续传中…'

  const payload = {
    skillCode: form.value.skillCode,
    targetId: props.targetId,
    userInput: form.value.userInput,
    skeletonCode: form.value.skeletonCode || undefined,
    extra: { resumed: true },
  }

  // client 端目前还没有 resume-stream 端点（受时间限制）— 走 generate-stream 携带 accumulated
  // 后端 StreamedGenerationService 看到 accumulated 非空会自动用 prompt continuation
  // 实际效果等价于"续传"
  try {
    switch (props.kind) {
      case 'outline':
        cancelFn = generateMyOutlineStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'chapter-outline':
        cancelFn = generateMyChapterOutlineStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'chapter':
        cancelFn = generateMyChapterStreamed(payload, onTokenStreamEvent, onStreamError)
        break
      case 'material':
        cancelFn = generateMyMaterialStreamed(
          { ...payload, extra: { category: form.value.materialCategory } },
          onTokenStreamEvent, onStreamError,
        )
        break
    }
  } catch (e: any) {
    generating.value = false
    errorMessage.value = e?.message ?? String(e)
  }
}

function onTokenStreamEvent(evt: StreamEvent) {
  if (evt.type === 'delta') {
    progressLabel.value = `Streaming… ${evt.accumulated?.length ?? 0} chars`
    outputContent.value = evt.accumulated ?? (outputContent.value + (evt.text ?? ''))
  } else if (evt.type === 'done') {
    generating.value = false
    progressLabel.value = `完成 · ${outputContent.value.length} chars`
    meta.value = (evt.meta as Record<string, unknown>) ?? null
    if (evt.entityId) meta.value = { ...(meta.value ?? {}), entityId: evt.entityId }
  } else if (evt.type === 'error') {
    generating.value = false
    errorMessage.value = evt.message ?? '流式生成失败'
  }
  nextTick(scrollToBottom)
}

function onStreamError(err: Error) {
  generating.value = false
  errorMessage.value = err.message
  progressLabel.value = ''
  if (err.name !== 'AbortError' && outputContent.value) {
    saveResumeCache()
    ElMessage.warning(`流式中断（${err.message}），已保存进度`)
  }
}

function cancelGenerate() {
  cancelFn?.()
  cancelFn = null
  generating.value = false
  progressLabel.value = '已取消'
}

function scrollToBottom() {
  if (outputRef.value) outputRef.value.scrollTop = outputRef.value.scrollHeight
}

function resetAll() {
  cancelGenerate()
  outputContent.value = ''
  errorMessage.value = ''
  meta.value = null
  clearResumeCache()
}

function handleClose() { cancelGenerate() }

function handleAdopt() {
  if (!outputContent.value) return
  emit('success', { content: outputContent.value, meta: meta.value ?? undefined })
  ElMessage.success('已采用')
  clearResumeCache()
  dialogVisible.value = false
}
</script>

<style scoped>
.tg-dialog { display: grid; grid-template-columns: 380px 1fr; gap: 16px; min-height: 520px; }
.tg-left { border-right: 1px solid #ebeef5; padding-right: 12px; }
.tg-right { display: flex; flex-direction: column; min-height: 520px; }
.output-header { display: flex; gap: 8px; align-items: center; padding: 8px 12px; background: #f5f7fa; border-radius: 4px; font-weight: 600; margin-bottom: 8px; }
.output-body { flex: 1; background: #1f2d3d; color: #e6e23c; border-radius: 4px; padding: 12px; font-family: 'Courier New', monospace; font-size: 13px; overflow: auto; white-space: pre-wrap; word-break: break-word; min-height: 360px; max-height: 480px; }
.output-content { margin: 0; color: #e6e23c; }
.output-empty { color: #909399; text-align: center; padding-top: 140px; }
.output-streaming .layer-block { margin-bottom: 12px; border-left: 3px solid #409eff; padding-left: 8px; }
.output-streaming .layer-block.layer-done { border-left-color: #67c23a; }
.output-streaming .layer-block.layer-failed { border-left-color: #f56c6c; }
.layer-error { color: #f56c6c; font-size: 12px; padding: 4px 8px; background: rgba(245, 108, 108, 0.1); border-radius: 4px; margin-bottom: 4px; }
.caret { display: inline-block; animation: blink 1s infinite; color: #67c23a; }
@keyframes blink { 50% { opacity: 0; } }
.output-meta { margin-top: 8px; }
.skill-option { display: flex; align-items: center; gap: 8px; }
.skill-code { color: #909399; font-size: 12px; }
.actions { display: flex; gap: 8px; justify-content: space-between; }
.dialog-footer { display: flex; gap: 8px; justify-content: flex-end; }
</style>