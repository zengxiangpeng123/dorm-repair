<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { aiSettingsApi } from '../../api/ai'
import { describeError } from '../../api/request'

const config = ref(null)
const loading = ref(true)
const saving = ref(false)
const testing = ref(false)
const error = ref('')
const notice = ref('')
const showKey = ref(false)
const form = reactive({
  mode: 'rules',
  baseUrl: 'https://api.agnes-ai.cn/v1',
  model: 'agnes-3.0-flash',
  apiKey: '',
  timeoutSeconds: 20,
  cacheTtlSeconds: 3600,
  maxRetries: 1
})

const dirty = computed(() => Boolean(config.value) && (
  form.mode !== config.value.mode ||
  form.baseUrl !== config.value.baseUrl ||
  form.model !== config.value.model ||
  Boolean(form.apiKey) ||
  Number(form.timeoutSeconds) !== Number(config.value.timeoutSeconds) ||
  Number(form.cacheTtlSeconds) !== Number(config.value.cacheTtlSeconds) ||
  Number(form.maxRetries) !== Number(config.value.maxRetries)
))
const ready = computed(() => Boolean(config.value?.apiKeyConfigured || form.apiKey.trim()))
const statusLabel = computed(() => {
  if (!config.value) return loading.value ? '读取中' : '配置不可用'
  if (config.value.mode === 'rules') return '规则模式'
  if (config.value.llmEnabled) return '模型增强已开启'
  return '模型待完成配置'
})

function hydrate (value) {
  config.value = value
  form.mode = value.mode || 'rules'
  form.baseUrl = value.baseUrl || 'https://api.agnes-ai.cn/v1'
  form.model = value.model || 'agnes-3.0-flash'
  form.apiKey = ''
  form.timeoutSeconds = value.timeoutSeconds || 20
  form.cacheTtlSeconds = value.cacheTtlSeconds || 3600
  form.maxRetries = value.maxRetries ?? 1
}

async function load () {
  loading.value = true
  error.value = ''
  try {
    hydrate(await aiSettingsApi.get())
  } catch (e) {
    error.value = describeError(e)
  } finally {
    loading.value = false
  }
}

function useAgnesPreset () {
  form.mode = 'llm'
  form.baseUrl = 'https://api.agnes-ai.cn/v1'
  form.model = 'agnes-3.0-flash'
  form.timeoutSeconds = 20
  notice.value = '已填入 Agnes 3.0 Flash 推荐参数，保存后生效'
}

function body () {
  return {
    mode: form.mode,
    baseUrl: form.baseUrl.trim(),
    model: form.model.trim(),
    apiKey: form.apiKey.trim(),
    timeoutSeconds: Number(form.timeoutSeconds),
    cacheTtlSeconds: Number(form.cacheTtlSeconds),
    maxRetries: Number(form.maxRetries)
  }
}

async function testConnection () {
  testing.value = true
  error.value = ''
  notice.value = ''
  try {
    const result = await aiSettingsApi.test(body())
    if (result.ok) notice.value = `${result.message} · ${result.model} · ${result.latencyMs} ms`
    else error.value = result.message || '连接测试失败'
  } catch (e) {
    error.value = describeError(e)
  } finally {
    testing.value = false
  }
}

async function save () {
  saving.value = true
  error.value = ''
  notice.value = ''
  try {
    hydrate(await aiSettingsApi.save(body()))
    notice.value = form.mode === 'llm' ? '模型配置已保存并立即生效' : '规则模式已保存并立即生效'
  } catch (e) {
    error.value = describeError(e)
  } finally {
    saving.value = false
  }
}

defineExpose({ load })
onMounted(load)
</script>

