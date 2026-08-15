<!--
  Client 端"一键 AI 生成"向导（覆盖 5 库 / 4 类内容）。

  解决 P4 早期 NovelGenerate PoC 三个问题：
    1) PoC 要手填 outlineId 字符串，普通用户根本不知道 → 改成下拉选已有项目
    2) PoC 不接 SPI L1/L2/L3 + 4 层角色卡 → 现在弹 TemplateGenerateDialog 走完整链路
    3) PoC 不写库 → 现在自动 create 父级 + 调用 generate-stream 真实落库

  4 类生成 kind：
    - outline        大纲（需项目）
    - chapter-outline 细纲（需项目 + 大纲）
    - chapter         章节正文（需项目 + 大纲 + 细纲）  ★ 用户最关心的
    - material        素材（需项目）

  设计原则：
    - 能自动建父级 → 自动建（用户不用关心 targetId）
    - 父级已存在 → 提供下拉选已有 + "新建"按钮
    - 整体走 el-steps 3 步：选 kind & 项目 → 确认父级 → 流式生成
-->
<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import {
  listMyProjects,
  createMyProject,
  listMyOutlines,
  createMyOutline,
  listMyChapterOutlines,
  createMyChapterOutline,
  listMyChapters,
  createMyChapter,
  createMyMaterial,
  type PageResp,
} from '@/api/my-novel'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'

type Kind = 'outline' | 'chapter-outline' | 'chapter' | 'material'

const router = useRouter()

// ──────────── 状态 ────────────

const step = ref(1)
const loading = ref(false)

const projectId = ref<number | null>(null)
const projects = ref<any[]>([])
const projectName = ref('')

const kind = ref<Kind>('chapter')
const userInput = ref('')

const outlines = ref<any[]>([])
const outlineId = ref<number | null>(null)
const chapterOutlines = ref<any[]>([])
const chapterOutlineId = ref<number | null>(null)

// 弹窗
const dialogVisible = ref(false)
const dialogTargetId = ref<string | number | null>(null)

// ──────────── 选项常量 ────────────

const KIND_OPTIONS: Array<{ value: Kind; label: string; icon: string; desc: string }> = [
  { value: 'chapter', label: '章节正文', icon: '📄', desc: '完整章节（含 SPI L1/L2/L3 + 4 层角色卡 + 写作禁令）' },
  { value: 'chapter-outline', label: '细纲', icon: '🎬', desc: '章节级场景拆解（场景级 JSON）' },
  { value: 'outline', label: '大纲', icon: '📋', desc: '卷级结构 + 主线情节点' },
  { value: 'material', label: '素材', icon: '💎', desc: '设定 / 物品 / 势力 / 事件 / 地点' },
]

// ──────────── 项目加载 ────────────

async function loadProjects() {
  loading.value = true
  try {
    const resp = await listMyProjects(1, 100) as any
    const page: PageResp<any> = resp?.data || resp || { records: [], total: 0 }
    projects.value = page.records || []
    if (projects.value.length === 1) {
      // 单项目 → 自动选中（避免空数据卡死）
      projectId.value = projects.value[0].id
      projectName.value = projects.value[0].title ?? projects.value[0].name ?? ''
    }
  } catch (e) {
    console.error('[QuickGen] loadProjects 失败：', e)
  } finally {
    loading.value = false
  }
}

async function loadOutlines(pid: number) {
  try {
    const resp = await listMyOutlines(1, 100) as any
    const page: PageResp<any> = resp?.data || resp || { records: [] }
    // 后端 Jackson 把 Long 序列化为 String，前端 list 拿到的 projectId 都是 string；
    // 直接 `===` 比较 number vs string 会永远 false，导致 el-select 下拉空 + 用户手敲 id。
    const pidStr = String(pid)
    outlines.value = (page.records || []).filter((o: any) => String(o.projectId) === pidStr)
  } catch (e) {
    console.error('[QuickGen] loadOutlines 失败：', e)
  }
}

async function loadChapterOutlines(pid: number, oid: number) {
  try {
    const resp = await listMyChapterOutlines(1, 100) as any
    const page: PageResp<any> = resp?.data || resp || { records: [] }
    const pidStr = String(pid)
    const oidStr = String(oid)
    chapterOutlines.value = (page.records || []).filter(
      (co: any) => String(co.projectId) === pidStr && String(co.outlineId) === oidStr,
    )
  } catch (e) {
    console.error('[QuickGen] loadChapterOutlines 失败：', e)
  }
}

