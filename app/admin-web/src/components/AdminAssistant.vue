<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { assistantApi } from '../api/assistant'
import { describeError } from '../api/request'

const props = defineProps({ open: { type: Boolean, default: false } })
const emit = defineEmits(['update:open'])
const messageList = ref(null)
const input = ref(null)
const text = ref('')
const busy = ref(false)
const messages = ref([{ id: 1, role: 'assistant', content: '我是管理台只读助手。可以帮你查看当前待办、需要关注的工单、AI 复核情况和人员配置。', source: 'intro' }])
const suggestions = ref(['当前总体情况如何？', '哪些工单需要关注？', 'AI 复核情况如何？', '人员配置是否正常？'])

const sourceLabel = (source) => ({ 'local-rule': '本地规则', llm: '模型增强', 'local-fallback': '离线摘要', intro: '只读助手' })[source] || '只读助手'

function close () { emit('update:open', false) }

async function scrollToBottom () {
  await nextTick()
  if (messageList.value) messageList.value.scrollTop = messageList.value.scrollHeight
}

async function ask (question) {
  const value = String(question ?? text.value).trim()
  if (!value || busy.value) return
  const id = Date.now() + Math.random()
  messages.value.push({ id, role: 'user', content: value })
  text.value = ''
  busy.value = true
  await scrollToBottom()
  try {
    const result = await assistantApi.chat(value)
    messages.value.push({ id: id + 1, role: 'assistant', content: result.answer, source: result.source, latencyMs: result.latencyMs })
    suggestions.value = result.suggestions?.length ? result.suggestions : suggestions.value
  } catch (error) {
    messages.value.push({ id: id + 1, role: 'assistant', content: describeError(error) || '助手暂时无法回答，请稍后再试。', source: 'local-fallback' })
    suggestions.value = ['当前总体情况如何？', '哪些工单需要关注？']
  } finally {
    busy.value = false
    await scrollToBottom()
    await nextTick()
    input.value?.focus()
  }
}

function onKeydown (event) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    ask()
  }
}
function onEscape (event) {
  if (event.key === 'Escape' && props.open) close()
}
watch(() => props.open, async (open) => {
  if (!open) return
  await nextTick()
  input.value?.focus()
  await scrollToBottom()
})
onMounted(() => window.addEventListener('keydown', onEscape))
onBeforeUnmount(() => window.removeEventListener('keydown', onEscape))
</script>

<template>
  <Teleport to="body">
    <Transition name="assistant">
      <div v-if="open" class="assistant-mask" @click.self="close">
        <aside class="assistant-panel" role="dialog" aria-modal="true" aria-labelledby="assistant-title">
          <header class="assistant-head">
            <div class="assistant-brand">
              <span class="assistant-mark" aria-hidden="true">AI</span>
              <div><h2 id="assistant-title">工作台助手</h2><p>基于当前管理数据回答，只读且可追溯</p></div>
            </div>
            <button type="button" class="assistant-close" aria-label="关闭 AI 助手" @click="close">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18"/></svg>
            </button>
          </header>

          <div class="assistant-trust">
            <span><i></i> 实时数据</span><span>不执行写操作</span><span>会话仅保留在当前页面</span>
          </div>

          <div ref="messageList" class="assistant-messages" aria-live="polite" aria-label="助手对话记录">
            <article v-for="message in messages" :key="message.id" class="message" :class="message.role">
              <div v-if="message.role === 'assistant'" class="message-avatar" aria-hidden="true">AI</div>
              <div class="message-body">
                <div class="message-meta">
                  <b>{{ message.role === 'assistant' ? '工作台助手' : '我' }}</b>
                  <span v-if="message.role === 'assistant'">{{ sourceLabel(message.source) }}</span>
                </div>
                <p>{{ message.content }}</p>
                <small v-if="message.latencyMs">处理耗时 {{ message.latencyMs }} ms</small>
              </div>
            </article>
            <article v-if="busy" class="message assistant thinking" role="status">
              <div class="message-avatar" aria-hidden="true">AI</div>
              <div class="message-body"><span class="dots"><i></i><i></i><i></i></span><p>正在核对实时数据…</p></div>
            </article>
          </div>

          <div class="assistant-suggestions" aria-label="推荐问题">
            <button v-for="item in suggestions" :key="item" type="button" :disabled="busy" @click="ask(item)">{{ item }}</button>
          </div>

          <form class="assistant-composer" @submit.prevent="ask()">
            <label for="assistant-input">向工作台助手提问</label>
            <div class="composer-row">
              <textarea id="assistant-input" ref="input" v-model="text" maxlength="500" rows="2" placeholder="例如：当前有哪些需要优先处理的工单？" @keydown="onKeydown"></textarea>
              <button class="assistant-send" type="submit" :disabled="busy || !text.trim()" aria-label="发送问题">
                <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m4 4 17 8-17 8 3-8-3-8Z"/><path d="M7 12h14"/></svg>
              </button>
            </div>
            <p>Enter 发送 · Shift + Enter 换行 · 最多 500 字</p>
          </form>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.assistant-mask { position: fixed; inset: 0; z-index: 120; display: flex; justify-content: flex-end; padding: 14px; background: rgba(8,19,36,.32); backdrop-filter: blur(4px); }
