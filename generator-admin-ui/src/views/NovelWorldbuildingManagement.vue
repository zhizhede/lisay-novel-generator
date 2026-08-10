<template>
  <div class="page">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">世界观管理（P4 7 维度子表）</span>
          <el-button type="primary" @click="openCreate" icon="el-icon-plus">新建世界观</el-button>
        </div>
      </template>

      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="8">
          <el-select v-model="filter.projectId" placeholder="按项目" clearable @change="reload">
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-col>
        <el-col :span="8">
          <el-button @click="reload">查询</el-button>
        </el-col>
      </el-row>

      <el-tabs v-model="activeDimension">
        <el-tab-pane label="总览" name="summary">
          <el-table :data="worldbuildings" stripe>
            <el-table-column prop="id" label="ID" width="80" />
            <el-table-column prop="summary" label="世界观一句话摘要" />
            <el-table-column prop="versionTag" label="版本" width="80" />
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{ row }">
                <el-tag v-if="row.status === 1" type="success">已确认</el-tag>
                <el-tag v-else>草稿</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180">
              <template #default="{ row }">
                <el-button size="small" @click="viewDimensions(row)">查看 7 维度</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="时间维度" name="time">
          <el-table :data="dimensions.time" stripe><el-table-column prop="eraName" label="时代名" /><el-table-column prop="startYear" label="起始" /><el-table-column prop="endYear" label="结束" /><el-table-column prop="description" label="描述" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="地点维度" name="location">
          <el-table :data="dimensions.location" stripe><el-table-column prop="locationName" label="地点" /><el-table-column prop="locationType" label="类型" /><el-table-column prop="climate" label="气候" /><el-table-column prop="population" label="人口" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="规则维度" name="rules">
          <el-table :data="dimensions.rules" stripe><el-table-column prop="ruleCategory" label="类别" /><el-table-column prop="ruleTitle" label="标题" /><el-table-column prop="ruleContent" label="内容" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="组织" name="orgs">
          <el-table :data="dimensions.organizations" stripe><el-table-column prop="orgName" label="组织名" /><el-table-column prop="orgType" label="类型" /><el-table-column prop="leaderName" label="首领" /><el-table-column prop="alignment" label="阵营" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="力量体系" name="power">
          <el-table :data="dimensions.powerSystem" stripe><el-table-column prop="systemName" label="体系" /><el-table-column prop="tierDefinition" label="层级定义" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="种族" name="races">
          <el-table :data="dimensions.races" stripe><el-table-column prop="raceName" label="种族" /><el-table-column prop="lifespan" label="寿命" /><el-table-column prop="homeland" label="栖息地" /></el-table>
        </el-tab-pane>
        <el-tab-pane label="重要物品" name="artifacts">
          <el-table :data="dimensions.artifacts" stripe><el-table-column prop="artifactName" label="物品" /><el-table-column prop="artifactType" label="类型" /><el-table-column prop="currentOwner" label="持有者" /></el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="dialogVisible" class="nsg-dialog" title="新建世界观" width="500px" append-to-body>
      <el-form label-position="top">
        <el-form-item label="项目">
          <el-select v-model="form.projectId">
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="世界观一句话摘要">
          <el-input v-model="form.summary" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="版本号">
          <el-input v-model="form.versionTag" placeholder="如 v1" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="onSubmit">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'

const projects = ref<any[]>([])
const worldbuildings = ref<any[]>([])
const dimensions = reactive<any>({ time: [], location: [], rules: [], organizations: [], powerSystem: [], races: [], artifacts: [] })
const activeDimension = ref('summary')
const dialogVisible = ref(false)
const form = reactive({ projectId: null, summary: '', versionTag: 'v1' })

const filter = reactive({ projectId: null })

async function reload() {
  if (!filter.projectId) {
    worldbuildings.value = []
    return
  }
  try {
    const res: any = await request.get(`/api/admin/novel/worldbuilding/by-project/${filter.projectId}`)
    worldbuildings.value = [res.data]
    await loadDimensions(res.data.id)
  } catch (e: any) {
    worldbuildings.value = []
  }
}

async function loadDimensions(id: number) {
  const paths = [
    ['time', `/api/admin/novel/worldbuilding/${id}/time`],
    ['location', `/api/admin/novel/worldbuilding/${id}/location`],
    ['rules', `/api/admin/novel/worldbuilding/${id}/rules`],
    ['organizations', `/api/admin/novel/worldbuilding/${id}/organizations`],
    ['powerSystem', `/api/admin/novel/worldbuilding/${id}/power-system`],
    ['races', `/api/admin/novel/worldbuilding/${id}/races`],
    ['artifacts', `/api/admin/novel/worldbuilding/${id}/artifacts`],
  ] as const
  for (const [k, p] of paths) {
    const r: any = await request.get(p)
    (dimensions as any)[k] = r.data || []
  }
}

function viewDimensions(row: any) {
  loadDimensions(row.id)
  activeDimension.value = 'time'
}

async function loadProjects() {
  const res: any = await request.get('/api/admin/novel/project/all')
  projects.value = res.data || []
}

function openCreate() {
  form.projectId = null
  form.summary = ''
  form.versionTag = 'v1'
  dialogVisible.value = true
}

async function onSubmit() {
  await request.post('/api/admin/novel/worldbuilding/create', form)
  ElMessage.success('创建成功')
  dialogVisible.value = false
  reload()
}

onMounted(loadProjects)
</script>

<style scoped>
.page { padding: 12px; }
.header-row { display: flex; justify-content: space-between; align-items: center; }
.title { font-size: 16px; font-weight: 600; }
</style>