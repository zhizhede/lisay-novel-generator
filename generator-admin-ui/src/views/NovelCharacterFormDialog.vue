<template>
  <el-dialog
    :model-value="visible"
    class="nsg-dialog"
    @update:model-value="onClose"
    title="角色卡编辑器（P4 4 层结构）"
    width="880px"
    :close-on-click-modal="false"
    append-to-body
  >
    <el-tabs v-model="activeTab" type="border-card">
      <!-- 元数据 -->
      <el-tab-pane label="顶部元数据" name="metadata">
        <el-form label-position="top" size="default">
          <el-form-item label="角色名" required>
            <el-input v-model="profile.metadata.characterName" placeholder="如：天满光" />
          </el-form-item>
          <el-form-item label="作品溯源" required>
            <el-input v-model="profile.metadata.sourceWork" placeholder="如：A3!（エースリー）" />
          </el-form-item>
          <el-form-item label="留白权限梯度（必选）" required>
            <el-radio-group v-model="profile.metadata.blankPermission">
              <el-radio-button value="INNER_LOCKED_OUTER_LIMITED">
                内核锁定｜表层有限自由（标准青年角色，如天满光、和泉三月）
              </el-radio-button>
              <el-radio-button value="INNER_ANCHORED_OUTER_OPEN">
                内核可锚定｜表层开放留白（假面人格角色，如 HiMERU、百、Figaro）
              </el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="内核类型（必选）" required>
            <el-radio-group v-model="profile.metadata.coreType">
              <el-radio-button value="STATIC">静态内核（不演化）</el-radio-button>
              <el-radio-button value="EVOLVING">可演化内核</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="角色等级" required>
            <el-radio-group v-model="profile.metadata.level">
              <el-radio-button value="L1">L1 主角</el-radio-button>
              <el-radio-button value="L2">L2 配角</el-radio-button>
              <el-radio-button value="L3">L3 有名字群体</el-radio-button>
              <el-radio-button value="L4">L4 路人</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="业务分类">
            <el-select v-model="profile.metadata.characterType" placeholder="选填">
              <el-option label="主角" value="1" />
              <el-option label="配角" value="2" />
              <el-option label="反派" value="3" />
              <el-option label="工具人" value="4" />
            </el-select>
          </el-form-item>
          <el-form-item label="所属团体（Lite 速填必填）">
            <el-input v-model="profile.metadata.belongsTo" placeholder="如：偶像事务所 / 学校 / 公司" />
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 1. 外人印象（表层公开展现） -->
      <el-tab-pane label="1. 外人印象" name="external">
        <el-form label-position="top">
          <el-form-item label="通用姿态（外人看到的常态）">
            <el-input
              v-model="profile.externalImpression.generalDemeanor"
              type="textarea"
              :rows="3"
              placeholder="如：阳光开朗，时刻带着笑容，似乎永远不会沮丧"
            />
          </el-form-item>
          <el-form-item label="视角差异性（≥2 条，不同角色对同一角色的观感）">
            <div v-for="(item, idx) in profile.externalImpression.viewDifferences" :key="idx" class="row-item">
              <el-input v-model="profile.externalImpression.viewDifferences[idx]" placeholder="如：主角眼中 = 可靠的兄长；对手眼中 = 不可小觑的劲敌" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.externalImpression.viewDifferences, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.externalImpression.viewDifferences, '')">添加一条视角</el-button>
          </el-form-item>
          <el-form-item label="约束（不允许什么）">
            <div v-for="(item, idx) in profile.externalImpression.constraints" :key="idx" class="row-item">
              <el-input v-model="profile.externalImpression.constraints[idx]" placeholder="如：不允许直接展现崩溃" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.externalImpression.constraints, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.externalImpression.constraints, '')">添加一条约束</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 2. 真实底色（深层恒定内核） -->
      <el-tab-pane label="2. 真实底色" name="inner">
        <el-form label-position="top">
          <el-alert
            type="warning"
            :closable="false"
            title="深层恒定内核是角色"自我"的构成方式，不可被推翻"
            description="信息优先级：深层恒定内核 > 行为逻辑机制 > 表层公开展现 > 附属补充设定（不可逆）"
          />
          <el-form-item label="终极恐惧" style="margin-top: 12px;">
            <el-input
              v-model="profile.innerCore.ultimateFear"
              type="textarea"
              :rows="2"
              placeholder="如：被同伴抛弃"
            />
          </el-form-item>
          <el-form-item label="终极渴望">
            <el-input
              v-model="profile.innerCore.ultimateDesire"
              type="textarea"
              :rows="2"
              placeholder="如：被同伴毫无保留地认可"
            />
          </el-form-item>
          <el-form-item label="自我认同处理机制">
            <el-input
              v-model="profile.innerCore.selfIdentityMechanism"
              type="textarea"
              :rows="3"
              placeholder="如：通过"有用感"确认自身价值；通过"保护他人"消解恐惧"
            />
          </el-form-item>
          <el-form-item label="约束（保留什么空白、什么不可偏离）">
            <div v-for="(item, idx) in profile.innerCore.constraints" :key="idx" class="row-item">
              <el-input v-model="profile.innerCore.constraints[idx]" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.innerCore.constraints, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.innerCore.constraints, '')">添加约束</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 3. 行为规则 -->
      <el-tab-pane label="3. 行为规则" name="behavior">
        <el-form label-position="top">
          <el-form-item label="常态默认行为">
            <el-input
              v-model="profile.behaviorRules.defaultBehavior"
              type="textarea"
              :rows="2"
            />
          </el-form-item>
          <el-form-item label="原生触发条件（让角色"应激"的场景）">
            <div v-for="(item, idx) in profile.behaviorRules.triggerConditions" :key="idx" class="row-item">
              <el-input v-model="profile.behaviorRules.triggerConditions[idx]" placeholder="如：被弟弟拒绝 / 被对手无视" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.behaviorRules.triggerConditions, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.behaviorRules.triggerConditions, '')">添加触发条件</el-button>
          </el-form-item>
          <el-form-item label="触发后表现">
            <el-input
              v-model="profile.behaviorRules.triggeredResponse"
              type="textarea"
              :rows="2"
              placeholder="如：加倍讨好、伪装情绪、转移话题"
            />
          </el-form-item>
          <el-form-item label="解除条件（什么样的场景让他恢复正常）">
            <div v-for="(item, idx) in profile.behaviorRules.releaseConditions" :key="idx" class="row-item">
              <el-input v-model="profile.behaviorRules.releaseConditions[idx]" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.behaviorRules.releaseConditions, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.behaviorRules.releaseConditions, '')">添加解除条件</el-button>
          </el-form-item>
          <el-form-item label="外力临时状态（可选，如被附身/中毒）">
            <el-input v-model="profile.behaviorRules.externalForcedState" />
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 4. 细节素材库 -->
      <el-tab-pane label="4. 细节素材库" name="detail">
        <el-form label-position="top">
          <el-alert
            type="info"
            :closable="false"
            title="强制渲染约束"
            description="必带联动细节不可删；休闲装饰细节适度留白（修复 T-3：速填版字段已数组化）"
          />
          <el-form-item label="必带联动细节（不可删）" style="margin-top: 12px;">
            <div v-for="(item, idx) in profile.detailPool.mandatoryLinkedDetails" :key="idx" class="row-item">
              <el-input v-model="profile.detailPool.mandatoryLinkedDetails[idx]" placeholder="如：咀嚼口香糖的习惯 / 左手持剑 / 收集扣针" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.detailPool.mandatoryLinkedDetails, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.detailPool.mandatoryLinkedDetails, '')">添加必带细节</el-button>
          </el-form-item>
          <el-form-item label="休闲装饰细节（适度留白）">
            <div v-for="(item, idx) in profile.detailPool.casualDecorativeDetails" :key="idx" class="row-item">
              <el-input v-model="profile.detailPool.casualDecorativeDetails[idx]" placeholder="如：喜欢薄荷味的茶 / 周末去水族馆 / 习惯把笔袋放左手边" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.detailPool.casualDecorativeDetails, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.detailPool.casualDecorativeDetails, '')">添加装饰细节</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 5. 写作禁令 -->
      <el-tab-pane label="5. 写作禁令" name="prohibition">
        <el-form label-position="top">
          <el-alert
            type="error"
            :closable="false"
            :title="`当前 ${profile.writingProhibitions.length} 条（Full 模板硬约束 5-6 条，Simple 3-5 条）`"
            :description="`修复 T-2：写作禁令数量硬校验`"
          />
          <div style="margin-top: 12px;">
            <div v-for="(item, idx) in profile.writingProhibitions" :key="idx" class="row-item">
              <el-tag type="danger" effect="plain" style="margin-right: 8px;">#{{ idx + 1 }}</el-tag>
              <el-input v-model="profile.writingProhibitions[idx]" placeholder="如：禁止主角无脑碾压同阶天才 / 禁止一次性彻底放下防备 / 禁止脸谱化" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.writingProhibitions, idx)" />
            </div>
            <el-button
              type="primary"
              plain
              icon="el-icon-plus"
              size="small"
              :disabled="profile.writingProhibitions.length >= 6"
              @click="pushStr(profile.writingProhibitions, '')"
            >
              添加禁令（{{ profile.writingProhibitions.length }}/6）
            </el-button>
          </div>
        </el-form>
      </el-tab-pane>

      <!-- 6. 验收标准 -->
      <el-tab-pane label="6. 验收标准" name="acceptance">
        <el-form label-position="top">
          <el-form-item label="通过标准（多个条件）">
            <div v-for="(item, idx) in profile.acceptanceCriteria.pass" :key="idx" class="row-item">
              <el-input v-model="profile.acceptanceCriteria.pass[idx]" placeholder="如：视角差异性被保留 / 没有大段直白独白 / 角色行为不偏离内核" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.acceptanceCriteria.pass, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.acceptanceCriteria.pass, '')">添加通过标准</el-button>
          </el-form-item>
          <el-form-item label="缺陷预警">
            <div v-for="(item, idx) in profile.acceptanceCriteria.failWarning" :key="idx" class="row-item">
              <el-input v-model="profile.acceptanceCriteria.failWarning[idx]" placeholder="如：内核在压力下偏移 / 一次性彻底放下防备 / 假面人格被盖棺定论" />
              <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.acceptanceCriteria.failWarning, idx)" />
            </div>
            <el-button type="primary" plain icon="el-icon-plus" size="small" @click="pushStr(profile.acceptanceCriteria.failWarning, '')">添加预警</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 拓展：演化时间表（修复 T-1） -->
      <el-tab-pane label="拓展·演化时间表" name="evolution">
        <el-form label-position="top">
          <el-alert
            type="warning"
            :closable="false"
            title="修复 T-1：可演化内核"
            description="只有 coreType = EVOLVING 才允许填写本节；STATIC 提交校验会被拒绝"
          />
          <div style="margin-top: 12px;">
            <div v-for="(node, idx) in profile.extensions.evolutionTimeline" :key="idx" class="evolution-node">
              <el-row :gutter="8">
                <el-col :span="6">
                  <el-input v-model="node.eventId" placeholder="事件 ID（如 TournamentDefeat_001）" />
                </el-col>
                <el-col :span="4">
                  <el-input-number v-model="node.chapterNo" :min="1" placeholder="章节号" />
                </el-col>
                <el-col :span="13" style="text-align: right;">
                  <el-button type="danger" icon="el-icon-delete" circle size="small" @click="removeAt(profile.extensions.evolutionTimeline, idx)" />
                </el-col>
              </el-row>
              <el-row :gutter="8" style="margin-top: 6px;">
                <el-col :span="11">
                  <el-input v-model="node.oldCoreSummary" type="textarea" :rows="2" placeholder="演化前内核摘要" />
                </el-col>
                <el-col :span="11">
                  <el-input v-model="node.newCoreSummary" type="textarea" :rows="2" placeholder="演化后内核摘要" />
                </el-col>
              </el-row>
              <el-input
                v-model="node.triggerCondition"
                placeholder="触发条件（剧情事件描述）"
                style="margin-top: 6px;"
              />
            </div>
            <el-button
              type="primary"
              plain
              icon="el-icon-plus"
              size="small"
              @click="pushEvolutionNode()"
              :disabled="profile.metadata.coreType !== 'EVOLVING'"
            >
              添加演化节点
            </el-button>
          </div>
        </el-form>
      </el-tab-pane>
    </el-tabs>

    <template #footer>
      <el-button @click="onClose">取消</el-button>
      <el-button type="primary" @click="onSubmit">保存 4 层结构</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch, defineProps, defineEmits } from 'vue'
