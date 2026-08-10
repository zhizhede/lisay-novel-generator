<!--
  模板化生成弹窗（5 个库共用）。

  用法：
    <TemplateGenerateDialog
      v-model="visible"
      kind="chapter-outline"
      :target-id="chapterId"
      :preset-skill-code="'novel.chapter-outline-gen'"
      @success="onSuccess"
    />

  Props:
    kind:        'outline' | 'chapter-outline' | 'chapter' | 'material' | 'character-profile'
    targetId:    业务目标 ID（项目 ID / 章节 ID / 角色 ID / ...）
    presetSkillCode?: 默认选中的 Skill code（可选）

  行为：
    1) 拉取 Skill 列表 → 下拉选择
    2) 用户输入主题/上下文 + 选 skeleton（可选）
    3) 点击"开始生成" → 调对应 API
    4) 同步端点：等完整返回后展示 Markdown
    5) 流式端点（character-profile）：订阅 SSE → 实时拼接到输出区
    6) 用户点"采用" → emit('success', {content, entityId})，调用方可继续落库
-->
<template>
  <el-dialog
    v-model="dialogVisible"
    :title="title"
    class="nsg-dialog"
    width="880px"
    :close-on-click-modal="false"
    :close-on-press-escape="!generating"
    append-to-body
    @close="handleClose"
  >
    <div class="tg-dialog">
      <!-- 左侧：输入区 -->
      <div class="tg-left">
        <div class="nsg-dialog-section">
          <div class="nsg-dialog-section__title">Skill & 骨架</div>
          <div class="nsg-dialog-section__hint">选择生成技能与字段骨架；未指定骨架则用 Skill 内置默认</div>
          <el-form :model="form" label-position="top" size="default">
            <el-form-item label="Skill 模板（系统提示词）" required>
              <el-select v-model="form.skillCode" placeholder="选择 Skill" filterable :disabled="generating">
                <el-option
                  v-for="s in skillCodes"
                  :key="s.code"
                  :label="`${s.name} (${s.code})`"
                  :value="s.code"
                >
                  <div class="skill-option">
                    <span class="skill-option__name">⌬ {{ s.name }}</span>
                    <span class="skill-code">{{ s.code }}</span>
                    <el-tag v-if="!s.enabled" size="small" type="info">已禁用</el-tag>
                  </div>
                </el-option>
              </el-select>
            </el-form-item>

            <el-form-item label="骨架模板（v1-full / simple / lite）">
              <el-select
                v-model="form.skeletonCode"
                placeholder="默认（不指定）"
                clearable
                :disabled="generating"
                filterable
              >
                <el-option
                  v-for="t in templates"
                  :key="t.code"
                  :label="`${t.name} · ${t.fieldCount} 字段`"
                  :value="t.code"
                />
              </el-select>
            </el-form-item>
          </el-form>
        </div>

        <div class="nsg-dialog-section">
          <div class="nsg-dialog-section__title">{{ inputLabel }}</div>
          <el-form :model="form" label-position="top" size="default">
            <el-form-item required>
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

            <el-form-item v-if="showAdvanced" label="高级参数">
              <el-input
                v-model="extraJson"
                type="textarea"
                :rows="3"
                placeholder='JSON，例如 {"temperature": 0.7, "maxTokens": 4096}'
                :disabled="generating"
              />
            </el-form-item>
          </el-form>

          <div class="actions">
            <el-button @click="showAdvanced = !showAdvanced" text>
              {{ showAdvanced ? '收起高级参数' : '高级参数' }}
            </el-button>
            <el-button :icon="Refresh" :disabled="generating" @click="loadSkills">刷新 Skill 列表</el-button>
          </div>
        </div>
      </div>

      <!-- 右侧：输出区 -->
      <div class="tg-right">
        <div class="output-header">
          <span class="output-header__title">⌽ 生成结果</span>
          <div class="output-header__tags">
            <el-tag v-if="generating" type="warning" size="small">
              <el-icon class="is-loading"><Loading /></el-icon>
              {{ progressLabel }}
            </el-tag>
            <el-tag v-else-if="errorMessage" type="danger" size="small">失败</el-tag>
            <el-tag v-else-if="outputContent" type="success" size="small">完成</el-tag>
          </div>
        </div>

        <div class="nsg-output output-body" ref="outputRef">
          <div v-if="!generating && !outputContent && !errorMessage" class="output-empty">
            等待生成…
          </div>
          <div v-else-if="kind === 'character-profile' && streamingLayers.length" class="output-streaming">
            <div
              v-for="(layer, idx) in streamingLayers"
              :key="`${layer.layer}-${idx}`"
              class="layer-block"
              :class="{ 'layer-failed': layer.type === 'layer_failed', 'layer-done': layer.type === 'layer_done' }"
            >
              <div class="layer-title">
                第 {{ layer.layer }} 层
                <el-tag v-if="layer.type === 'delta'" size="small" type="warning">streaming…</el-tag>
                <el-tag v-else-if="layer.type === 'layer_done'" size="small" type="success">已完成</el-tag>
                <el-tag v-else-if="layer.type === 'layer_failed'" size="small" type="danger">失败</el-tag>
              </div>
              <div v-if="layer.type === 'layer_failed' && layer.payload?.error" class="layer-error">
                {{ layer.payload.error }}
              </div>
              <div v-else class="layer-content">
                {{ layer.text }}<span v-if="layer.type === 'delta'" class="caret">▍</span>
              </div>
            </div>
          </div>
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
        <el-button
          v-if="hasResumableCache && !generating && priorAccumulated"
          type="warning"
          plain
          :icon="Refresh"
          @click="resumeStart"
        >续传（已保存 {{ Math.round(priorAccumulated.length / 100) / 10 }}k 字符）</el-button>
        <el-button
          v-if="generating"
          type="danger"
          plain
          @click="cancelGenerate"
        >取消</el-button>
        <el-button
          type="primary"
          :icon="MagicStick"
          :loading="generating"
          :disabled="!canSubmit"
          @click="startGenerate"
        >开始生成</el-button>
        <el-button
          v-if="!generating && outputContent && emitSuccessEnabled"
          type="success"
          :icon="Check"
          @click="handleAdopt"
        >采用并落库</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { Check, Loading, MagicStick, Refresh } from '@element-plus/icons-vue'
