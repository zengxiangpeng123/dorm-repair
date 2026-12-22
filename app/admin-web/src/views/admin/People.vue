<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { userApi } from '../../api/users'
import { adminApi } from '../../api/orders'
import { describeError } from '../../api/request'

const props = defineProps({ embedded: { type: Boolean, default: false } })
const users = ref([])
const filterRole = ref('ALL')
const ROLE_LABEL = { STUDENT: '学生', WORKER: '维修师傅', ADMIN: '管理员' }
const meta = ref({ buildings: [] })
const loading = ref(false)
const busy = ref('')
const err = ref('')
const ok = ref('')
const showCreate = ref(false)
const resetUser = ref(null)
const resetPassword = ref('')
const form = reactive({ id: '', role: 'STUDENT', name: '', team: '', building: 'B7', room: '', phone: '', buildingsText: 'B7', password: '' })
const keyword = ref('')
const vModal = {
  mounted: el => { el.__opener = document.activeElement; el.showModal() },
  unmounted: el => { if (el.__opener?.isConnected) el.__opener.focus() }
}
const filteredUsers = computed(() => users.value.filter(user => {
  if (filterRole.value !== 'ALL' && user.role !== filterRole.value) return false
  return [user.id, user.name, user.building, user.team, user.room].join(' ').toLowerCase().includes(keyword.value.trim().toLowerCase())
}))

function closeDialog () {
  if (busy.value) return
  showCreate.value = false
  resetUser.value = null
  resetPassword.value = form.password = err.value = ''
}

const roleCounts = computed(() => ({
  ALL: users.value.length,
  STUDENT: users.value.filter((user) => user.role === 'STUDENT').length,
  WORKER: users.value.filter((user) => user.role === 'WORKER').length,
  ADMIN: users.value.filter((user) => user.role === 'ADMIN').length
}))

async function load () {
  loading.value = true
  try {
    const [u, m] = await Promise.all([userApi.list(), adminApi.meta()])
    users.value = u.items || []
    meta.value = m || { buildings: [] }
    err.value = ''
  } catch (e) { err.value = describeError(e) } finally { loading.value = false }
}

function openCreate () {
  Object.assign(form, { id: '', role: 'STUDENT', name: '', team: '', building: 'B7', room: '', phone: '', buildingsText: 'B7', password: '' })
  showCreate.value = true
  err.value = ''
}

async function createUser () {
  busy.value = 'create'
  err.value = ''
  try {
    const body = {
      id: form.id.trim(), role: form.role, name: form.name.trim(), team: form.team || null,
      building: form.role === 'STUDENT' || form.role === 'WORKER' ? form.building : null,
      room: form.role === 'STUDENT' ? form.room.trim() : null,
      phone: form.phone || null,
      buildings: form.role === 'WORKER' ? form.buildingsText.split(',').map((x) => x.trim()).filter(Boolean) : null,
      password: form.password
    }
    await userApi.create(body)
    showCreate.value = false
    form.password = keyword.value = ''
    filterRole.value = 'ALL'
    ok.value = `账号 ${body.id} 已创建`
    await load()
  } catch (e) { err.value = describeError(e) } finally { busy.value = '' }
}

function openReset (u) {
  resetUser.value = u
  resetPassword.value = ''
  err.value = ''
}

async function submitReset () {
  busy.value = 'reset'
  try {
    await userApi.resetPassword(resetUser.value.id, resetPassword.value)
    ok.value = `${resetUser.value.id} 的口令已重置`
    resetUser.value = null
    resetPassword.value = ''
  } catch (e) { err.value = describeError(e) } finally { busy.value = '' }
}

async function toggleActive (u) {
  const next = u.active === false
  if (!next && !window.confirm(`确定停用 ${u.id}（${u.name}）吗？该账号现有登录会话会立即失效。`)) return
  busy.value = `active:${u.id}`
  err.value = ''
  try {
    const result = await userApi.setActive(u.id, next)
    ok.value = next
      ? `${u.id} 已恢复启用`
      : `${u.id} 已停用，撤销 ${result.revokedSessions || 0} 个会话`
    await load()
  } catch (e) { err.value = describeError(e) } finally { busy.value = '' }
}

onMounted(load)
defineExpose({ load })
</script>

