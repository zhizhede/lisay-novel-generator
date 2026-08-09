<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Reading, UserFilled, Compass, List, Tickets, Document, Coin, MagicStick, ChatDotRound, Upload } from '@element-plus/icons-vue'
import { getCachedMe, getCachedPermissions, type ClientMeVO } from '@/api/auth'

const router = useRouter()
const perms = ref<string[]>([])
const me = ref<ClientMeVO | null>(null)

interface Card {
  path: string
  title: string
  desc: string
  icon: any
  permission: string
  color: string
}

const CARDS: Card[] = [
  { path: '/my/projects',         title: '项目库',  desc: '管理我的小说项目（含题材 / 世界观 / 角色）',          icon: Reading,   permission: 'novel:my-project:list',         color: '#409eff' },
  { path: '/my/characters',       title: '角色档案',desc: '5 层结构 + 模板化生成（外人印象 / 内核 / 行为 / 写作禁令 / 验收）', icon: UserFilled, permission: 'novel:my-character:list',       color: '#67c23a' },
  { path: '/my/outlines',         title: '大纲库',  desc: '卷 + 情节点（AI 一键生成大纲）',                  icon: List,      permission: 'novel:my-outline:list',         color: '#e6a23c' },
  { path: '/my/chapter-outlines', title: '细纲库',  desc: '场景级 JSON（含冲突 / 关键节拍）',                icon: Tickets,   permission: 'novel:my-chapter-outline:list', color: '#f56c6c' },
  { path: '/my/chapters',         title: '成品库',  desc: '章节正文（多版本 + 断点续传 + AI 流式生成）',    icon: Document,  permission: 'novel:my-chapter:list',         color: '#909399' },
  { path: '/my/materials',        title: '素材库',  desc: '11 类目素材（设定 / 物品 / 势力 / 事件 …）',    icon: Coin,      permission: 'novel:my-material:list',        color: '#9b59b6' },
  { path: '/ai-chat-lab',         title: 'AI 对话实验室', desc: '自由对话 LLM（多模型路由）',                  icon: ChatDotRound, permission: 'novel:my-ai-chat:invoke',    color: '#16a085' },
  { path: '/my/skill',            title: 'Skill 库（只读）', desc: '查看全局 Skill 提示词模板（不可修改）',       icon: MagicStick, permission: 'novel:my-skill:list',           color: '#d35400' },
  { path: '/client/parse/upload', title: '小说解析',         desc: '上传 TXT 启动解析：切章 → 审核 → 章纲 → 人物 → 书纲', icon: Upload, permission: 'novel:parser:list',           color: '#e74c3c' },
]

const visibleCards = ref<Card[]>([])

onMounted(() => {
  perms.value = getCachedPermissions()
  me.value = getCachedMe()
  visibleCards.value = CARDS.filter((c) => perms.value.includes(c.permission) || perms.value.includes(c.permission.split(':').slice(0, 2).join(':') + ':*'))
})

function goCard(c: Card) { router.push(c.path) }
</script>

<template>
  <div class="home">
    <el-card class="welcome">
      <h2>📖 Novel Generator</h2>
      <p>欢迎 <strong>{{ me?.username || '你' }}</strong> · 你有 <el-tag type="success">{{ perms.length }}</el-tag> 个权限</p>
      <p class="hint">选择下方任一库开始写小说 — 完整流程：项目 → 角色 → 大纲 → 细纲 → 章节 → 素材</p>
    </el-card>

    <el-row :gutter="16" style="margin-top: 16px;">
      <el-col v-for="c in visibleCards" :key="c.path" :xs="24" :sm="12" :md="8" :lg="6" style="margin-bottom: 12px;">
        <el-card class="card" shadow="hover" @click="goCard(c)" :body-style="{ padding: '20px' }">
          <div class="card-inner">
            <el-icon :size="32" :color="c.color"><component :is="c.icon" /></el-icon>
            <h3>{{ c.title }}</h3>
            <p>{{ c.desc }}</p>
            <el-button :icon="MagicStick" type="primary" size="small" plain>进入 →</el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-empty v-if="!visibleCards.length" description="没有可用功能（可能未分配权限）" />
  </div>
</template>

<style scoped>
.home { max-width: 1280px; margin: 0 auto; }
.welcome { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); color: #fff; }
.welcome h2 { margin: 0 0 8px 0; }
.welcome p { margin: 4px 0; opacity: 0.95; }
.welcome .hint { margin-top: 12px; opacity: 0.85; font-size: 13px; }
.welcome :deep(.el-tag) { font-weight: 600; }
.card { cursor: pointer; transition: transform 0.2s; }
.card:hover { transform: translateY(-2px); }
.card-inner h3 { margin: 8px 0 4px; color: #303133; }
.card-inner p { color: #909399; font-size: 13px; min-height: 40px; }
</style>