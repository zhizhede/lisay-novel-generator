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
import { useUserStore } from '@/stores/user'
import {
  listMyProjects,
  createMyProject,
  listMyOutlines,
  createMyOutline,
  listMyChapterOutlines,
  createMyChapter,
  createMyMaterial,
  type PageResp,
} from '@/api/my-novel'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import LoginGuide from '@/components/LoginGuide.vue'

const userStore = useUserStore()
// 小说生成创作链依赖 5 库实体，匿名不可用 → 显示 LoginGuide 引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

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
const dialogTargetId = ref<number | null>(null)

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
      // 修复：NovelProjectDO 字段是 title（不是 name）
      projectName.value = projects.value[0]?.title || projects.value[0]?.name || ''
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
    outlines.value = (page.records || []).filter((o: any) => o.projectId === pid)
  } catch (e) {
    console.error('[QuickGen] loadOutlines 失败：', e)
  }
}

async function loadChapterOutlines(pid: number, oid: number) {
  try {
    const resp = await listMyChapterOutlines(1, 100) as any
    const page: PageResp<any> = resp?.data || resp || { records: [] }
    chapterOutlines.value = (page.records || []).filter(
      (co: any) => co.projectId === pid && co.outlineId === oid,
    )
  } catch (e) {
    console.error('[QuickGen] loadChapterOutlines 失败：', e)
  }
}

onMounted(() => {
  if (isLoggedIn.value) loadProjects()
})

