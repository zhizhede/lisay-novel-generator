<script setup lang="ts">
/**
 * NsgFlowStepper · 创作链进度条
 *
 * <p>novel-generator 的核心 UX 组件，让用户永远知道自己在 5 库创作链的哪个位置。
 *
 * <p>5 库创作链：①立项 → ②设定 → ③人物 → ④剧情 → ⑤场景 → ⑥章节 → ⑦扩展
 *
 * @example
 * <NsgFlowStepper :steps="flowSteps" :current="3" />
 */
import { computed } from 'vue'
import { useRouter } from 'vue-router'

export interface FlowStep {
  key: string
  label: string
  icon?: string
  status: 'done' | 'current' | 'pending' | 'locked'
  href?: string
  tooltip?: string
}

const props = withDefaults(
  defineProps<{
    steps: FlowStep[]
    current: number
    compact?: boolean
    clickable?: boolean
  }>(),
  { compact: false, clickable: true }
)

const router = useRouter()

const handleClick = (step: FlowStep, index: number) => {
  if (!props.clickable) return
  if (step.status === 'locked') return
  if (step.href) router.push(step.href)
  else if (index === props.current) return
  // 已完成节点允许回访，emit 可扩展
}

// 节点圆点的渐变类
const dotClass = (status: FlowStep['status']) => {
  switch (status) {
    case 'done':
      return 'nsg-flow-dot--done'
    case 'current':
      return 'nsg-flow-dot--current'
    case 'locked':
      return 'nsg-flow-dot--locked'
    default:
      return 'nsg-flow-dot--pending'
  }
}

// 连接线是否激活（左侧节点已完成）
const connectorActive = (index: number) => {
  if (index === 0) return false
  const prev = props.steps[index - 1]
  return prev?.status === 'done' || prev?.status === 'current'
}

// 当前节点的下一步提示
const nextStep = computed(() => {
  return props.steps[props.current + 1]
})
</script>

<template>
  <div class="nsg-flow-stepper" :class="{ 'nsg-flow-stepper--compact': compact }">
    <div class="nsg-flow-track">
      <template v-for="(step, idx) in steps" :key="step.key">
        <!-- 连接线 -->
        <div
          v-if="idx > 0"
          class="nsg-flow-connector"
          :class="{ 'nsg-flow-connector--active': connectorActive(idx) }"
        />

        <!-- 节点 -->
        <div
          class="nsg-flow-node"
          :class="[dotClass(step.status), { 'nsg-flow-node--clickable': clickable && step.status !== 'locked' }]"
          @click="handleClick(step, idx)"
        >
          <el-tooltip
            v-if="step.tooltip"
            :content="step.tooltip"
            placement="bottom"
            :show-after="200"
          >
            <div class="nsg-flow-dot">
              <el-icon v-if="step.icon" :size="compact ? 12 : 14">
                <component :is="step.icon" />
              </el-icon>
              <span v-else-if="step.status === 'done'" class="nsg-flow-dot__check">✓</span>
              <span v-else class="nsg-flow-dot__num">{{ idx + 1 }}</span>
            </div>
          </el-tooltip>
          <div v-else class="nsg-flow-dot">
            <el-icon v-if="step.icon" :size="compact ? 12 : 14">
              <component :is="step.icon" />
            </el-icon>
            <span v-else-if="step.status === 'done'" class="nsg-flow-dot__check">✓</span>
            <span v-else class="nsg-flow-dot__num">{{ idx + 1 }}</span>
          </div>

          <span v-if="!compact" class="nsg-flow-label">{{ step.label }}</span>
        </div>
      </template>
    </div>

    <!-- 下一步快捷按钮 -->
    <div v-if="!compact && nextStep" class="nsg-flow-next">
      <span class="nsg-flow-next__hint">下一步</span>
      <el-button
        v-if="nextStep.href"
        type="primary"
        :icon="nextStep.icon as any"
        @click="nextStep.href && router.push(nextStep.href)"
      >
        {{ nextStep.label }}
        <el-icon class="nsg-flow-next__arrow"><ArrowRight /></el-icon>
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.nsg-flow-stepper {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--nsg-space-6);
  padding: var(--nsg-space-3) var(--nsg-space-6);
  background: var(--nsg-surface-base);
  border-bottom: 1px solid var(--nsg-border-light);
  min-height: 48px;
  position: sticky;
  top: 0;
  z-index: var(--nsg-z-sticky);
  transition: min-height var(--nsg-duration-base) var(--nsg-easing-standard);
}