<template>
  <div :class="['people-page', { embedded: props.embedded }]">
    <header v-if="!props.embedded" class="people-head">
      <div>
        <h1>人员管理</h1>
        <p>账号按学生、师傅、管理员分表保存；口令只保存哈希，创建后不会回显。</p>
      </div>
      <button class="primary-btn" @click="openCreate">新增账号</button>
    </header>

    <section v-else class="people-toolbar" aria-label="人员管理工具栏">
      <div class="people-summary">
        <div class="role-filters" role="group" aria-label="按角色筛选">
          <button v-for="item in [{ key: 'ALL', label: '全部' }, { key: 'STUDENT', label: '学生' }, { key: 'WORKER', label: '师傅' }, { key: 'ADMIN', label: '管理员' }]" :key="item.key"
                  :aria-pressed="filterRole === item.key" :class="{ on: filterRole === item.key }"
                  @click="filterRole = item.key">
            {{ item.label }} <b>{{ roleCounts[item.key] }}</b>
          </button>
        </div>
      </div>
      <input v-model="keyword" type="search" placeholder="搜索姓名、账号、班组或楼栋" aria-label="搜索人员" />
      <button class="primary-btn" :disabled="!!busy" @click="openCreate">＋ 新增账号</button>
    </section>

    <p v-if="err && !showCreate && !resetUser" class="err" role="alert">{{ err }}</p>
    <p v-if="ok && !err" class="ok" role="status">{{ ok }}</p>

    <section class="people-card">
      <div class="directory"><h2>账号目录</h2><small>{{ loading ? '正在读取…' : '显示 ' + filteredUsers.length + ' 人' }}</small></div>
      <table>
        <thead><tr><th>姓名与账号</th><th>角色</th><th>班组/楼栋</th><th>电话</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="u in filteredUsers" :key="u.id">
            <td><div class="identity"><span aria-hidden="true">{{ u.name?.slice(0,1) }}</span><div><strong>{{ u.name }}</strong><small>{{ u.id }}</small></div></div></td>
            <td><span class="role" :data-role="u.role">{{ ROLE_LABEL[u.role] || u.role }}</span></td>
            <td data-label="班组/楼栋">{{ u.team || u.building || '—' }}<span v-if="u.room"> / {{ u.room }}</span></td>
            <td data-label="电话">{{ u.phone || '—' }}</td>
            <td><span :class="['status', u.active === false ? 'off' : 'on']">{{ u.active === false ? '停用' : '启用' }}</span></td>
            <td class="ops">
              <button class="text-btn" :disabled="!!busy" @click="openReset(u)">重置口令</button>
              <button class="text-btn" :class="{ danger: u.active !== false }" :disabled="!!busy" @click="toggleActive(u)">
                {{ u.active === false ? '恢复启用' : '停用' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-if="!filteredUsers.length && !loading" class="empty">{{ users.length ? '没有符合条件的账号' : '暂无人员账号' }}</p>
    </section>

    <dialog v-if="showCreate" v-modal aria-label="新增账号" @click.self="closeDialog" @cancel.prevent="closeDialog">
      <form class="sheet" @submit.prevent="createUser">
        <h2>新增账号</h2>
        <label>账号<input v-model="form.id" required placeholder="学号 / 工号" /></label>
        <label>角色<select v-model="form.role"><option value="STUDENT">学生</option><option value="WORKER">维修师傅</option><option value="ADMIN">管理员</option></select></label>
        <label>姓名<input v-model="form.name" required /></label>
        <template v-if="form.role === 'STUDENT'">
          <label>楼栋<select v-model="form.building"><option v-for="b in meta.buildings" :key="b.id" :value="b.id">{{ b.name }}</option></select></label>
          <label>房间<input v-model="form.room" required placeholder="402" /></label>
        </template>
        <template v-if="form.role === 'WORKER'">
          <label>班组<input v-model="form.team" placeholder="水电班 / 综合班" /></label>
          <label>服务楼栋<input v-model="form.buildingsText" placeholder="B7,B8" /></label>
        </template>
        <label>电话<input v-model="form.phone" /></label>
        <label>初始口令<input v-model="form.password" type="password" placeholder="至少 8 个字符" minlength="8" required autocomplete="new-password" /></label>
        <p v-if="err" role="alert" class="err">{{ err }}</p>
        <div class="actions"><button type="button" class="text-btn" :disabled="!!busy" @click="closeDialog">取消</button><button class="primary-btn" :disabled="busy === 'create'">创建</button></div>
      </form>
    </dialog>

    <dialog v-if="resetUser" v-modal aria-label="重置口令" @click.self="closeDialog" @cancel.prevent="closeDialog">
      <form class="sheet" @submit.prevent="submitReset">
        <h2>重置 {{ resetUser.id }} 的口令</h2>
        <label>新口令<input v-model="resetPassword" type="password" placeholder="至少 8 个字符" minlength="8" required autocomplete="new-password" /></label>
        <p v-if="err" role="alert" class="err">{{ err }}</p>
        <div class="actions"><button type="button" class="text-btn" :disabled="!!busy" @click="closeDialog">取消</button><button class="primary-btn" :disabled="busy === 'reset'">确认重置</button></div>
      </form>
    </dialog>
  </div>
</template>

<style scoped>
.people-page { font-size: 14px; overflow-wrap: anywhere; }
.people-toolbar, .role-filters, .directory, .actions, .identity { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.people-toolbar { margin-bottom: 16px; }
.people-summary { margin-right: auto; }
button, input, select { min-height: 44px; padding: 9px 14px; border: 1px solid var(--control-line); border-radius: 10px; font: inherit; color: var(--ink); background: white; max-width: 100%; }
button { font-weight: 600; cursor: pointer; }
button[disabled] { opacity: .55; }
.role-filters b { margin-left: 6px; }
.role-filters button.on, .role-filters button:hover { color: #143e83; background: #edf4ff; border-color: var(--accent); }
.primary-btn { background: var(--accent); color: white; border-color: transparent; }
.people-card { border-radius: 16px; overflow: hidden; background: white; border: 1px solid var(--line); box-shadow: var(--sh-sm); }
.directory { justify-content: space-between; padding: 20px; }
h2 { margin: 0; font-size: 18px; }
table { width: 100%; border-collapse: collapse; }
td, th { padding: 14px 16px; text-align: left; border-top: 1px solid var(--line); }
th { background: #f4f7fa; color: var(--ink-2); font-size: 13px; }
tr:hover { background: #fcfcf9; }
.identity { flex-wrap: nowrap; }
.identity > span { display: grid; place-items: center; flex: none; border-radius: 50%; width: 40px; height: 40px; color: var(--navy); background: #eef2f8; font-size: 17px; font-weight: 650; }
small { display: block; color: var(--ink-2); font-size: 13px; }
.role { background: #edf3ff; color: #144282; padding: 5px 9px; border-radius: 7px; white-space: nowrap; font-size: 13px; }
.role[data-role="WORKER"] { background: #fff2e5; color: #923c0e; }
.role[data-role="ADMIN"] { background: #f1ecff; color: #503796; }
.status, .ok { color: #16654a; }
.status::before { content: ''; display: inline-block; width: 7px; height: 7px; border-radius: 50%; margin-right: 6px; background: currentColor; }
.off { color: var(--ink-2); }
.text-btn { color: var(--accent); border: 0; padding-inline: 8px; background: transparent; }
.text-btn:hover { background: #f1f5fa; }
.err, .danger { color: var(--danger); }
.err, .ok { padding: 12px 16px; background: white; border-radius: 10px; }
dialog { width: min(500px,94vw); border-radius: 18px; padding: 0; border: 0; max-height: 92dvh; overscroll-behavior: contain; color: var(--ink); }
dialog::backdrop { background: #0b203984; }
.sheet { display: grid; gap: 15px; padding: 24px; }
.sheet label { font-weight: 600; }
.sheet input, .sheet select { display: block; width: 100%; margin-top: 6px; font-weight: normal; }
.actions { justify-content: end; padding-top: 14px; border-top: 1px solid var(--line); }
@media(max-width:1160px) {
  td, th { padding: 10px 8px; }
}
@media(max-width:900px) {
  table, tbody { display: block; }
  thead { display: none; }
  tr { display: grid; grid-template-columns: minmax(0,1fr) auto; gap: 10px; padding: 16px; border-top: 1px solid var(--line); align-items: center; }
  td { padding: 0; border: none; }
  td[data-label] { grid-column: 1 / -1; }
  td[data-label]::before { content: attr(data-label); display: inline-block; width: 90px; color: var(--ink-2); }
  .ops { text-align: right; }
  .people-toolbar input { flex: 1 1 215px; }
  input, select { font-size: 16px; }
}
</style>