watch(projectId, (val) => {
  if (val) {
    const p = projects.value.find((x) => x.id === val)
    // 修复：NovelProjectDO 字段是 title（不是 name）
    projectName.value = p?.title || p?.name || ''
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

async function ensureProject(): Promise<number> {
  if (projectId.value) return projectId.value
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
  // 修复：后端 NovelProjectCreateFormReq 字段是 code + title + genre，
  // 旧版用 name 不存在 + genre='通用' 后端 Size(max=32) 虽合法但语义不当，
  // 自动生成的 code 需要全局唯一（partial unique index WHERE deleted=0）
  const now = new Date()
  const ts = now.toISOString().slice(0, 16).replace('T', '-')
  const title = `我的新项目 - ${ts}`
  const code = `PRJ-${now.getTime().toString(36).toUpperCase()}`
  const form = {
    code,
    title,
    genre: 'GENERIC',
    description: '由一键 AI 生成向导自动创建',
  }
  const resp: any = await createMyProject(form)
  const id = resp?.data?.id ?? resp?.id
  if (!id) throw new Error('创建项目失败')
  ElMessage.success(`已创建项目「${title}」`)
  await loadProjects()
  projectId.value = id
  return id
}

async function ensureOutline(pid: number): Promise<number> {
  if (outlineId.value) return outlineId.value
  // 自动建一个空大纲
  const title = `自动大纲 - ${new Date().toISOString().slice(0, 16).replace('T', ' ')}`
  // 修复：后端 NovelOutlineCreateFormReq 用 structureType（不是 structureJson），
  // 且取值必须匹配 @Pattern(regexp = "tree|flat")，旧值 THREE_ACT 等会被 400 拒绝。
  // status 字段不在 FormReq 内，会被 Jackson 静默丢弃。
  const resp: any = await createMyOutline({
    projectId: pid,
    title,
    structureType: 'flat',
    totalChapters: 30,
    totalVolumes: 0,
  })
  const id = resp?.data?.id ?? resp?.id
  if (!id) throw new Error('创建大纲失败')
  ElMessage.info(`已自动创建大纲「${title}」`)
  await loadOutlines(pid)
  outlineId.value = id
  return id
}

async function ensureChapterOutline(pid: number, oid: number): Promise<number> {
  if (chapterOutlineId.value) return chapterOutlineId.value
  // 修复：原实现直接把 outlineId 当作 chapterOutlineId 占位，
  // 但 novel_outline / novel_chapter_outline 是两张表，主键在不同 ID 空间，
  // 把 outlineId 写到 chapter_outline 字段会触发外键 / 类型不匹配。
  //
  // 后端当前没有独立的 chapter-outline POST API（只有 generate-stream 与 resume-stream），
  // 所以这里采取更安全的策略：
  //   1. 尝试加载已有的细纲列表并选用第一个
  //   2. 如果没有，提示用户先在「细纲库」手工创建或在「一键 AI 生成」中先选「细纲」kind 生成一个
  //   3. 不再静默用 outlineId 占位写入
  await loadChapterOutlines(pid, oid)
  if (chapterOutlines.value.length > 0) {
    chapterOutlineId.value = chapterOutlines.value[0].id
    return chapterOutlineId.value
  }
  throw new Error('当前大纲下还没有细纲。请先去「细纲库」创建细纲，或在「一键 AI 生成」中先选「细纲」类型生成一个')
}

// ──────────── 主流程 ────────────

const canNext = computed(() => {
  if (step.value === 1) return !!projectId.value && !!kind.value
  if (step.value === 2) {
    if (!userInput.value.trim()) return false
    // 修复：原逻辑里 'chapter' 在第一处 (chapter-outline || chapter) 就 return 了，
    // 导致第二个 'chapter' 检查是死代码，从来没校验 chapterOutlineId。
    if (kind.value === 'chapter') {
      return !!outlineId.value && !!chapterOutlineId.value
    }
    if (kind.value === 'chapter-outline') {
      return !!outlineId.value
    }
    return true
  }
  return true
})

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
      let targetId: number
      if (kind.value === 'outline') {
        targetId = await ensureOutline(pid)
      } else if (kind.value === 'chapter-outline') {
        const oid = await ensureOutline(pid)
        targetId = await ensureChapterOutline(pid, oid)
      } else if (kind.value === 'chapter') {
        const oid = await ensureOutline(pid)
        const coid = await ensureChapterOutline(pid, oid)
        // 创章节 —— 修复：后端 NovelChapterCreateFormReq 字段：
        //   projectId(NotNull), chapterNo(NotNull,1~99999), title(NotBlank),
        //   chapterOutlineId(opt), volumeId(opt), content(opt), currentVersionTag(opt)
        // 旧调用发 outlineId + status 这两个字段后端 FormReq 都没有（被 Jackson 丢弃），
        // 同时缺了必填的 chapterNo，后端 jakarta.validation 会抛 400。
        const chapterTitle = userInput.value.slice(0, 50) || `章节 - ${Date.now()}`
        const chResp: any = await createMyChapter({
          projectId: pid,
          chapterOutlineId: coid,
          chapterNo: 1,
          title: chapterTitle,
          content: '',
        })
        const cid = chResp?.data?.id ?? chResp?.id
        if (!cid) throw new Error('创建章节失败')
        targetId = cid
      } else {
        // material
        // 修复：后端 MaterialCreateFormReq 必填 code + title + type，
        // 旧调用 category（错误字段名）+ content（FormReq 实际是 summary/payload）
        // 会被 400 拒绝。
        const ts = Date.now().toString(36).toUpperCase()
        const rand = Math.floor(Math.random() * 1296).toString(36).toUpperCase().padStart(3, '0')
        const matResp: any = await createMyMaterial({
          projectId: pid,
          code: `MAT-${ts}${rand}`,
          title: userInput.value.slice(0, 50) || `素材 - ${ts}`,
          type: 'SETTING',
          summary: userInput.value.slice(0, 500),
          sourceType: 'AI_GENERATE',
          visibility: 1,
        })
        targetId = matResp?.data?.id ?? matResp?.id
        if (!targetId) throw new Error('创建素材失败')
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
    <!-- 匿名：创作链需登录（依赖 5 库实体） -->
    <LoginGuide v-if="!isLoggedIn" />

    <template v-else>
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
              :label="`${p.title || p.name}${p.genre ? ' [' + p.genre + ']' : ''}`"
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
            placeholder="必须先有细纲，请到「细纲库」创建或在第 1 步先选「细纲」类型生成一个"
            filterable
            clearable
            style="width: 100%"
          >
            <el-option v-for="co in chapterOutlines" :key="co.id" :label="co.title" :value="co.id" />
          </el-select>
          <div class="field-tip">
            当前大纲下的细纲列表（后端暂无独立细纲 CRUD API，只能从「细纲库」手工新建或先选「细纲」类型生成一个）。
            没有细纲时将无法生成章节正文。
          </div>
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
      :preset-skill-code="kind === 'chapter' ? 'chapter-gen.v1' : kind === 'chapter-outline' ? 'chapter-outline.v1' : kind === 'outline' ? 'outline.v1' : 'material-gen.v1'"
      @success="onGenerateSuccess"
    />
    </template>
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