import {
  generateCharacterProfileStreamed,
  generateChapterOutlineStreamed,
  generateChapterStreamed,
  generateMaterialStreamed,
  generateOutlineStreamed,
  listTemplates,
  resumeChapterOutlineStreamed,
  resumeChapterStreamed,
  resumeMaterialStreamed,
  resumeOutlineStreamed,
  computeResumeToken,
  type TemplateItem,
  type ProfileStreamEvent,
  type StreamEvent,
  type ResumeForm,
} from '@/api/template'
import { listSkillCodes, type AiSkillCodeVO } from '@/api/skill'

type Kind = 'outline' | 'chapter-outline' | 'chapter' | 'material' | 'character-profile'

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    kind: Kind
    targetId: number | null
    presetSkillCode?: string
    /** 是否允许 emit success（默认 true；用于纯展示时不触发"采用"按钮）。 */
    emitSuccessEnabled?: boolean
  }>(),
  { emitSuccessEnabled: true },
)

const emit = defineEmits<{
  'update:modelValue': [v: boolean]
  success: [payload: { content: string; entityId?: number; meta?: Record<string, unknown> }]
}>()

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

// ──────────── 标题与文案 ────────────

const TITLE_MAP: Record<Kind, string> = {
  outline: '模板化生成 · 项目大纲',
  'chapter-outline': '模板化生成 · 章节细纲',
  chapter: '模板化生成 · 章节正文',
  material: '模板化生成 · 素材',
  'character-profile': '模板化生成 · 角色档案（流式）',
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

// ──────────── 表单状态 ────────────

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

const extraJson = ref('')
const showAdvanced = ref(false)

// ──────────── Skill 列表 / 模板列表 ────────────

const skillCodes = ref<AiSkillCodeVO[]>([])
const templates = ref<TemplateItem[]>([])

async function loadSkills() {
  try {
    // 后端可能返回数组或 Result<数组>，两种都兼容
    const res = await listSkillCodes()
    skillCodes.value = Array.isArray(res) ? res : (res as any)?.data ?? []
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

watch(
  () => dialogVisible.value,
  (v) => {
    if (v) {
      loadSkills()
      loadTemplates()
      // P4 D-16: 打开时尝试恢复 localStorage 缓存
      tryRestoreCache()
    } else {
      resetAll()
    }
  },
)

// ──────────── 生成状态 ────────────

const generating = ref(false)
const outputContent = ref('')
const errorMessage = ref('')
const meta = ref<Record<string, unknown> | null>(null)
const streamingLayers = ref<ProfileStreamEvent[]>([])
const progressLabel = ref('')
const outputRef = ref<HTMLDivElement | null>(null)
let cancelFn: (() => void) | null = null

// ──────────── P4 D-16: 续传相关 state ────────────

/** 当前已生成内容（用于断点续传）。resumeStart 时透传给后端。 */
const priorAccumulated = ref('')
/** 续传 token（前端 sha256，与后端规则一致）。 */
const priorResumeToken = ref('')
/** 是否有可恢复的缓存（异常中断后会为 true）。 */
const hasResumableCache = ref(false)

/** localStorage key（按 kind + targetId + skillCode 区分）。 */
function cacheKey(): string {
  return `tg-resume:${props.kind}:${props.targetId}:${form.value.skillCode}`
}

/** 保存当前进度到 localStorage（SSE 异常中断时由 onStreamError 调用）。 */
function saveResumeCache() {
  if (!outputContent.value) return
  try {
    const cache = {
      at: Date.now(),
      kind: props.kind,
      targetId: props.targetId,
      skillCode: form.value.skillCode,
      userInput: form.value.userInput,
      accumulated: outputContent.value,
      layers: props.kind === 'character-profile' ? streamingLayers.value : undefined,
    }
    localStorage.setItem(cacheKey(), JSON.stringify(cache))
    hasResumableCache.value = true
  } catch (e) {
    /* quota exceeded 等异常忽略 */
  }
}

/** 从 localStorage 恢复缓存（dialog 打开时调用）。 */
function loadResumeCache(): { accumulated: string; layers?: ProfileStreamEvent[] } | null {
  try {
    const raw = localStorage.getItem(cacheKey())
    if (!raw) return null
    const cache = JSON.parse(raw)
    // 仅 30 分钟内的缓存算有效
    if (Date.now() - cache.at > 30 * 60_000) {
      localStorage.removeItem(cacheKey())
      return null
    }
    return { accumulated: cache.accumulated, layers: cache.layers }
  } catch {
    return null
  }
}

/** 清空缓存（采用落库或用户主动放弃时调用）。 */
function clearResumeCache() {
  localStorage.removeItem(cacheKey())
  hasResumableCache.value = false
  priorAccumulated.value = ''
  priorResumeToken.value = ''
}

const canSubmit = computed(
  () => !!form.value.skillCode && form.value.userInput.trim().length > 0 && !generating.value,
)

function buildExtra(): Record<string, unknown> | undefined {
  if (!extraJson.value.trim()) return undefined
  try {
    return JSON.parse(extraJson.value)
  } catch {
    ElMessage.warning('高级参数 JSON 解析失败，已忽略')
    return undefined
  }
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
  // P4 D-16: 新生成时清掉旧缓存（避免和续传冲突）
  clearResumeCache()
  streamingLayers.value = []
  progressLabel.value = '调用 LLM 中…'
  await nextTick()
  scrollToBottom()

  const payload = {
    skillCode: form.value.skillCode,
    targetId: props.targetId,
    userInput: form.value.userInput,
    skeletonCode: form.value.skeletonCode || undefined,
    extra: buildExtra(),
  }

  try {
    if (props.kind === 'character-profile') {
      // 流式 5 层事件流（沿用 P4 D-10 旧路径）
      cancelFn = generateCharacterProfileStreamed(
        { ...payload, ...{ extra: { ...buildExtra(), materialCategory: form.value.materialCategory } } },
        (evt) => onProfileStreamEvent(evt),
        (err) => onStreamError(err),
      )
    } else {
      // P4 D-14: 4 种生成类型全部走 token 级 SSE 流式
      const streamHandlers = {
        onEvent: (evt: StreamEvent) => onTokenStreamEvent(evt),
        onError: (err: Error) => onStreamError(err),
      }
      switch (props.kind) {
        case 'outline':
          cancelFn = generateOutlineStreamed(payload, streamHandlers.onEvent, streamHandlers.onError)
          break
        case 'chapter-outline':
          cancelFn = generateChapterOutlineStreamed(payload, streamHandlers.onEvent, streamHandlers.onError)
          break
        case 'chapter':
          cancelFn = generateChapterStreamed(payload, streamHandlers.onEvent, streamHandlers.onError)
          break
        case 'material':
          cancelFn = generateMaterialStreamed(
            { ...payload, extra: { ...(payload.extra ?? {}), category: form.value.materialCategory } },
            streamHandlers.onEvent,
            streamHandlers.onError,
          )
          break
      }
    }
  } catch (e: any) {
    generating.value = false
    errorMessage.value = e?.message ?? String(e)
    progressLabel.value = ''
  }
}

/** token 级流式事件（4 种生成类型共用）。 */
function onTokenStreamEvent(evt: StreamEvent) {
  if (evt.type === 'delta') {
    progressLabel.value = `Streaming… ${evt.accumulated?.length ?? 0} chars`
    // 实时累加文本到输出区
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

/** 角色档案 5 层事件流（P4 D-15：token 级流式）。 */
function onProfileStreamEvent(evt: ProfileStreamEvent) {
  switch (evt.type) {
    case 'layer_start': {
      progressLabel.value = `第 ${evt.layer} 层开始`
      // 初始化该 layer 占位
      const existingIdx = streamingLayers.value.findIndex((l) => l.layer === evt.layer)
      const entry: ProfileStreamEvent = {
        layer: evt.layer,
        type: 'delta',
        text: '',
        payload: evt.payload,
      }
      if (existingIdx >= 0) {
        streamingLayers.value[existingIdx] = entry
      } else {
        streamingLayers.value.push(entry)
      }
      break
    }
    case 'delta': {
      progressLabel.value = `第 ${evt.layer} 层 streaming…`
      // 找到该 layer 的 entry，追加 token 增量
      let entry = streamingLayers.value.find((l) => l.layer === evt.layer)
      if (!entry) {
        entry = { layer: evt.layer, type: 'delta', text: '' }
        streamingLayers.value.push(entry)
      }
      // 用后端给的 accumulated（更准确，比手动累加更安全）
      if (evt.accumulated !== undefined) {
        entry.text = evt.accumulated
      } else {
        entry.text = (entry.text ?? '') + (evt.text ?? '')
      }
      break
    }
    case 'layer_done': {
      progressLabel.value = `第 ${evt.layer} 层完成`
      const entry = streamingLayers.value.find((l) => l.layer === evt.layer)
      if (entry) {
        entry.type = 'layer_done'
        entry.payload = evt.payload
        // 用后端给的最终 JSON（去掉 thinking/围栏 后）作为最终展示
        if (evt.payload?.json) entry.text = String(evt.payload.json)
      } else {
        streamingLayers.value.push({ ...evt })
      }
      if (evt.payload) {
        const cur = (meta.value ?? {}) as Record<string, unknown>
        meta.value = { ...cur, [`layer${evt.layer}`]: evt.payload }
      }
      break
    }
    case 'layer_failed': {
      progressLabel.value = `第 ${evt.layer} 层失败`
      const entry = streamingLayers.value.find((l) => l.layer === evt.layer)
      if (entry) {
        entry.type = 'layer_failed'
        entry.payload = evt.payload
      } else {
        streamingLayers.value.push({ ...evt })
      }
      break
    }
    case 'done': {
      generating.value = false
      progressLabel.value = `完成 · ${evt.payload?.status ?? ''}`
      if (evt.payload) {
        const cur = (meta.value ?? {}) as Record<string, unknown>
        meta.value = { ...cur, done: evt.payload }
      }
      break
    }
    case 'error': {
      generating.value = false
      errorMessage.value = evt.text ?? '流式生成失败'
      break
    }
  }
  nextTick(scrollToBottom)
}

function onStreamEvent(evt: ProfileStreamEvent) {
  // 已拆分到 onTokenStreamEvent / onProfileStreamEvent；保留以兼容旧引用
  onProfileStreamEvent(evt)
}

function onStreamError(err: Error) {
  generating.value = false
  errorMessage.value = err.message
  progressLabel.value = ''
  // P4 D-16: 中断时自动保存缓存，启用"续传"按钮
  if (err.name !== 'AbortError' && outputContent.value) {
    saveResumeCache()
    ElMessage.warning(`流式中断（${err.message}），已保存进度，可点击"续传"继续`)
  }
}

/** P4 D-16: 从 localStorage 缓存恢复进度（dialog 打开时调）。 */
async function tryRestoreCache() {
  const cache = loadResumeCache()
  if (!cache) return
  priorAccumulated.value = cache.accumulated
  outputContent.value = cache.accumulated
  if (cache.layers && props.kind === 'character-profile') {
    streamingLayers.value = cache.layers
  }
  // 提前算好 resume token
  if (props.targetId) {
    priorResumeToken.value = await computeResumeToken(
      props.targetId,
      form.value.skillCode,
      cache.accumulated,
    )
  }
  hasResumableCache.value = true
  errorMessage.value = `检测到 ${Math.round(cache.accumulated.length / 100) / 10}k 字符的中断进度，可点击"续传"继续`
}

/** P4 D-16: 触发续传（调对应 /resume-stream 端点）。 */
async function resumeStart() {
  if (!hasResumableCache.value || !priorAccumulated.value) {
    ElMessage.warning('没有可恢复的进度')
    return
  }
  if (!props.targetId) {
    ElMessage.warning('缺少业务目标 ID')
    return
  }
  generating.value = true
  errorMessage.value = ''
  progressLabel.value = '从缓存续传中…'
  await nextTick()
  scrollToBottom()

  const basePayload = {
    skillCode: form.value.skillCode,
    targetId: props.targetId,
    userInput: form.value.userInput,
    skeletonCode: form.value.skeletonCode || undefined,
    extra: buildExtra(),
  }
  const resumeForm: ResumeForm = {
    ...basePayload,
    accumulated: priorAccumulated.value,
    resumeToken: priorResumeToken.value,
  }

  try {
    switch (props.kind) {
      case 'outline':
        cancelFn = resumeOutlineStreamed(resumeForm, onTokenStreamEvent, onStreamError)
        break
      case 'chapter-outline':
        cancelFn = resumeChapterOutlineStreamed(resumeForm, onTokenStreamEvent, onStreamError)
        break
      case 'chapter':
        cancelFn = resumeChapterStreamed(resumeForm, onTokenStreamEvent, onStreamError)
        break
      case 'material':
        cancelFn = resumeMaterialStreamed(
          { ...resumeForm, extra: { ...(resumeForm.extra ?? {}), category: form.value.materialCategory } },
          onTokenStreamEvent,
          onStreamError,
        )
        break
      case 'character-profile':
        ElMessage.warning('角色档案 5 层流式的续传请在 character-profile 专属页操作')
        generating.value = false
        progressLabel.value = ''
        return
    }
  } catch (e: any) {
    generating.value = false
    errorMessage.value = e?.message ?? String(e)
    progressLabel.value = ''
  }
}

function cancelGenerate() {
  cancelFn?.()
  cancelFn = null
  generating.value = false
  progressLabel.value = '已取消'
}

function scrollToBottom() {
  if (outputRef.value) {
    outputRef.value.scrollTop = outputRef.value.scrollHeight
  }
}

function resetAll() {
  cancelGenerate()
  outputContent.value = ''
  errorMessage.value = ''
  meta.value = null
  streamingLayers.value = []
  progressLabel.value = ''
  // P4 D-16: 重置时也清掉续传缓存
  clearResumeCache()
}

function handleClose() {
  cancelGenerate()
}

function handleAdopt() {
  if (!outputContent.value && !streamingLayers.value.length) return
  // 流式情况下拼接所有 layer 内容
  const content =
    props.kind === 'character-profile'
      ? streamingLayers.value.map((l) => `## 第 ${l.layer} 层\n\n${l.text ?? ''}`).join('\n\n')
      : outputContent.value
  emit('success', { content, meta: meta.value ?? undefined })
  ElMessage.success('已采用，请前往列表查看')
  // P4 D-16: 采用成功后清缓存
  clearResumeCache()
  dialogVisible.value = false
}
</script>

<style scoped>
/* ---- 双栏网格 ---- */
.tg-dialog {
  display: grid;
  grid-template-columns: 360px 1fr;
  gap: 20px;
  min-height: 520px;
}
.tg-left {
  border-right: 1px solid var(--nsg-border-light);
  padding-right: 16px;
}
.tg-right {
  display: flex;
  flex-direction: column;
  min-height: 520px;
  gap: 10px;
}

/* ---- 输出区头部 ---- */
.output-header {
  display: flex;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  background: var(--nsg-surface-raised);
  border-radius: 8px;
  border: 1px solid var(--nsg-border-light);
}
.output-header__title {
  font-weight: 600;
  color: var(--nsg-text-primary);
  font-size: 13px;
}
.output-header__tags {
  display: flex;
  gap: 6px;
}

/* ---- 输出区（NSG 浅色卡片） ---- */
.output-body {
  flex: 1;
  min-height: 360px;
  max-height: 480px;
  font-size: 13px;
  line-height: 1.75;
}
.output-content {
  margin: 0;
  font-family: 'JetBrains Mono', 'SF Mono', 'Consolas', monospace;
  color: var(--nsg-text-primary);
}
.output-empty {
  color: var(--nsg-text-secondary);
  text-align: center;
  padding-top: 140px;
  font-size: 13px;
}

/* ---- 角色档案 5 层流式 ---- */
.output-streaming {
  font-size: 13px;
}
.output-streaming .layer-block {
  margin-bottom: 12px;
  padding: 8px 12px;
  background: var(--nsg-color-brand-violet-50, #F5F1FF);
  border-left: 3px solid var(--nsg-color-brand-blue-500);
  border-radius: 0 6px 6px 0;
}
.output-streaming .layer-block.layer-done {
  border-left-color: var(--nsg-color-success);
  background: var(--nsg-color-success-bg);
}
.output-streaming .layer-block.layer-failed {
  border-left-color: var(--nsg-color-danger);
  background: var(--nsg-color-danger-bg);
}
.layer-title {
  color: var(--nsg-color-brand-violet-700);
  font-weight: 600;
  margin-bottom: 6px;
  font-size: 12px;
  display: flex;
  gap: 6px;
  align-items: center;
}
.layer-content {
  white-space: pre-wrap;
  color: var(--nsg-text-primary);
}
.layer-error {
  color: var(--nsg-color-danger);
  font-size: 12px;
  padding: 4px 8px;
  background: rgba(239, 68, 68, 0.1);
  border-radius: 4px;
  margin-bottom: 4px;
}
.caret {
  display: inline-block;
  animation: blink 1s infinite;
  color: var(--nsg-color-brand-violet-500);
  font-weight: bold;
}
@keyframes blink {
  50% { opacity: 0; }
}

/* ---- Skill 选项 ---- */
.skill-option {
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: space-between;
}
.skill-option__name {
  font-weight: 500;
  color: var(--nsg-text-primary);
}
.skill-code {
  color: var(--nsg-text-secondary);
  font-size: 12px;
  font-family: 'JetBrains Mono', monospace;
}

.output-meta { margin-top: 8px; }

.actions {
  display: flex;
  gap: 8px;
  justify-content: space-between;
  margin-top: 8px;
}
.dialog-footer {
  display: flex;
  gap: 8px;
  justify-content: flex-end;
  flex-wrap: wrap;
}

/* ---- 响应式：小屏折叠 ---- */
@media (max-width: 760px) {
  .tg-dialog { grid-template-columns: 1fr; }
  .tg-left { border-right: none; border-bottom: 1px solid var(--nsg-border-light); padding-right: 0; padding-bottom: 12px; }
}

/* ---- 沉浸主题 ---- */
[data-theme="immersive"] .tg-left { border-right-color: rgba(20,184,166,.2); }
[data-theme="immersive"] .output-header { background: #0f4949; border-color: rgba(20,184,166,.25); }
[data-theme="immersive"] .layer-block { background: rgba(20,184,166,.08); }
[data-theme="immersive"] .layer-block.layer-done { background: rgba(16,185,129,.12); }
[data-theme="immersive"] .layer-block.layer-failed { background: rgba(239,68,68,.12); }
[data-theme="immersive"] .layer-title { color: #5EEAD4; }

/* ---- Bauhaus 主题 ---- */
[data-theme="bauhaus"] .tg-left { border-right: 2px solid #0019FF; }
[data-theme="bauhaus"] .output-header {
  background: #FFE600;
  border: 2px solid #0019FF;
  border-radius: 0;
}
[data-theme="bauhaus"] .output-header__title { color: #0019FF; }
[data-theme="bauhaus"] .output-body { border: 2px solid #0019FF; border-radius: 0; }
[data-theme="bauhaus"] .layer-block { border-radius: 0; border-left: 6px solid #0019FF; }
</style>