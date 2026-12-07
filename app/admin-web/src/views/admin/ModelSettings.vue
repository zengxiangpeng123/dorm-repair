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
  if (!config.value) return '读取中'
  if (config.value.mode === 'rules') return '规则模式'
  if (config.value.llmEnabled) return '模型已连接'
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
      <div>
        <span class="eyebrow">AI RUNTIME · 模型运行配置</span>
        <h2>把故障理解交给 Agnes</h2>
        <p>模型用于后台故障复核和管理台问答。规则模式始终保留，模型失败时业务不会停。</p>
      </div>
      <div class="status-card" :data-ready="config?.llmEnabled" aria-live="polite">
        <span class="status-dot"></span>
        <div><small>当前状态</small><b>{{ loading ? '读取中' : statusLabel }}</b></div>
      </div>
    </div>

    <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    <p v-else-if="notice" class="notice success" role="status">{{ notice }}</p>

    <div class="settings-grid">
      <section class="setting-card">
        <header><div><b>运行模式</b><small>决定请求是否调用外部模型</small></div><span>{{ form.mode === 'llm' ? '模型增强' : '本地规则' }}</span></header>
        <div class="mode-switch" role="radiogroup" aria-label="AI 运行模式">
          <button type="button" :class="{ active: form.mode === 'rules' }" role="radio" :aria-checked="form.mode === 'rules'" @click="form.mode = 'rules'">
            <b>规则模式</b><small>断网可用，结果确定</small>
          </button>
          <button type="button" :class="{ active: form.mode === 'llm' }" role="radio" :aria-checked="form.mode === 'llm'" @click="form.mode = 'llm'">
            <b>模型增强</b><small>Agnes 理解复杂描述</small>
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
            <small class="field-help">密钥只保存在服务端本机忽略文件，页面与查询接口不会返回明文。</small>
          </label>
        </div>
      </section>

      <section class="setting-card advanced-card">
        <header><div><b>降级与缓存</b><small>模型超时后自动回退规则结果</small></div><span>SYS-004</span></header>
        <div class="form-grid three">
          <label>缓存有效期（秒）<input v-model.number="form.cacheTtlSeconds" class="num" type="number" min="60" max="86400" /></label>
          <label>最多重试次数<input v-model.number="form.maxRetries" class="num" type="number" min="0" max="3" /></label>
          <div class="fact"><small>当前模型</small><b>{{ config?.model || form.model }}</b><span>{{ config?.apiKeyConfigured ? '密钥已配置' : '密钥未配置' }}</span></div>
        </div>
      </section>
    </div>

    <footer class="settings-actions">
      <div class="safety-note">
        <span>只读边界</span>
        <p>模型只参与故障建议和管理问答，不执行派工、审批、停用账号或修改工单状态。</p>
      </div>
      <div class="action-buttons">
        <button class="btn ghost" type="button" :disabled="testing || loading || !form.model.trim() || !ready" @click="testConnection">{{ testing ? '测试中…' : '测试连接' }}</button>
        <button class="btn primary" type="button" :disabled="saving || loading || !dirty || (form.mode === 'llm' && !ready) || !form.baseUrl.trim() || !form.model.trim()" @click="save">{{ saving ? '保存中…' : '保存并生效' }}</button>
      </div>
    </footer>
  </section>
</template>

