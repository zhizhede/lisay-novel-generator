<template>
  <div class="my-skill-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <el-card>
      <template #header>
        <div class="header">
          <span class="title">Skill 库（只读）</span>
          <el-input
            v-model="filterText"
            placeholder="按 code / name 过滤"
            clearable
            style="width: 280px;"
            @input="onFilter"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
        </div>
      </template>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px;"
      >
        Skill 是 AI 生成时所使用的提示词模板与上下文。<b>只读</b>查看，CRUD 由 admin 后台管理。
      </el-alert>

      <el-table :data="pagedSkills" stripe v-loading="loading" empty-text="暂无 Skill">
        <el-table-column prop="code" label="Code" width="200" />
        <el-table-column prop="name" label="名称" width="200" />
        <el-table-column prop="category" label="分类" width="160">
          <template #default="{ row }">
            <el-tag v-if="row.category" size="small">{{ row.category }}</el-tag>
            <span v-else style="color: #999;">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="说明" show-overflow-tooltip />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link :icon="View" @click="openDetail(row)">查看详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        style="margin-top: 12px; text-align: right;"
        :current-page="page.current"
        :page-size="page.size"
        :total="filteredSkills.length"
        layout="total, prev, pager, next"
        @current-change="(p) => page.current = p"
      />
    </el-card>

    <!-- 详情弹窗：显示 systemPrompt 完整正文 -->
    <el-dialog
      v-model="detailVisible"
      class="nsg-dialog"
      :title="`Skill 详情：${currentSkill?.code}`"
      width="800px"
      append-to-body
      destroy-on-close
    >
      <template v-if="currentSkill">
        <el-descriptions :column="1" border size="small" style="margin-bottom: 16px;">
          <el-descriptions-item label="Code">{{ currentSkill.code }}</el-descriptions-item>
          <el-descriptions-item label="名称">{{ currentSkill.name }}</el-descriptions-item>
          <el-descriptions-item label="说明">{{ currentSkill.description }}</el-descriptions-item>
          <el-descriptions-item label="版本">v{{ currentSkill.version }}</el-descriptions-item>
        </el-descriptions>
        <div class="prompt-section">
          <h4 style="margin-top: 0;">System Prompt（完整正文）</h4>
          <pre class="prompt-box">{{ currentSkill.systemPrompt }}</pre>
        </div>
      </template>
    </el-dialog>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, View } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import LoginGuide from '@/components/LoginGuide.vue'
import { getClientSkillDetail } from '@/api/skill'

const userStore = useUserStore()
// 5 库依赖个人历史数据，匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

interface SkillCode { code: string; name: string; category: string | null; description: string }
interface SkillDetail { code: string; name: string; description: string; systemPrompt: string; version: number }

const loading = ref(false)
const skills = ref<SkillCode[]>([])
const filterText = ref('')
const page = ref({ current: 1, size: 20 })

const detailVisible = ref(false)
const currentSkill = ref<SkillDetail | null>(null)

const filteredSkills = computed(() => {
  const t = filterText.value.trim().toLowerCase()
  if (!t) return skills.value
  return skills.value.filter(
    (s) => s.code.toLowerCase().includes(t) || s.name.toLowerCase().includes(t)
  )
})

const pagedSkills = computed(() => {
  const start = (page.value.current - 1) * page.value.size
  return filteredSkills.value.slice(start, start + page.value.size)
})

function onFilter() { page.value.current = 1 }

async function loadCodes() {
  loading.value = true
  try {
    const resp: any = await import('@/api/skill').then(m => m.listClientSkillCodes())
    skills.value = resp?.data ?? resp ?? []
  } catch (e: any) {
    ElMessage.error('加载 Skill 列表失败：' + (e?.message ?? e))
    skills.value = []
  } finally {
    loading.value = false
  }
}

async function openDetail(row: SkillCode | any) {
  detailVisible.value = true
  currentSkill.value = null
  try {
    const resp: any = await getClientSkillDetail(row.code)
    currentSkill.value = resp?.data ?? resp
  } catch (e: any) {
    ElMessage.error('加载 Skill 详情失败：' + (e?.message ?? e))
    detailVisible.value = false
  }
}

onMounted(() => {
  if (isLoggedIn.value) loadCodes()
})
</script>

<style scoped>
.my-skill-page {
  padding: 16px;
}
.header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.title {
  font-size: 16px;
  font-weight: 600;
}
.prompt-section {
  margin-top: 12px;
}
.prompt-box {
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  padding: 12px;
  max-height: 480px;
  overflow-y: auto;
  font-family: 'Consolas', 'Monaco', monospace;
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>