<template>
  <section class="settings-page" aria-label="AI 模型设置">
    <div class="settings-hero">
      <div><h2>当前配置</h2><small>{{ config?.model || '尚未读取' }} · {{ config?.apiKeyConfigured ? '密钥已配置' : '密钥未配置' }}</small></div>
      <div class="status-card" aria-live="polite"><b>{{ statusLabel }}</b><span v-if="dirty">有未保存的修改</span></div>
    </div>
    <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    <p v-else-if="notice" class="notice success" role="status">{{ notice }}</p>

    <div class="settings-grid">
      <section class="setting-card">
        <header><div><b>运行模式</b><small>决定请求是否调用外部模型</small></div><span>{{ form.mode === 'llm' ? '模型增强' : '本地规则' }}</span></header>
        <div class="mode-switch" role="radiogroup" aria-label="AI 运行模式">
          <button type="button" :class="{ active: form.mode === 'rules' }" role="radio" :aria-checked="form.mode === 'rules'" @click="form.mode = 'rules'">
            <b>规则模式</b><small>使用本地规则处理</small>
          </button>
          <button type="button" :class="{ active: form.mode === 'llm' }" role="radio" :aria-checked="form.mode === 'llm'" @click="form.mode = 'llm'">
            <b>模型增强</b><small>调用下方配置的模型</small>
          </button>
        </div>
      </section>

      <section class="setting-card provider-card">
        <header><div><b>模型提供方</b><small>OpenAI 兼容 Chat Completions</small></div><button class="preset" type="button" @click="useAgnesPreset">使用 Agnes 推荐配置</button></header>
        <div class="form-grid">
          <label class="wide">接口地址<input v-model="form.baseUrl" type="url" autocomplete="off" placeholder="https://api.agnes-ai.cn/v1" /></label>
          <label>模型名称<input v-model="form.model" autocomplete="off" placeholder="agnes-3.0-flash" /></label>
          <label>单次超时（秒）<input v-model.number="form.timeoutSeconds" class="num" type="number" min="1" max="60" /></label>
          <label class="wide">API 密钥
            <div class="secret-input">
              <input v-model="form.apiKey" :type="showKey ? 'text' : 'password'" autocomplete="new-password" :placeholder="config?.apiKeyConfigured ? `已配置 ${config.apiKeyHint}，留空不修改` : '请输入 API 密钥'" />
              <button type="button" @click="showKey = !showKey">{{ showKey ? '隐藏' : '显示' }}</button>
            </div>
            <small class="field-help">已保存的密钥不会回显。留空可保留原密钥。</small>
          </label>
        </div>
      </section>

      <section class="setting-card advanced-card">
        <header><div><b>降级与缓存</b><small>模型超时后自动回退规则结果</small></div></header>
        <div class="form-grid three">
          <label>缓存有效期（秒）<input v-model.number="form.cacheTtlSeconds" class="num" type="number" min="60" max="86400" /></label>
          <label>最多重试次数<input v-model.number="form.maxRetries" class="num" type="number" min="0" max="3" /></label>
        </div>
      </section>
    </div>

    <footer class="settings-actions">
      <div class="safety-note">
        <span>使用范围</span>
        <p>模型只参与故障建议和管理问答，不执行派工、审批、停用账号或修改工单状态。</p>
      </div>
      <div class="action-buttons">
        <button class="btn ghost" type="button" :disabled="saving || testing || loading || !form.model.trim() || !ready" @click="testConnection">{{ testing ? '测试中…' : '测试连接' }}</button>
        <button class="btn primary" type="button" :disabled="testing || saving || loading || !dirty || (form.mode === 'llm' && !ready) || !form.baseUrl.trim() || !form.model.trim()" @click="save">{{ saving ? '保存中…' : '保存并生效' }}</button>
      </div>
    </footer>
  </section>
</template>

<style scoped>
.settings-page { display: grid; gap: 16px; font-size: 14px; overflow-wrap: anywhere; }
.settings-hero, .settings-actions, .setting-card { border: 1px solid var(--line); border-radius: 16px; background: white; box-shadow: var(--sh-sm); padding: 20px; min-width: 0; }
.settings-hero, .settings-actions, header, .status-card, .action-buttons { display: flex; gap: 12px; justify-content: space-between; align-items: center; flex-wrap: wrap; }
.settings-hero { background: var(--navy); color: white; }
.settings-hero small { color: #cfdfef; }
.status-card b, .status-card span { border-radius: 8px; background: #ffffff1f; padding: 8px 12px; }
.status-card span { color: #ffdda3; }
h2, header b { font-size: 17px; margin: 0; }
small { display: block; margin-top: 5px; color: var(--ink-2); font-size: 13px; line-height: 1.55; font-weight: normal; }
.settings-grid { display: grid; grid-template-columns: minmax(285px, 2fr) minmax(0, 3fr); gap: 16px; }
.provider-card { grid-column: 2; grid-row: 1 / span 2; }
.mode-switch, .form-grid { display: grid; gap: 14px; margin-top: 20px; }
.mode-switch { grid-template-columns: repeat(auto-fit, minmax(min(155px, 100%),1fr)); }
.mode-switch button { text-align: left; padding: 14px; border-radius: 12px; }
.mode-switch button.active { border-color: var(--accent); color: #143e83; background: #edf4ff; }
.form-grid { grid-template-columns: repeat(2,minmax(0,1fr)); }
.wide { grid-column: 1 / -1; }
label { font-weight: 600; }
input, button { border: 1px solid var(--control-line); border-radius: 10px; background: white; font: inherit; color: var(--ink); min-height: 44px; padding: 9px 12px; }
input { margin-top: 8px; display: block; width: 100%; min-width: 0; font-weight: normal; }
button { font-weight: 600; cursor: pointer; }
button:hover { border-color: var(--accent); }
button:disabled { opacity: .5; cursor: not-allowed; }
.secret-input { display: flex; align-items: end; gap: 8px; }
.secret-input button { flex: none; }
.primary { background: var(--accent); color: white; border-color: transparent; }
.preset { color: var(--accent); border-color: var(--line); }
.safety-note { flex: 1 1 340px; }
.safety-note span { font-weight: 650; }
.safety-note p { margin: 6px 0 0; color: var(--ink-2); line-height: 1.6; }
.notice { padding: 14px; border-radius: 12px; margin: 0; }
.error { background: #fff0ed; color: var(--danger); }
.success { background: #e4f3eb; color: #135c46; }
@media(max-width:980px) {
  .settings-grid { grid-template-columns: minmax(0,1fr); }
  .provider-card { grid-column: auto; grid-row: auto; }
  input { font-size: 16px; }
}
@media(max-width:560px) {
  .form-grid { grid-template-columns: minmax(0,1fr); }
  .action-buttons { width: 100%; gap: 6px; }
  .action-buttons button { flex: 1; padding-inline: 4px; }
}
</style>