.assistant-panel { width: min(450px, calc(100vw - 28px)); height: min(860px, calc(100vh - 28px)); display: flex; flex-direction: column; overflow: hidden; color: #182230; background: #fff; border: 1px solid rgba(255,255,255,.7); border-radius: 20px; box-shadow: 0 30px 90px rgba(7,25,50,.28); }
.assistant-head { flex: 0 0 auto; min-height: 108px; padding: 22px 22px 18px; display: flex; align-items: flex-start; gap: 12px; color: #fff; background: radial-gradient(280px 170px at 86% 4%, rgba(96,165,250,.28), transparent 70%), linear-gradient(145deg, #112e55, #071c38); }
.assistant-brand { flex: 1; min-width: 0; display: flex; gap: 12px; align-items: center; }
.assistant-mark { width: 42px; height: 42px; flex: 0 0 auto; display: grid; place-items: center; border-radius: 13px; color: #071c38; background: linear-gradient(145deg, #dbeafe, #60a5fa); font-size: 11px; font-weight: 900; letter-spacing: .04em; box-shadow: 0 10px 24px rgba(96,165,250,.22), inset 0 1px 0 rgba(255,255,255,.75); }
.assistant-brand h2 { margin: 0; font-size: 17px; letter-spacing: -.01em; }
.assistant-brand p { margin: 5px 0 0; color: #a9c5e7; font-size: 10.5px; }
.assistant-close { width: 36px; height: 36px; flex: 0 0 auto; display: grid; place-items: center; border: 1px solid rgba(255,255,255,.13); border-radius: 10px; color: #dbeafe; background: rgba(255,255,255,.06); cursor: pointer; }
.assistant-close:hover { background: rgba(255,255,255,.12); }
.assistant-close svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; }
.assistant-trust { flex: 0 0 auto; min-height: 35px; padding: 8px 16px; display: flex; align-items: center; gap: 8px; flex-wrap: wrap; color: #667085; background: #f7f9fc; border-bottom: 1px solid #e9eef5; font-size: 9.5px; }
.assistant-trust span { display: inline-flex; align-items: center; gap: 5px; }
.assistant-trust span + span::before { content: ''; width: 2px; height: 2px; margin-right: 2px; border-radius: 50%; background: #98a2b3; }
.assistant-trust i { width: 5px; height: 5px; border-radius: 50%; background: #12b76a; box-shadow: 0 0 0 3px rgba(18,183,106,.1); }
.assistant-messages { flex: 1; min-height: 0; overflow-y: auto; overscroll-behavior: contain; padding: 20px 18px 8px; background: linear-gradient(180deg,#fbfcfe,#fff); }
.message { display: flex; align-items: flex-start; gap: 9px; margin-bottom: 18px; }
.message.user { justify-content: flex-end; }
.message-avatar { width: 29px; height: 29px; flex: 0 0 auto; display: grid; place-items: center; margin-top: 1px; border-radius: 9px; color: #1d4ed8; background: #e6efff; font-size: 8px; font-weight: 900; }
.message-body { max-width: min(86%,345px); padding: 12px 13px; border: 1px solid #e7ecf3; border-radius: 4px 14px 14px 14px; background: #fff; box-shadow: 0 4px 14px rgba(16,24,40,.045); }
.message.user .message-body { color: #fff; border-color: #1d4ed8; border-radius: 14px 4px 14px 14px; background: linear-gradient(135deg,#1d4ed8,#2563eb); box-shadow: 0 8px 18px rgba(29,78,216,.16); }
.message-meta { display: flex; align-items: center; gap: 7px; margin-bottom: 6px; }
.message-meta b { color: #344054; font-size: 9.5px; font-weight: 800; }
.message-meta span { padding: 2px 5px; border-radius: 999px; color: #667085; background: #f2f5f9; font-size: 8px; }
.message.user .message-meta { justify-content: flex-end; }
.message.user .message-meta b { color: #eff6ff; }
.message-body p { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; font-size: 12px; line-height: 1.75; }
.message.user .message-body p { line-height: 1.6; }
.message-body > small { display: block; margin-top: 7px; color: #98a2b3; font-size: 8.5px; }
.thinking .dots { display: flex; align-items: center; gap: 4px; margin-bottom: 5px; }
.dots i { width: 5px; height: 5px; border-radius: 50%; background: #60a5fa; animation: pulse 1.1s infinite ease-in-out; }
.dots i:nth-child(2) { animation-delay: .15s; }.dots i:nth-child(3) { animation-delay: .3s; }
.assistant-suggestions { flex: 0 0 auto; display: flex; gap: 6px; overflow-x: auto; padding: 9px 16px 3px; background: #fff; scrollbar-width: none; }
.assistant-suggestions::-webkit-scrollbar { display: none; }
.assistant-suggestions button { min-height: 30px; flex: 0 0 auto; padding: 0 10px; border: 1px solid #dce5f2; border-radius: 999px; color: #34547d; background: #f7f9fd; font-size: 10px; font-weight: 650; cursor: pointer; }
.assistant-suggestions button:hover { border-color: #8fb3ea; color: #1d4ed8; }
.assistant-suggestions button:disabled { opacity: .5; cursor: not-allowed; }
.assistant-composer { flex: 0 0 auto; padding: 12px 16px 14px; border-top: 1px solid #eef2f7; background: #fff; }
.assistant-composer > label { display: block; margin-bottom: 7px; color: #475467; font-size: 9.5px; font-weight: 700; }
.composer-row { display: flex; align-items: flex-end; gap: 8px; }
.assistant-composer textarea { width: 100%; min-height: 60px; max-height: 120px; resize: vertical; padding: 10px 11px; border: 1px solid #d8e0e9; border-radius: 11px; outline: none; color: #182230; background: #fff; font: inherit; font-size: 12px; line-height: 1.55; }
.assistant-composer textarea:focus { border-color: #1d4ed8; box-shadow: 0 0 0 3px rgba(29,78,216,.1); }
.assistant-composer textarea::placeholder { color: #98a2b3; }
.assistant-send { width: 44px; height: 44px; flex: 0 0 auto; display: grid; place-items: center; border: 0; border-radius: 11px; color: #fff; background: #1d4ed8; box-shadow: 0 7px 16px rgba(29,78,216,.2); cursor: pointer; }
.assistant-send:hover:not(:disabled) { background: #1e40af; }.assistant-send:disabled { opacity: .42; cursor: not-allowed; box-shadow: none; }
.assistant-send svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
.assistant-composer > p { margin: 7px 0 0; color: #98a2b3; font-size: 8.5px; }
button:focus-visible, textarea:focus-visible { outline: 2px solid #60a5fa; outline-offset: 2px; }
@keyframes pulse { 0%,70%,100% { opacity:.35; transform:translateY(0); } 35% { opacity:1; transform:translateY(-2px); } }
.assistant-enter-active,.assistant-leave-active { transition:opacity .2s ease; }
.assistant-enter-active .assistant-panel,.assistant-leave-active .assistant-panel { transition:transform .24s ease; }
.assistant-enter-from,.assistant-leave-to { opacity:0; }
.assistant-enter-from .assistant-panel,.assistant-leave-to .assistant-panel { transform:translateX(26px); }
@media (max-width:640px) {
  .assistant-mask { padding:0; }
  .assistant-panel { width:100%; height:100dvh; max-height:none; border:0; border-radius:0; }
  .assistant-head { min-height:96px; padding:max(18px,env(safe-area-inset-top)) 18px 16px; }
  .assistant-trust { padding-inline:14px; }
  .assistant-close { width:44px; height:44px; }
  .assistant-suggestions button { min-height:44px; }
  .assistant-messages { padding-inline:14px; }
  .message-body { max-width:88%; }
  .assistant-composer { padding-bottom:max(12px,env(safe-area-inset-bottom)); }
}
@media (prefers-reduced-motion:reduce) { *,*::before,*::after { transition:none !important; animation-duration:.01ms !important; animation-iteration-count:1 !important; } }
</style>