onMounted(loadProjects)

watch(projectId, (val) => {
  if (val) {
    const p = projects.value.find((x) => String(x.id) === String(val))
    projectName.value = p?.title ?? p?.name ?? ''
    outlineId.value = null
    chapterOutlineId.value = null
    if (kind.value === 'chapter-outline' || kind.value === 'chapter') {
      loadOutlines(val)
    }
  }
})

watch(kind, (val) => {
  if (val === 'chapter-outline' || val === 'chapter') {
    if (projectId.value) loadOutlines(projectId.value)
  }
})

watch(outlineId, (val) => {
  if (val && projectId.value && kind.value === 'chapter') {
    loadChapterOutlines(projectId.value, val)
  }
})

// ──────────── 父级自动建 ────────────

async function ensureProject(): Promise<string> {
  if (projectId.value) return String(projectId.value)
  // 无项目 → 引导用户去建
  try {
    await ElMessageBox.confirm(
      '你还没有项目。\n「AI 生成」必须挂在一个项目下。\n\n是否立刻新建一个项目？',
      '需要项目',
      { confirmButtonText: '新建项目', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    throw new Error('请先创建项目')
  }
  const name = `我的新项目 - ${new Date().toISOString().slice(0, 16).replace('T', ' ')}`
  // 后端 NovelProjectCreateFormReq 字段：code (@NotBlank), title (@NotBlank), genre (@NotBlank)。
  // 之前误写 name + genre（缺 code, 后端字段叫 title 不是 name）→ 400。
  const form = {
    code: `auto-${Date.now()}`,
    title: name,
    genre: '通用',
    description: '由一键 AI 生成向导自动创建',
  }
  const resp: any = await createMyProject(form)
  // axios 拦截器已 unwrap body.data，resp 直接就是 id 字符串
  // 【关键】保留 string 类型——JS Number 对 19 位 snowflake id 会丢精度（最后几位变成 000），
  // 转成 number 后传给后端 selectById(Long) 查不到，抛 6004。
  const id = String(resp?.data ?? resp?.id ?? resp)
  if (!id || id === 'undefined' || id === 'null') throw new Error('创建项目失败（响应无 id）：' + JSON.stringify(resp))
  ElMessage.success(`已创建项目「${name}」`)
  await loadProjects()
  projectId.value = id
  return id
}

async function ensureOutline(pid: string): Promise<string> {
  if (outlineId.value) return String(outlineId.value)
  // 自动建一个空大纲
  const title = `自动大纲 - ${new Date().toISOString().slice(0, 16).replace('T', ' ')}`
  // 后端 NovelOutlineCreateFormReq 字段：projectId (@NotNull), title (@NotBlank)。
  const resp: any = await createMyOutline({
    projectId: pid,
    title,
  })
  const id = String(resp?.data ?? resp?.id ?? resp)
  if (!id || id === 'undefined') throw new Error('创建大纲失败（响应无 id）：' + JSON.stringify(resp))
  ElMessage.info(`已自动创建大纲「${title}」`)
  await loadOutlines(pid)
  outlineId.value = id
  return id
}

async function ensureChapterOutline(pid: string, oid: string): Promise<string | null> {
  if (chapterOutlineId.value) {
    return String(chapterOutlineId.value)
  }
  // 已有现成细纲 → 自动选第一条
  await loadChapterOutlines(pid, oid)
  if (chapterOutlines.value.length > 0) {
    chapterOutlineId.value = chapterOutlines.value[0].id
    return String(chapterOutlineId.value)
  }
  // 没有任何细纲 —— 自动建一条
  const title = `自动细纲 - ${new Date().toISOString().slice(0, 16).replace('T', ' ')}`
  const coNo = await nextChapterOutlineNoOf(pid)
  const resp: any = await createMyChapterOutline({
    projectId: pid,
    outlineId: oid,
    chapterNo: coNo,
    title,
    summary: userInput.value?.slice(0, 200) || '',
  })
  const id = String(resp?.data ?? resp?.id ?? resp)
  if (!id || id === 'undefined') {
    ElMessage.warning('细纲自动创建失败，请手动选择或新建细纲后重试')
    return null
  }
  ElMessage.info(`已自动创建细纲「${title}」`)
  chapterOutlineId.value = id
  return id
}

// ──────────── 主流程 ────────────

const canNext = computed(() => {
  if (step.value === 1) return !!projectId.value && !!kind.value
  if (step.value === 2) {
    // Step 2 只校验"主题输入"必填；大纲/细纲允许留空——下一步 nextStep() 会调用
    // ensureOutline/ensureChapterOutline 自动建。原先强制 outlineId/chapterOutlineId，
    // 与 UI 文案"留空自动建"不一致，导致按钮永远 disabled。
    return userInput.value.trim().length > 0
  }
  return true
})

/** 章节 chapterNo 独立计数器：取该项目下已有章节 max+1，避免撞唯一约束 (project_id, chapter_no)。 */
async function nextChapterNoOf(pid: string): Promise<number> {
  try {
    const resp: any = await listMyChapters(1, 1000)
    const page: PageResp<any> = resp?.data || resp || { records: [] }
    const list = (page.records || []).filter((c: any) => String(c.projectId) === String(pid))
    const maxNo = list.reduce(
      (m: number, c: any) => Math.max(m, Number(c.chapterNo) || 0),
      0,
    )
    return maxNo + 1
  } catch (e) {
    console.error('[QuickGen] nextChapterNoOf 失败：', e)
    return Math.floor(Date.now() / 1000) % 9999 + 1
  }
}

/** 细纲 chapterNo 独立计数器（不复用章节表，因为细纲有自己的 unique 约束 (project_id, chapter_no, version_tag)）。 */
async function nextChapterOutlineNoOf(pid: string): Promise<number> {
  try {
    const resp: any = await listMyChapterOutlines(1, 1000)
    const page: PageResp<any> = resp?.data || resp || { records: [] }
    const list = (page.records || []).filter((c: any) => String(c.projectId) === String(pid))
    const maxNo = list.reduce(
      (m: number, c: any) => Math.max(m, Number(c.chapterNo) || 0),
      0,
    )
    return maxNo + 1
  } catch (e) {
    console.error('[QuickGen] nextChapterOutlineNoOf 失败：', e)
    return Math.floor(Date.now() / 1000) % 9999 + 1
  }
}

async function nextStep() {
  if (step.value === 1) {
    step.value = 2
    return
  }
  if (step.value === 2) {
    // 进入生成步骤：先确保父级，再创建当前目标，最后弹窗
    loading.value = true
    try {
      const pid = await ensureProject()
      let targetId: string | number
      if (kind.value === 'outline') {
        targetId = await ensureOutline(pid)
      } else if (kind.value === 'chapter-outline') {
        const oid = await ensureOutline(pid)
        const coid = await ensureChapterOutline(pid, oid)
        if (!coid) throw new Error('创建细纲失败')
        targetId = coid
      } else if (kind.value === 'chapter') {
        const oid = await ensureOutline(pid)
        const coid = await ensureChapterOutline(pid, oid)
        // 创章节 —— 后端 NovelChapterCreateFormReq 字段：
        //   projectId (@NotNull), chapterNo (@NotNull @Min(1) @Max(99999)),
        //   chapterOutlineId (可选), title (@NotBlank), content (可选), volumeId/currentVersionTag (可选)
        // chapterNo 必须前端算出 max+1，否则后端 @NotNull 校验 400。
        const chapterTitle = userInput.value.slice(0, 50) || `章节 - ${Date.now()}`
        const chapterNo = await nextChapterNoOf(pid)
        const chResp: any = await createMyChapter({
          projectId: pid,
          chapterNo,
          chapterOutlineId: coid ?? undefined,
          title: chapterTitle,
          content: '',
        })
        const cid = String(chResp?.data ?? chResp?.id ?? chResp)
        if (!cid || cid === 'undefined') throw new Error('创建章节失败（响应无 id）：' + JSON.stringify(chResp))
        targetId = cid
      } else {
        // material —— 后端 MaterialCreateFormReq 字段：
        //   code (@NotBlank), title (@NotBlank), type (@NotBlank) — 三个必填
        const matResp: any = await createMyMaterial({
          projectId: pid,
          code: `auto-mat-${Date.now()}`,
          title: userInput.value.slice(0, 50) || `素材 - ${Date.now()}`,
          type: 'SETTING',
          content: '',
        })
        targetId = String(matResp?.data ?? matResp?.id ?? matResp)
        if (!targetId || targetId === 'undefined') throw new Error('创建素材失败（响应无 id）：' + JSON.stringify(matResp))
      }
      dialogTargetId.value = targetId
      dialogVisible.value = true
      step.value = 3
    } catch (e: any) {
      ElMessage.error(e?.message || '准备生成失败')
    } finally {
      loading.value = false
    }
  }
}

function prevStep() {
  if (step.value > 1) step.value -= 1
}

function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`AI 生成成功（${payload.content.length} 字符）已落库`)
  // 跳到对应列表页查看
  const routeMap: Record<Kind, string> = {
    outline: '/my/outlines',
    'chapter-outline': '/my/chapter-outlines',
    chapter: '/my/chapters',
    material: '/my/materials',
  }
  setTimeout(() => router.push(routeMap[kind.value]), 1500)
}