import { ElMessage } from 'element-plus'

interface Props {
  visible: boolean
  initialProfile?: any
}
interface Emits {
  (e: 'update:visible', v: boolean): void
  (e: 'submit', profile: any): void
}

const props = defineProps<Props>()
const emit = defineEmits<Emits>()

const activeTab = ref('metadata')

// 4 层结构默认模板
const buildEmptyProfile = () => ({
  templateLevel: 'Full',
  metadata: {
    characterName: '',
    blankPermission: 'INNER_LOCKED_OUTER_LIMITED',
    coreType: 'STATIC',
    sourceWork: '',
    level: 'L1',
    characterType: null,
    visibility: 'PROJECT',
    tags: [],
    belongsTo: ''
  },
  externalImpression: {
    generalDemeanor: '',
    viewDifferences: ['', ''],
    constraints: []
  },
  innerCore: {
    ultimateFear: '',
    ultimateDesire: '',
    selfIdentityMechanism: '',
    constraints: []
  },
  behaviorRules: {
    defaultBehavior: '',
    triggerConditions: [],
    triggeredResponse: '',
    releaseConditions: [],
    externalForcedState: ''
  },
  detailPool: {
    mandatoryLinkedDetails: [],
    casualDecorativeDetails: []
  },
  writingProhibitions: ['', '', '', '', ''],
  acceptanceCriteria: {
    pass: [],
    failWarning: []
  },
  extensions: {
    evolutionTimeline: []
  }
})

