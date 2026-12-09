<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { marked } from 'marked'
import { ChatDotRound, Promotion, Refresh, User } from '@element-plus/icons-vue'
import { parseSseFrame, type StreamEventPayload } from './utils/sse'

interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  html?: string
  refused?: boolean
  loading?: boolean
  time: string
  trace?: string[]
  elapsedMs?: number
}

const messages = ref<ChatMessage[]>([])
const input = ref('')
const sessionId = ref<string | null>(null)
const sending = ref(false)
const listRef = ref<HTMLElement>()

const suggestions = [
  '广发沪深300ETF联接A的产品类型和跟踪标的是什么？',
  '帮我看看 test-r4-02 的持仓盈亏',
  '它的管理费是多少？',
]

function renderMarkdown(text: string): string {
  return marked.parse(text, { async: false }) as string
}

function now(): string {
  return new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
}

function scrollToBottom() {
  nextTick(() => {
    if (listRef.value) {
      listRef.value.scrollTop = listRef.value.scrollHeight
    }
  })
}

async function send(textOverride?: string) {
  const text = (textOverride ?? input.value).trim()
  if (!text || sending.value) return

  messages.value.push({ role: 'user', content: text, time: now() })
  input.value = ''
  sending.value = true

  const loading = reactive<ChatMessage>({
    role: 'assistant',
    content: '',
    loading: true,
    time: now(),
  })
  messages.value.push(loading)
  scrollToBottom()

  try {
    const body: Record<string, string> = { message: text }
    if (sessionId.value) body.sessionId = sessionId.value
    const resp = await fetch('/api/chat/stream', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    })
    if (!resp.ok || !resp.body) {
      throw new Error(`HTTP ${resp.status}`)
    }

    const reader = resp.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''

    const handleFrame = (frame: string) => {
      const { data } = parseSseFrame(frame)
      if (!data) return
      const payload = JSON.parse(data) as StreamEventPayload
      if (payload.sessionId) sessionId.value = payload.sessionId
      if (payload.type === 'delta') {
        loading.content += payload.content
        loading.html = renderMarkdown(loading.content)
        loading.refused = payload.refused
        loading.loading = false
        scrollToBottom()
      } else if (payload.type === 'done') {
        loading.refused = payload.refused
        loading.trace = payload.trace || []
        loading.elapsedMs = payload.elapsedMs
        loading.loading = false
      } else if (payload.type === 'error') {
        loading.content = payload.content || '抱歉，服务暂时不可用，请稍后重试。'
        loading.refused = true
        loading.trace = payload.trace || []
        loading.elapsedMs = payload.elapsedMs
        loading.loading = false
      }
    }

    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, '\n')
      let index: number
      while ((index = buffer.indexOf('\n\n')) >= 0) {
        const frame = buffer.slice(0, index)
        buffer = buffer.slice(index + 2)
        if (frame.trim()) handleFrame(frame)
      }
    }
    if (buffer.trim()) handleFrame(buffer)
    loading.time = now()
  } catch (e) {
    if (!loading.content) {
      loading.content = '请求失败：' + (e as Error).message
    }
    loading.refused = true
    loading.time = now()
  } finally {
    loading.html = renderMarkdown(loading.content)
    loading.loading = false
    sending.value = false
    scrollToBottom()
  }
}

function newSession() {
  messages.value = []
  sessionId.value = null
  input.value = ''
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    send()
  }
}
</script>