function resetWizard() {
  step.value = 1
  userInput.value = ''
  outlineId.value = null
  chapterOutlineId.value = null
  dialogVisible.value = false
  dialogTargetId.value = null
}

function goCreateProject() {
  router.push('/my/projects')
}
</script>

<template>
  <div class="quick-gen">
    <!-- 顶部引导卡 -->
    <el-card class="hero" shadow="never">
      <div class="hero-inner">
        <el-icon class="hero-icon"><MagicStick /></el-icon>
        <div class="hero-text">
          <h2>一键 AI 生成</h2>
          <p>选项目 → 选目标类型 → 输入主题 → 自动生成并落库</p>
        </div>
      </div>
    </el-card>

    <!-- 步骤器 -->
    <el-card class="stepper-card" shadow="never">
      <el-steps :active="step - 1" finish-status="success" align-center>
        <el-step title="选项目 + 目标类型" />
        <el-step title="输入主题" />
        <el-step title="流式生成" />
      </el-steps>
    </el-card>

    <!-- Step 1: 选项目 + 选 kind -->
    <el-card v-if="step === 1" class="step-body" shadow="hover">
      <template #header>
        <span><b>第 1 步：</b>选项目 + 选目标类型</span>
      </template>

      <el-form label-width="120px" v-loading="loading">
        <el-form-item label="项目" required>
          <el-select
            v-model="projectId"
            placeholder="选择项目"
            filterable
            clearable
            style="width: 100%"
          >
            <el-option
              v-for="p in projects"
              :key="p.id"
              :label="`${p.title ?? p.name}${p.genre ? ' [' + p.genre + ']' : ''}`"
              :value="p.id"
            />
            <template #empty>
              <div style="text-align: center; padding: 8px 0;">
                <span style="color: #909399">暂无项目</span>
                <el-button link type="primary" @click="goCreateProject">立即新建</el-button>
              </div>
            </template>
          </el-select>
        </el-form-item>

        <el-form-item label="目标类型" required>
          <el-radio-group v-model="kind" class="kind-group">
            <el-radio-button
              v-for="opt in KIND_OPTIONS"
              :key="opt.value"
              :value="opt.value"
            >
              <span style="font-size: 16px; margin-right: 6px;">{{ opt.icon }}</span>
              {{ opt.label }}
            </el-radio-button>
          </el-radio-group>
          <div class="kind-desc">
            {{ KIND_OPTIONS.find((o) => o.value === kind)?.desc }}
          </div>
        </el-form-item>

        <el-form-item v-if="kind === 'chapter'">
          <el-alert type="info" :closable="false" show-icon>
            <template #title>
              章节正文会调用 <b>SPI L1/L2/L3 + 4 层角色卡 + 写作禁令</b>，
              生成时间 30-120 秒，请耐心等待。
            </template>
          </el-alert>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- Step 2: 输入主题 -->
    <el-card v-if="step === 2" class="step-body" shadow="hover">
      <template #header>
        <span><b>第 2 步：</b>输入主题 / 上下文</span>
      </template>

      <el-form label-width="120px">
        <el-form-item label="所属项目">
          <el-tag>{{ projectName }} (id={{ projectId }})</el-tag>
        </el-form-item>

        <!-- chapter / chapter-outline 需要选大纲 -->
        <el-form-item v-if="(kind === 'chapter-outline' || kind === 'chapter')" label="所属大纲" required>
          <el-select
            v-model="outlineId"
            placeholder="选已有大纲，或留空自动建"
            filterable
            clearable
            style="width: 100%"
          >
            <el-option v-for="o in outlines" :key="o.id" :label="o.title" :value="o.id" />
          </el-select>
          <div class="field-tip">留空则自动创建空大纲（标题含时间戳）</div>
        </el-form-item>

        <!-- chapter 还需要选细纲 -->
        <el-form-item v-if="kind === 'chapter' && outlineId" label="所属细纲" required>
          <el-select
            v-model="chapterOutlineId"
            placeholder="选已有细纲，或留空自动建"
            filterable
            clearable
            style="width: 100%"
          >
            <el-option v-for="co in chapterOutlines" :key="co.id" :label="co.title" :value="co.id" />
          </el-select>
          <div class="field-tip">留空则自动创建空细纲（标题含时间戳）</div>
        </el-form-item>

        <el-form-item label="主题 / 上下文" required>
          <el-input
            v-model="userInput"
            type="textarea"
            :rows="6"
            :placeholder="kind === 'chapter'
              ? '例：第 3 章《真相》，女主内心独白视角，节奏紧张，要埋下关于她身份的反转伏笔……'
              : kind === 'chapter-outline'
                ? '例：第 3 章，男主发现女主身份，本章要铺设 3 个反转，关键节拍：相认 → 误解 → 行动……'
                : kind === 'outline'
                  ? '例：异世界校园 × 七宗罪题材，主角是失忆的侦探，主线 5 卷……'
                  : '例：主角的剑——在失忆前就已经守护他 7 年的上古遗物，关键设定：剑灵是个小女孩……'"
            maxlength="2000"
            show-word-limit
          />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- Step 3: 生成提示 -->
    <el-card v-if="step === 3" class="step-body" shadow="hover">
      <el-result icon="info" title="正在生成中..." sub-title="弹窗已打开，SSE 流式返回正在实时输出">
        <template #extra>
          <el-button type="primary" @click="dialogVisible = true">打开生成弹窗</el-button>
          <el-button @click="resetWizard">重新开始</el-button>
        </template>
      </el-result>
    </el-card>

    <!-- 底部操作 -->
    <div class="footer-actions">
      <el-button @click="prevStep" :disabled="step === 1 || step === 3">上一步</el-button>
      <el-button @click="resetWizard" v-if="step > 1">重置</el-button>
      <el-button
        type="primary"
        :loading="loading"
        :disabled="!canNext"
        @click="nextStep"
      >
        {{ step === 2 ? '开始生成' : '下一步' }}
        <el-icon class="ml-1"><ArrowRight /></el-icon>
      </el-button>
    </div>

    <!-- 生成弹窗 -->
    <TemplateGenerateDialog
      v-if="dialogVisible"
      v-model="dialogVisible"
      :kind="kind"
      :target-id="dialogTargetId"
      :preset-skill-code="kind === 'chapter' ? 'novel.chapter' : kind === 'chapter-outline' ? 'novel.chapter-outline.v1' : kind === 'outline' ? 'novel.outline' : 'novel.chapter'"
      @success="onGenerateSuccess"
    />
  </div>
</template>

<style scoped>
.quick-gen {
  max-width: 1080px;
  margin: 0 auto;
}

.hero {
  margin-bottom: 16px;
  background: linear-gradient(135deg, #2563eb 0%, #8b5cf6 50%, #ec4899 100%);
  color: #fff;
  border: none;
}
.hero :deep(.el-card__body) { padding: 20px 24px; }
.hero-inner { display: flex; align-items: center; gap: 16px; }
.hero-icon { font-size: 36px; }
.hero-text h2 { margin: 0 0 6px; color: #fff; font-weight: 600; }
.hero-text p { margin: 0; opacity: 0.92; font-size: 14px; }

.stepper-card { margin-bottom: 16px; }
.step-body { margin-bottom: 16px; }

.kind-group {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.kind-group :deep(.el-radio-button__inner) {
  padding: 12px 20px;
  border-radius: 8px !important;
  border: 1px solid #e4e7ed !important;
}
.kind-desc {
  margin-top: 8px;
  color: #606266;
  font-size: 13px;
}

.field-tip {
  margin-top: 4px;
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
}

.footer-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding: 16px 0 32px;
}
.ml-1 { margin-left: 4px; }
</style>