.nsg-flow-stepper--compact {
  min-height: 32px;
  padding: var(--nsg-space-2) var(--nsg-space-4);
}

.nsg-flow-track {
  display: flex;
  align-items: center;
  flex: 1;
  gap: 0;
  overflow-x: auto;
}

/* ---- 节点 ---- */
.nsg-flow-node {
  display: flex;
  align-items: center;
  gap: var(--nsg-space-2);
  cursor: default;
  transition: transform var(--nsg-duration-base) var(--nsg-easing-standard);
  flex-shrink: 0;
}

.nsg-flow-node--clickable {
  cursor: pointer;
}

.nsg-flow-node--clickable:hover {
  transform: scale(1.05);
}

.nsg-flow-dot {
  width: 24px;
  height: 24px;
  border-radius: var(--nsg-radius-full);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--nsg-font-size-xs);
  font-weight: var(--nsg-font-weight-semibold);
  transition: all var(--nsg-duration-base) var(--nsg-easing-flow);
}

.nsg-flow-stepper--compact .nsg-flow-dot {
  width: 20px;
  height: 20px;
  font-size: 10px;
}

.nsg-flow-dot__check,
.nsg-flow-dot__num {
  line-height: 1;
}

.nsg-flow-dot__num {
  color: inherit;
}

.nsg-flow-label {
  font-size: var(--nsg-font-size-xs);
  color: var(--nsg-text-regular);
  font-weight: var(--nsg-font-weight-regular);
  white-space: nowrap;
  transition: color var(--nsg-duration-fast) var(--nsg-easing-standard);
}

/* ---- 状态：当前（蓝紫红渐变 + 投影） ---- */
.nsg-flow-dot--current .nsg-flow-dot {
  background: var(--nsg-gradient-brand);
  color: var(--nsg-text-inverse);
  box-shadow: var(--nsg-shadow-brand);
  transform: scale(1.1);
}

.nsg-flow-dot--current .nsg-flow-label {
  color: var(--nsg-text-primary);
  font-weight: var(--nsg-font-weight-semibold);
}

/* ---- 状态：已完成（蓝实心 + 白勾） ---- */
.nsg-flow-dot--done .nsg-flow-dot {
  background: var(--nsg-color-brand-blue-500);
  color: var(--nsg-text-inverse);
}

.nsg-flow-dot--done .nsg-flow-label {
  color: var(--nsg-text-regular);
}

/* ---- 状态：未到达（灰描边） ---- */
.nsg-flow-dot--pending .nsg-flow-dot {
  background: var(--nsg-surface-base);
  border: 1.5px solid var(--nsg-color-neutral-300);
  color: var(--nsg-text-secondary);
}

.nsg-flow-dot--pending .nsg-flow-label {
  color: var(--nsg-text-secondary);
}

/* ---- 状态：锁定（暗灰 + 锁图标） ---- */
.nsg-flow-dot--locked .nsg-flow-dot {
  background: var(--nsg-color-neutral-200);
  color: var(--nsg-text-disabled);
}

.nsg-flow-dot--locked .nsg-flow-label {
  color: var(--nsg-text-disabled);
}

/* ---- 连接线 ---- */
.nsg-flow-connector {
  flex: 1;
  height: 2px;
  background: var(--nsg-color-neutral-200);
  margin: 0 var(--nsg-space-2);
  min-width: 24px;
  transition: background var(--nsg-duration-base) var(--nsg-easing-flow);
}

.nsg-flow-connector--active {
  background: var(--nsg-gradient-flow);
}

/* ---- 下一步快捷按钮 ---- */
.nsg-flow-next {
  display: flex;
  align-items: center;
  gap: var(--nsg-space-2);
  flex-shrink: 0;
}

.nsg-flow-next__hint {
  font-size: var(--nsg-font-size-xs);
  color: var(--nsg-text-secondary);
}

.nsg-flow-next__arrow {
  margin-left: var(--nsg-space-1);
  transition: transform var(--nsg-duration-fast) var(--nsg-easing-standard);
}

.nsg-flow-next__arrow {
  display: inline-flex;
}

:deep(.el-button:hover) .nsg-flow-next__arrow {
  transform: translateX(2px);
}
</style>