const profile = ref<any>(buildEmptyProfile())

watch(
  () => props.initialProfile,
  (val) => {
    if (val && Object.keys(val).length > 0) {
      profile.value = val
    } else {
      profile.value = buildEmptyProfile()
    }
  },
  { immediate: true }
)

function pushStr(arr: any[], v: string) {
  arr.push(v)
}
function removeAt(arr: any[], idx: number) {
  arr.splice(idx, 1)
}
function pushEvolutionNode() {
  profile.value.extensions.evolutionTimeline.push({
    eventId: '',
    chapterNo: 1,
    oldCoreSummary: '',
    newCoreSummary: '',
    triggerCondition: ''
  })
}

function onClose() {
  emit('update:visible', false)
}

function onSubmit() {
  // 客户端校验
  if (!profile.value.metadata.characterName) {
    ElMessage.error('角色名必填')
    activeTab.value = 'metadata'
    return
  }
  if (profile.value.writingProhibitions.length < 5 || profile.value.writingProhibitions.length > 6) {
    ElMessage.error(`写作禁令必须 5-6 条（当前 ${profile.value.writingProhibitions.length}）`)
    activeTab.value = 'prohibition'
    return
  }
  if (profile.value.metadata.coreType === 'STATIC'
    && profile.value.extensions.evolutionTimeline.length > 0) {
    ElMessage.error('STATIC 内核不允许填写演化时间表（修复 T-1）')
    activeTab.value = 'evolution'
    return
  }
  emit('submit', profile.value)
  emit('update:visible', false)
}
</script>

<style scoped>
.row-item {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}
.row-item .el-input {
  flex: 1;
}
.evolution-node {
  border: 1px dashed #dcdfe6;
  padding: 12px;
  border-radius: 4px;
  margin-bottom: 12px;
}
</style>