<style scoped>
.settings-page { max-width: 1080px; display: grid; gap: 14px; }
.settings-hero { display: flex; align-items: stretch; justify-content: space-between; gap: 20px; padding: 24px 26px; border-radius: 16px; color: #fff; background: radial-gradient(420px 220px at 90% 0%, rgba(96,165,250,.25), transparent 70%), linear-gradient(145deg,#112e55,#071c38); box-shadow: 0 12px 32px rgba(8,37,76,.14); }
.eyebrow { color: #93c5fd; font-size: 9.5px; font-weight: 800; letter-spacing: .14em; }
.settings-hero h2 { margin: 10px 0 8px; font-size: 25px; letter-spacing: -.03em; }
.settings-hero p { max-width: 620px; margin: 0; color: #b9cee5; font-size: 12px; line-height: 1.75; }
.status-card { min-width: 180px; align-self: center; display: flex; align-items: center; gap: 10px; padding: 14px 16px; border: 1px solid rgba(255,255,255,.12); border-radius: 13px; background: rgba(255,255,255,.07); }
.status-dot { width: 9px; height: 9px; border-radius: 50%; background: #fdb022; box-shadow: 0 0 0 5px rgba(253,176,34,.1); }
.status-card[data-ready="true"] .status-dot { background: #32d583; box-shadow: 0 0 0 5px rgba(50,213,131,.12); }
.status-card small,.status-card b { display: block; }.status-card small { color: #9fb8d2; font-size: 9px; }.status-card b { margin-top: 2px; font-size: 12px; }
.notice { margin: 0; padding: 10px 13px; border-radius: 9px; font-size: 11.5px; line-height: 1.6; }.notice.error { color: #8e1f18; background: #fff4f2; border: 1px solid #ffd8d3; }.notice.success { color: #067647; background: #f2fcf7; border: 1px solid #c7f0db; }
.settings-grid { display: grid; grid-template-columns: minmax(0,1fr) minmax(0,1.55fr); gap: 14px; }
.setting-card { padding: 17px; border: 1px solid #e9eef5; border-radius: 14px; background: #fff; box-shadow: 0 4px 16px rgba(16,24,40,.04); }
.setting-card > header { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; margin-bottom: 14px; }
.setting-card header b,.setting-card header small { display: block; }.setting-card header b { color: #1d2939; font-size: 13px; }.setting-card header small { margin-top: 3px; color: #7b8794; font-size: 9.5px; }.setting-card > header > span { color: #4974a5; font-size: 9px; font-weight: 700; }
.mode-switch { display: grid; gap: 8px; }.mode-switch button { padding: 12px; text-align: left; border: 1px solid #e1e7ef; border-radius: 11px; color: #475467; background: #fbfcfe; cursor: pointer; }.mode-switch button b,.mode-switch button small { display: block; }.mode-switch button b { font-size: 12px; }.mode-switch button small { margin-top: 3px; font-size: 9px; color: #7b8794; }.mode-switch button.active { border-color: #7ca8e8; color: #12437f; background: #f1f7ff; box-shadow: inset 0 0 0 1px rgba(37,99,235,.08); }
.provider-card,.advanced-card { grid-column: 2; }.advanced-card { grid-column: 1 / -1; }
.preset { min-height: 30px; padding: 0 9px; border: 1px solid #c7d8ee; border-radius: 8px; color: #24558d; background: #f5f9ff; font-size: 9.5px; font-weight: 700; cursor: pointer; }
.form-grid { display: grid; grid-template-columns: minmax(0,1fr) minmax(0,1fr); gap: 12px; }.form-grid.three { grid-template-columns: 1fr 1fr 1.2fr; }.form-grid label { color: #475467; font-size: 10px; font-weight: 700; }.form-grid .wide { grid-column: 1 / -1; }
.form-grid input { display: block; width: 100%; height: 38px; margin-top: 6px; padding: 0 10px; border: 1px solid #d8e0e9; border-radius: 9px; outline: 0; color: #182230; background: #fff; font: inherit; font-size: 11px; }.form-grid input:focus { border-color: #1d4ed8; box-shadow: 0 0 0 3px rgba(29,78,216,.1); }.form-grid input::placeholder { color: #98a2b3; }
.secret-input { display: flex; gap: 6px; }.secret-input input { flex: 1; min-width: 0; }.secret-input button { min-width: 48px; margin-top: 6px; border: 1px solid #d8e0e9; border-radius: 9px; color: #475467; background: #f8fafc; font-size: 9px; cursor: pointer; }
.field-help { display: block; margin-top: 5px; color: #8a96a5; font-size: 8.5px; font-weight: 400; line-height: 1.5; }
.fact { padding: 9px 11px; border-radius: 9px; background: #f7f9fc; }.fact small,.fact b,.fact span { display: block; }.fact small { color: #7b8794; font-size: 8.5px; }.fact b { margin-top: 4px; color: #1d4ed8; font-size: 12px; }.fact span { margin-top: 3px; color: #667085; font-size: 8.5px; }
.settings-actions { display: flex; align-items: center; justify-content: space-between; gap: 18px; padding: 15px 17px; border: 1px solid #e9eef5; border-radius: 13px; background: #fff; }.safety-note { display: flex; gap: 10px; align-items: flex-start; min-width: 0; }.safety-note span { flex: 0 0 auto; padding: 3px 6px; border-radius: 5px; color: #b54708; background: #fffaeb; font-size: 8.5px; font-weight: 800; }.safety-note p { margin: 1px 0 0; color: #667085; font-size: 9.5px; line-height: 1.55; }.action-buttons { display: flex; gap: 8px; flex: 0 0 auto; }.btn { min-height: 44px; padding: 0 14px; border-radius: 9px; border: 1px solid #d8e0e9; font-size: 10.5px; font-weight: 700; cursor: pointer; }.btn.ghost { color: #344054; background: #fff; }.btn.primary { color: #fff; background: #1d4ed8; border-color: #1d4ed8; }.btn:disabled { opacity: .5; cursor: not-allowed; }
button:focus-visible,input:focus-visible { outline: 2px solid #60a5fa; outline-offset: 2px; }
@media (max-width: 980px) { .settings-grid { grid-template-columns: 1fr; }.provider-card,.advanced-card { grid-column: 1; }.settings-hero { flex-direction: column; }.status-card { align-self: stretch; }.settings-actions { align-items: flex-start; flex-direction: column; }.action-buttons { width: 100%; justify-content: flex-end; } }
@media (max-width: 600px) { .settings-hero { padding: 20px; }.settings-hero h2 { font-size: 22px; }.form-grid,.form-grid.three { grid-template-columns: 1fr; }.form-grid .wide { grid-column: auto; }.settings-actions { padding: 14px; }.action-buttons { display: grid; grid-template-columns: 1fr 1fr; }.btn { min-height: 44px; } }
</style>