<template>
  <div class="chat-app">
    <header class="chat-header">
      <div class="brand">
        <div class="brand-logo">
          <el-icon :size="22"><ChatDotRound /></el-icon>
        </div>
        <div class="brand-text">
          <div class="brand-title">AI 财富智能体</div>
          <div class="brand-sub">产品洞察 · 持仓诊断 · 资产配置</div>
        </div>
      </div>
      <div class="header-actions">
        <span v-if="sessionId" class="session-chip" :title="sessionId">
          会话 {{ sessionId.slice(0, 8) }}
        </span>
        <el-button :icon="Refresh" round @click="newSession">新会话</el-button>
      </div>
    </header>

    <div ref="listRef" class="chat-list">
      <div class="chat-inner">
        <div v-if="messages.length === 0" class="welcome">
          <div class="welcome-logo">
            <el-icon :size="36"><ChatDotRound /></el-icon>
          </div>
          <h2>你好，我是你的财富智能助手</h2>
          <p>可以帮你查产品档案、费率、基金经理，做持仓诊断与资产配置分析。</p>
          <div class="suggestions">
            <button v-for="s in suggestions" :key="s" class="suggestion-chip" @click="send(s)">
              {{ s }}
            </button>
          </div>
        </div>

        <div v-for="(m, i) in messages" :key="i" class="msg-row" :class="m.role">
          <div class="avatar" :class="m.role">
            <el-icon v-if="m.role === 'user'" :size="16"><User /></el-icon>
            <el-icon v-else :size="16"><ChatDotRound /></el-icon>
          </div>
          <div class="msg-body">
            <div class="bubble" :class="{ refused: m.refused }">
              <span v-if="m.loading" class="loading">
                <span class="dot"></span><span class="dot"></span><span class="dot"></span>
              </span>
              <div v-else-if="m.role === 'assistant'" class="md" v-html="m.html || m.content"></div>
              <span v-else class="plain">{{ m.content }}</span>
            </div>
            <div class="meta">
              <el-tag v-if="m.refused && !m.loading" type="danger" size="small" effect="light"
                >合规拦截</el-tag
              >
              <span class="time">{{ m.time }}</span>
            </div>
            <div v-if="m.role === 'assistant' && m.trace && m.trace.length" class="trace">
              <span class="trace-label">调用工具</span>
              <span v-for="t in m.trace" :key="t" class="trace-chip">{{ t }}</span>
              <span v-if="m.elapsedMs != null" class="trace-ms">{{ m.elapsedMs }}ms</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <footer class="composer-wrap">
      <div class="composer">
        <el-input
          v-model="input"
          type="textarea"
          :autosize="{ minRows: 1, maxRows: 4 }"
          resize="none"
          placeholder="输入问题，Enter 发送，Shift+Enter 换行"
          class="composer-input"
          @keydown="onKeydown"
        />
        <el-button
          type="primary"
          :icon="Promotion"
          :loading="sending"
          class="send-btn"
          @click="send()"
          >发送</el-button
        >
      </div>
      <div class="composer-tip">内容由 AI 生成，仅供参考，不构成投资建议</div>
    </footer>
  </div>
</template>

