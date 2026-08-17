<script setup lang="ts">
/**
 * AI 对话实验室（仿照豆包对话框，P3 Day 3 client-ui，2026-07-29）。
 *
 * <h3>布局（仿照豆包）</h3>
 * <ul>
 *   <li>顶部：当前对话标题 + 模型选择器 + 清空按钮</li>
 *   <li>左侧：对话历史列表（服务端持久化，多设备同步）</li>
 *   <li>中间：消息气泡流（用户右对齐 / AI 左对齐）</li>
 *   <li>底部：textarea 输入框 + 发送按钮</li>
 * </ul>
 *
 * <h3>Day 3 升级：服务端持久化</h3>
 * <ul>
 *   <li>对话历史存 DB（ai_chat_session / ai_chat_message），不再依赖 localStorage</li>
 *   <li>多设备同步：换浏览器 / 换设备历史不丢</li>
 *   <li>每次 chat invoke 传 sessionId → 后端自动 append user + assistant 消息</li>
 *   <li>首次消息时自动调 createSession 创建会话（无需前端手动）</li>
 * </ul>
 */
import { ref, computed, onMounted, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { Delete, ChatLineSquare, Promotion } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { listModels, chatInvoke, type AiModelVO, type ChatInvokeVO } from '@/api/ai'
import {
  listSessions, listMessages, deleteSession,
  type ChatSessionListItemVO, type ChatMessageVO,
} from '@/api/chatSession'

const userStore = useUserStore()
// 是否已登录：匿名只开放单轮对话（不落库、不选模型），登录后才有历史会话
const isLoggedIn = computed(() => userStore.isLoggedIn())

// ============ 类型（前端展示用） ============

interface ChatMessage {
  id: string
  role: 'user' | 'assistant' | 'system' | 'tool'
  content: string
  timestamp: number
  usedModel?: string
  tokens?: { prompt: number; completion: number; total: number }
  latencyMs?: number
  error?: string
}

interface ChatSession {
  id: string            // 服务端 session id（string，避免 JS Number 精度丢失）
  title: string
  modelCode: string
  messages: ChatMessage[]
  messageCount: number  // 服务端统计
  lastMessageAt: number
}

// ============ 状态 ============

const models = ref<AiModelVO[]>([])
const selectedModelId = ref<number | null>(null)
const sessions = ref<ChatSession[]>([])
const currentSessionId = ref<string | null>(null)
const systemPrompt = ref<string>('')
const input = ref<string>('')
const sending = ref<boolean>(false)
const messageListRef = ref<HTMLElement | null>(null)

// ============ 计算属性 ============

// 匿名虚拟会话：仅存前端内存，invoke 不传 sessionId → 后端单轮无记忆、不落库
const anonSession = ref<ChatSession>({
  id: '',
  title: '访客对话（登录后自动保存）',
  modelCode: 'default',
  messages: [],
  messageCount: 0,
  lastMessageAt: Date.now(),
})

const currentSession = computed(() => {
  if (!isLoggedIn.value) return anonSession.value
  return sessions.value.find((s) => s.id === currentSessionId.value) || null
})

const canSend = computed(() => !sending.value && input.value.trim().length > 0)

// ============ 会话管理 ============

async function loadSessionList(): Promise<void> {
  try {
    const list = await listSessions()
    sessions.value = list.map(toClientSession)
    if (sessions.value.length === 0) {
      await createNewSession()
    } else {
      await switchSession(sessions.value[0].id)
    }
  } catch (e: any) {
    ElMessage.error('加载会话列表失败：' + (e?.message || '未知错误'))
  }
}

function toClientSession(s: ChatSessionListItemVO): ChatSession {
  return {
    id: s.id,
    title: s.title,
    modelCode: s.modelCode,
    messages: [],
    messageCount: s.messageCount,
    lastMessageAt: new Date(s.lastMessageAt).getTime(),
  }
}

async function createNewSession(): Promise<void> {
  const modelCode = selectedModelId.value
    ? (models.value.find((m) => m.id === selectedModelId.value)?.modelCode ?? 'mock-gpt')
    : 'mock-gpt'
  try {
    const { createSession } = await import('@/api/chatSession')
    const s = await createSession(modelCode)
    const cs = toClientSession(s)
    sessions.value.unshift(cs)
    currentSessionId.value = cs.id
  } catch (e: any) {
    ElMessage.error('创建会话失败：' + (e?.message || '未知错误'))
  }
}

async function switchSession(id: string): Promise<void> {
  currentSessionId.value = id
  const s = sessions.value.find((x) => x.id === id)
  if (!s) return
  try {
    const msgs = await listMessages(id)
    s.messages = msgs.map(toClientMessage)
    await nextTick()
    scrollToBottom()
  } catch (e: any) {
    ElMessage.error('加载消息失败：' + (e?.message || '未知错误'))
  }
}

function toClientMessage(m: ChatMessageVO): ChatMessage {
  return {
    id: 'msg-' + m.id,
    role: m.role as ChatMessage['role'],
    content: m.content,
    timestamp: new Date(m.createTime).getTime(),
    usedModel: m.usedModel,
    tokens: { prompt: m.totalTokens ?? 0, completion: 0, total: m.totalTokens ?? 0 },
    latencyMs: m.latencyMs,
    error: m.errorMessage,
  }
}

async function deleteSessionAndSwitch(id: string): Promise<void> {
  try {
    await deleteSession(id)
    sessions.value = sessions.value.filter((s) => s.id !== id)
    if (currentSessionId.value === id) {
      if (sessions.value.length === 0) await createNewSession()
      else await switchSession(sessions.value[0].id)
    }
  } catch (e: any) {
    ElMessage.error('删除会话失败：' + (e?.message || '未知错误'))
  }
}

function clearCurrentMessages(): void {
  if (!currentSession.value) return
  if (currentSession.value.messages.length === 0) return
  if (!isLoggedIn.value) {
    // 匿名：直接清空内存消息
    currentSession.value.messages = []
    ElMessage.info('已清空当前对话')
    return
  }
  ElMessage.info('清空消息 = 软删除会话后新建（避免历史污染）')
  deleteSessionAndSwitch(currentSession.value.id)
}

// ============ 模型加载 ============

async function loadModels(): Promise<void> {
  try {
    models.value = await listModels()
    const def = models.value.find((m) => m.isDefault && m.modelType === 'CHAT')
    if (def) selectedModelId.value = def.id
    else if (models.value.length > 0) selectedModelId.value = models.value[0].id
  } catch (e: any) {
    ElMessage.error('加载模型列表失败：' + (e?.message || '未知错误'))
  }
}

// ============ 发送消息 ============

async function sendMessage(): Promise<void> {
  if (!canSend.value || !currentSession.value) return

  const userContent = input.value.trim()
  input.value = ''

  // 1. 追加 user 消息（本地立即展示）
  const userMsg: ChatMessage = {
    id: 'msg-local-' + Date.now(),
    role: 'user',
    content: userContent,
    timestamp: Date.now(),
  }
  currentSession.value.messages.push(userMsg)

  sending.value = true
  try {
    // 2. 调 chat invoke
    //    登录：传 sessionId → 后端持久化 user + assistant；匿名：不传 → 单轮无记忆
    const vo: ChatInvokeVO = await chatInvoke({
      modelId: isLoggedIn.value ? (selectedModelId.value ?? undefined) : undefined,
      systemPrompt: systemPrompt.value.trim() || undefined,
      userInput: userContent,
      sessionId: isLoggedIn.value ? currentSession.value.id : undefined,
    })

    // 3. 追加 AI 消息
    const aiMsg: ChatMessage = {
      id: 'msg-local-' + Date.now() + '-ai',
      role: 'assistant',
      content: vo.content,
      timestamp: Date.now(),
      usedModel: vo.usedModel,
      tokens: {
        prompt: vo.promptTokens,
        completion: vo.completionTokens,
        total: vo.totalTokens,
      },
      latencyMs: vo.latencyMs,
    }
    currentSession.value.messages.push(aiMsg)
    currentSession.value.messageCount += 2

    // 首次消息时自动取标题（取用户消息前 20 字符）；匿名虚拟会话不改标题
    const userCount = currentSession.value.messages.filter((m) => m.role === 'user').length
    if (isLoggedIn.value && userCount === 1 && currentSession.value.title === '新对话') {
      currentSession.value.title = userContent.slice(0, 20)
    }
  } catch (e: any) {
    const aiMsg: ChatMessage = {
      id: 'msg-local-' + Date.now() + '-err',
      role: 'assistant',
      content: '（调用失败）',
      timestamp: Date.now(),
      error: e?.message || '未知错误',
    }
    currentSession.value.messages.push(aiMsg)
    ElMessage.error('对话调用失败：' + (e?.message || '未知错误'))
  } finally {
    sending.value = false
    await nextTick()
    scrollToBottom()
  }
}

function scrollToBottom(): void {
  if (messageListRef.value) {
    messageListRef.value.scrollTop = messageListRef.value.scrollHeight
  }
}

// ============ 工具 ============

function formatTime(ts: number): string {
  const d = new Date(ts)
  return `${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
}

// ============ 生命周期 ============

onMounted(async () => {
  if (isLoggedIn.value) {
    await loadModels()
    await loadSessionList()
  } else {
    // 匿名：不拉模型/历史（后端 listModels 需登录），清空内存消息即可
    anonSession.value.messages = []
    currentSessionId.value = ''
  }
})
</script>

<template>
  <div class="ai-chat-lab">
    <!-- 左侧：对话历史（仅登录展示，匿名隐藏） -->
    <aside v-if="isLoggedIn" class="history-panel">
      <div class="history-header">
        <span class="title">对话历史</span>
        <el-button text type="primary" :icon="ChatLineSquare" @click="createNewSession">
          新对话
        </el-button>
      </div>
      <ul class="history-list">
        <li
          v-for="s in sessions"
          :key="s.id"
          :class="{ active: s.id === currentSessionId }"
          @click="switchSession(s.id)"
        >
          <span class="sess-title">{{ s.title }}</span>
          <el-button
            text
            class="del-btn"
            :icon="Delete"
            @click.stop="deleteSessionAndSwitch(s.id)"
          />
        </li>
      </ul>
    </aside>

    <!-- 主区 -->
    <main class="chat-main">
      <div class="chat-header">
        <div style="display: flex; align-items: center; gap: 8px;">
          <span class="current-title">{{ currentSession?.title || '新对话' }}</span>
          <el-tag v-if="!isLoggedIn" type="info" size="small">访客模式 · 单轮对话（登录后自动保存历史）</el-tag>
        </div>
        <div class="header-actions">
          <template v-if="isLoggedIn">
            <el-select
              v-model="selectedModelId"
              placeholder="选择模型"
              class="model-select"
              size="default"
            >
              <el-option
                v-for="m in models"
                :key="m.id"
                :label="`${m.modelName} (${m.modelCode})`"
                :value="m.id"
              />
            </el-select>
          </template>
          <el-tag v-else type="warning" size="small">默认模型</el-tag>
          <el-button :icon="Delete" @click="clearCurrentMessages">清空</el-button>
        </div>
      </div>

      <el-collapse class="system-collapse">
        <el-collapse-item title="系统提示词（可选）" name="system">
          <el-input
            v-model="systemPrompt"
            type="textarea"
            :rows="3"
            placeholder="例如：你是一个友善的小说创作助手，擅长玄幻题材..."
          />
        </el-collapse-item>
      </el-collapse>

      <div ref="messageListRef" class="message-list">
        <div v-if="!currentSession || currentSession.messages.length === 0" class="empty-tip">
          <p>👋 开始你的 AI 对话测试</p>
          <p class="hint">输入消息，Enter 发送 / Shift+Enter 换行</p>
        </div>
        <div
          v-for="m in currentSession?.messages || []"
          :key="m.id"
          :class="['msg', `msg-${m.role}`]"
        >
          <div class="msg-bubble">
            <div class="msg-meta">
              <span class="msg-role">
                {{ m.role === 'user' ? '我' : (m.error ? '失败' : 'AI') }}
              </span>
              <span class="msg-time">{{ formatTime(m.timestamp) }}</span>
            </div>
            <div class="msg-content">{{ m.content }}</div>
            <div v-if="m.error" class="msg-error">⚠️ {{ m.error }}</div>
            <div v-else-if="m.tokens && m.tokens.total > 0" class="msg-stats">
              {{ m.usedModel }} · {{ m.tokens.total }} tokens · {{ m.latencyMs }}ms
            </div>
          </div>
        </div>
      </div>

      <div class="input-area">
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          placeholder="输入消息，Enter 发送 / Shift+Enter 换行"
          :disabled="sending"
          @keydown.enter.exact.prevent="sendMessage"
        />
        <el-button
          type="primary"
          :icon="Promotion"
          :loading="sending"
          :disabled="!canSend"
          @click="sendMessage"
        >
          发送
        </el-button>
      </div>
    </main>
  </div>
</template>

<style scoped>
.ai-chat-lab {
  display: flex;
  height: calc(100vh - 100px);
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
}
.history-panel {
  width: 240px;
  background: #fafafa;
  border-right: 1px solid #ebeef5;
  display: flex;
  flex-direction: column;
}
.history-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  border-bottom: 1px solid #ebeef5;
}
.history-header .title {
  font-weight: 600;
  color: #303133;
}
.history-list {
  list-style: none;
  margin: 0;
  padding: 8px 0;
  overflow-y: auto;
  flex: 1;
}
.history-list li {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 16px;
  cursor: pointer;
  transition: background 0.2s;
  font-size: 14px;
}
.history-list li:hover {
  background: #f0f2f5;
}
.history-list li.active {
  background: #ecf5ff;
  color: #409eff;
}
.history-list .sess-title {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.history-list .del-btn {
  visibility: hidden;
}
.history-list li:hover .del-btn {
  visibility: visible;
}
.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  background: #fff;
}
.chat-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 20px;
  border-bottom: 1px solid #ebeef5;
}
.current-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.header-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}
.model-select {
  width: 220px;
}
.system-collapse {
  border-bottom: 1px solid #ebeef5;
}
.system-collapse :deep(.el-collapse-item__header) {
  padding: 0 20px;
  font-size: 13px;
  color: #909399;
}
.message-list {
  flex: 1;
  overflow-y: auto;
  padding: 20px;
  background: #f5f7fa;
}
.empty-tip {
  text-align: center;
  padding: 80px 20px;
  color: #909399;
}
.empty-tip p {
  margin: 8px 0;
}
.empty-tip .hint {
  font-size: 13px;
  color: #c0c4cc;
}
.msg {
  display: flex;
  margin-bottom: 16px;
}
.msg-user {
  justify-content: flex-end;
}
.msg-assistant {
  justify-content: flex-start;
}
.msg-bubble {
  max-width: 70%;
  padding: 10px 14px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid #ebeef5;
}
.msg-user .msg-bubble {
  background: #409eff;
  color: #fff;
  border-color: #409eff;
}
.msg-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  margin-bottom: 4px;
  opacity: 0.8;
}
.msg-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 14px;
  line-height: 1.6;
}
.msg-error {
  margin-top: 6px;
  font-size: 12px;
  color: #f56c6c;
}
.msg-stats {
  margin-top: 6px;
  font-size: 11px;
  color: #909399;
}
.msg-user .msg-stats {
  color: rgba(255, 255, 255, 0.85);
}
.input-area {
  display: flex;
  gap: 8px;
  padding: 16px 20px;
  border-top: 1px solid #ebeef5;
  background: #fff;
}
.input-area :deep(.el-input) {
  flex: 1;
}
</style>