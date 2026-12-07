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
const filteredUsers = computed(() => filterRole.value === 'ALL' ? users.value : users.value.filter((user) => user.role === filterRole.value))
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
        <div>
          <b>账号目录</b>
          <span>学生、师傅和管理员统一查看，角色与启停状态直接可见。</span>
        </div>
        <div class="role-filters" role="tablist" aria-label="按角色筛选">
          <button v-for="item in [{ key: 'ALL', label: '全部' }, { key: 'STUDENT', label: '学生' }, { key: 'WORKER', label: '师傅' }, { key: 'ADMIN', label: '管理员' }]" :key="item.key"
                  role="tab" :aria-selected="filterRole === item.key" :class="{ on: filterRole === item.key }"
                  @click="filterRole = item.key">
            {{ item.label }} <b>{{ roleCounts[item.key] }}</b>
          </button>
        </div>
      </div>
      <button class="primary-btn" @click="openCreate">＋ 新增账号</button>
    </section>

    <p v-if="err" class="err" role="alert">{{ err }}</p>
    <p v-if="ok" class="ok">{{ ok }}</p>

    <section class="people-card">
      <table>
        <thead><tr><th>账号</th><th>角色</th><th>姓名</th><th>班组/楼栋</th><th>电话</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="u in filteredUsers" :key="u.id">
            <td class="mono">{{ u.id }}</td>
            <td><span class="role" :data-role="u.role">{{ ROLE_LABEL[u.role] || u.role }}</span></td>
            <td>{{ u.name }}</td>
            <td>{{ u.team || u.building || '—' }}<span v-if="u.room"> / {{ u.room }}</span></td>
            <td>{{ u.phone || '—' }}</td>
            <td><span :class="['status', u.active === false ? 'off' : 'on']">{{ u.active === false ? '停用' : '启用' }}</span></td>
            <td class="ops">
              <button class="text-btn" @click="openReset(u)">重置口令</button>
              <button class="text-btn" :class="{ danger: u.active !== false }" :disabled="busy === `active:${u.id}`" @click="toggleActive(u)">
                {{ u.active === false ? '恢复启用' : '停用' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-if="!filteredUsers.length && !loading" class="empty">{{ users.length ? '当前角色没有账号' : '暂无人员账号' }}</p>
    </section>

    <div v-if="showCreate" class="mask" @click.self="showCreate = false">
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
        <label>初始口令<input v-model="form.password" type="password" minlength="8" required autocomplete="new-password" /></label>
        <div class="actions"><button type="button" class="text-btn" @click="showCreate = false">取消</button><button class="primary-btn" :disabled="busy === 'create'">创建</button></div>
      </form>
    </div>

    <div v-if="resetUser" class="mask" @click.self="resetUser = null">
      <form class="sheet" @submit.prevent="submitReset">
        <h2>重置 {{ resetUser.id }} 的口令</h2>
        <label>新口令<input v-model="resetPassword" type="password" minlength="8" required autocomplete="new-password" /></label>
        <div class="actions"><button type="button" class="text-btn" @click="resetUser = null">取消</button><button class="primary-btn" :disabled="busy === 'reset'">确认重置</button></div>
      </form>
    </div>
  </div>
</template>

<style scoped>
.people-page { max-width: 1120px; margin: 0 auto; padding: 34px 28px; color: #0b1524; }
.people-page.embedded { max-width: none; margin: 0; padding: 0; }
.people-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; margin-bottom: 20px; }
.people-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 18px; margin-bottom: 14px; padding: 14px 16px; background: #fff; border-radius: 14px; box-shadow: 0 3px 14px #12294b14; }
.people-summary { display: grid; gap: 10px; min-width: 0; }
.people-summary > div:first-child { display: flex; align-items: baseline; gap: 10px; }
.people-summary b { font-size: 15px; }
.people-summary span { color: #667085; font-size: 12px; }
.role-filters { display: flex; flex-wrap: wrap; gap: 6px; }
.role-filters button { min-height: 34px; padding: 0 11px; border: 1px solid #e3e8ee; border-radius: 8px; background: #f8fafc; color: #475467; font: inherit; font-size: 12px; cursor: pointer; }
.role-filters button b { margin-left: 4px; font-variant-numeric: tabular-nums; }
.role-filters button.on { border-color: #b8c9ee; background: #eff4ff; color: #1b4ed8; }
h1 { margin: 0; font-size: 26px; } .people-head p { margin: 7px 0 0; color: #667085; font-size: 13px; }
.people-card { background: #fff; border-radius: 14px; box-shadow: 0 3px 14px #12294b14; overflow: auto; }
table { width: 100%; border-collapse: collapse; } th,td { text-align: left; padding: 13px 16px; border-bottom: 1px solid #edf0f4; font-size: 13px; }
th { color: #667085; font-weight: 600; background: #f8fafc; } .mono { font-family: ui-monospace, monospace; }
.role { display: inline-block; padding: 3px 8px; border-radius: 999px; background: #eff4ff; color: #1b4ed8; font-size: 11px; font-weight: 650; }
.role[data-role="WORKER"] { background: #fff7ed; color: #c2410c; }
.role[data-role="ADMIN"] { background: #ecfdf3; color: #067647; }
.primary-btn { border: 0; border-radius: 9px; background: #1b4ed8; color: #fff; padding: 10px 16px; cursor: pointer; font-weight: 650; }
.text-btn { border: 0; background: transparent; color: #1b4ed8; cursor: pointer; padding: 5px; }
.text-btn:disabled { color: #98a2b3; cursor: wait; }
.text-btn.danger { color: #b42318; }
.ops { white-space: nowrap; }
.status { display: inline-block; padding: 3px 8px; border-radius: 999px; font-size: 11px; font-weight: 650; }
.status.on { background: #ecfdf3; color: #067647; }
.status.off { background: #fef3f2; color: #b42318; }
.err { color: #b42318; background: #fef3f2; padding: 10px 12px; border-radius: 8px; } .ok { color: #067647; background: #ecfdf3; padding: 10px 12px; border-radius: 8px; }
.empty { padding: 22px; text-align: center; color: #667085; }
.mask { position: fixed; inset: 0; background: #0b152466; display: grid; place-items: center; z-index: 20; }
.sheet { width: min(480px, calc(100vw - 32px)); background: #fff; border-radius: 16px; padding: 22px; display: grid; gap: 12px; box-shadow: 0 20px 50px #0b15244d; }
.sheet h2 { margin: 0 0 5px; font-size: 19px; } .sheet label { display: grid; gap: 6px; font-size: 12px; color: #46536a; }
.sheet input,.sheet select { border: 1px solid #d8dee8; border-radius: 8px; padding: 10px; font: inherit; }
.actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 6px; }
@media (max-width: 760px) {
  .people-page { padding: 20px 14px; }
  .people-page.embedded { padding: 0; }
  .people-head { align-items: flex-start; flex-direction: column; }
  .people-toolbar { align-items: flex-start; flex-direction: column; }
  .people-summary > div:first-child { align-items: flex-start; flex-direction: column; gap: 2px; }
  th,td { padding: 11px 10px; white-space: nowrap; }
}
</style>