<style scoped>
.chat-app {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: linear-gradient(160deg, #eef2f7 0%, #e8ecf4 40%, #eef2f7 100%);
}

/* 顶部 */
.chat-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 22px;
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  position: sticky;
  top: 0;
  z-index: 10;
}
.brand {
  display: flex;
  align-items: center;
  gap: 12px;
}
.brand-logo {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: linear-gradient(135deg, #1a73e8, #4a90ff);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 12px rgba(26, 115, 232, 0.3);
}
.brand-title {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.2;
}
.brand-sub {
  font-size: 12px;
  color: #8a94a6;
  margin-top: 2px;
}
.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.session-chip {
  font-size: 12px;
  color: #8a94a6;
  background: #f1f4f9;
  padding: 4px 10px;
  border-radius: 999px;
}

/* 消息区 */
.chat-list {
  flex: 1;
  overflow-y: auto;
  padding: 28px 20px;
}
.chat-inner {
  max-width: 860px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 22px;
}

/* 欢迎页 */
.welcome {
  margin: 6vh auto 0;
  text-align: center;
  max-width: 560px;
}
.welcome-logo {
  width: 72px;
  height: 72px;
  margin: 0 auto 18px;
  border-radius: 22px;
  background: linear-gradient(135deg, #1a73e8, #4a90ff);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 10px 28px rgba(26, 115, 232, 0.32);
}
.welcome h2 {
  margin: 0 0 10px;
  font-size: 22px;
  font-weight: 600;
}
.welcome p {
  margin: 0 0 26px;
  color: #6b7280;
  font-size: 14px;
  line-height: 1.7;
}
.suggestions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  align-items: center;
}
.suggestion-chip {
  width: 100%;
  max-width: 460px;
  padding: 12px 18px;
  font-size: 14px;
  color: #374151;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
  text-align: left;
}
.suggestion-chip:hover {
  border-color: #1a73e8;
  color: #1a73e8;
  box-shadow: 0 4px 14px rgba(26, 115, 232, 0.12);
  transform: translateY(-1px);
}

/* 单条消息 */
.msg-row {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}
.msg-row.user {
  flex-direction: row-reverse;
}
.avatar {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
}
.avatar.assistant {
  background: linear-gradient(135deg, #1a73e8, #4a90ff);
  box-shadow: 0 3px 8px rgba(26, 115, 232, 0.28);
}
.avatar.user {
  background: linear-gradient(135deg, #34d399, #10b981);
  box-shadow: 0 3px 8px rgba(16, 185, 129, 0.28);
}
.msg-body {
  max-width: 78%;
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.msg-row.user .msg-body {
  align-items: flex-end;
}
.bubble {
  padding: 12px 16px;
  border-radius: 16px;
  font-size: 14px;
  line-height: 1.7;
  word-break: break-word;
}
.msg-row.user .bubble {
  background: linear-gradient(135deg, #1a73e8, #3b82f6);
  color: #fff;
  border-bottom-right-radius: 5px;
  box-shadow: 0 3px 10px rgba(26, 115, 232, 0.22);
  white-space: pre-wrap;
}
.msg-row.assistant .bubble {
  background: #fff;
  color: #222;
  border: 1px solid #eef0f4;
  border-bottom-left-radius: 5px;
  box-shadow: 0 2px 8px rgba(17, 24, 39, 0.05);
}
.msg-row.assistant .bubble.refused {
  background: #fef2f2;
  border-color: #fecaca;
}
.meta {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 4px;
}
.time {
  font-size: 11px;
  color: #9ca3af;
}
.trace {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding: 4px 6px;
}
.trace-label {
  font-size: 11px;
  color: #9ca3af;
}
.trace-chip {
  font-size: 11px;
  color: #5b6472;
  background: #eef2f7;
  padding: 2px 8px;
  border-radius: 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
.trace-ms {
  font-size: 11px;
  color: #9ca3af;
}

/* 加载动画 */
.loading {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  padding: 2px 0;
}
.loading .dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #c0c7d4;
  animation: blink 1.2s infinite ease-in-out;
}
.loading .dot:nth-child(2) {
  animation-delay: 0.2s;
}
.loading .dot:nth-child(3) {
  animation-delay: 0.4s;
}
@keyframes blink {
  0%,
  80%,
  100% {
    opacity: 0.25;
    transform: scale(0.8);
  }
  40% {
    opacity: 1;
    transform: scale(1);
  }
}

/* markdown 渲染 */
.md :deep(table) {
  border-collapse: collapse;
  margin: 10px 0;
  width: 100%;
  font-size: 13px;
}
.md :deep(th),
.md :deep(td) {
  border: 1px solid #e5e7eb;
  padding: 7px 10px;
  text-align: left;
}
.md :deep(th) {
  background: #f5f7fa;
  font-weight: 600;
}
.md :deep(p) {
  margin: 5px 0;
}
.md :deep(ul),
.md :deep(ol) {
  margin: 5px 0;
  padding-left: 22px;
}
.md :deep(li) {
  margin: 3px 0;
}
.md :deep(code) {
  background: #f5f7fa;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 13px;
}
.md :deep(pre) {
  background: #f5f7fa;
  padding: 12px;
  border-radius: 8px;
  overflow-x: auto;
}
.md :deep(strong) {
  font-weight: 600;
}

/* 输入区 */
.composer-wrap {
  padding: 14px 20px 10px;
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(10px);
  border-top: 1px solid rgba(0, 0, 0, 0.05);
}
.composer {
  max-width: 860px;
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 10px;
}
.composer-input :deep(.el-textarea__inner) {
  border-radius: 12px;
  padding: 11px 14px;
  font-size: 14px;
  box-shadow: none;
}
.composer-input :deep(.el-textarea__inner:focus) {
  border-color: #1a73e8;
}
.send-btn {
  flex-shrink: 0;
  height: 42px;
  border-radius: 12px;
  padding: 0 22px;
}
.composer-tip {
  max-width: 860px;
  margin: 8px auto 0;
  text-align: center;
  font-size: 11px;
  color: #b0b7c3;
}

/* 滚动条 */
.chat-list::-webkit-scrollbar {
  width: 6px;
}
.chat-list::-webkit-scrollbar-thumb {
  background: #d3d9e3;
  border-radius: 3px;
}
</style>
