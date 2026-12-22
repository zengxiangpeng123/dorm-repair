import { createRouter, createWebHistory } from 'vue-router'
import { saveSession, tokenOf, userOf } from './api/session'
import { authApi } from './api/auth'
import Login from './views/Login.vue'

const routes = [
  { path: '/', redirect: '/student' },
  { path: '/student/welcome', component: () => import('./views/Welcome.vue'), meta: { public: true } },
  { path: '/login', alias: '/student/login', component: Login, meta: { public: true } },
  { path: '/student', component: () => import('./views/student/Home.vue') },
  { path: '/student/new', component: () => import('./views/student/New.vue') },
  { path: '/student/list', component: () => import('./views/student/List.vue') },
  { path: '/student/detail/:no?', component: () => import('./views/student/Detail.vue') },
  { path: '/:pathMatch(.*)*', redirect: '/student' }
]
const router = createRouter({
  history: createWebHistory(import.meta.env.VITE_APP_PREFIX || undefined),
  routes,
  scrollBehavior (to, from, saved) {
    if (saved) return saved
    if (to.path !== from.path || to.query.page !== from.query.page || to.query.tab !== from.query.tab) return { top: 0 }
  }
})
router.beforeEach(async (to) => {
  if (to.meta.public) return true
  const user = userOf()
  if (!user || !tokenOf()) return { path: '/student/login', query: { redirect: to.fullPath } }
  if (user.role !== 'STUDENT') return '/student/login'
  try {
    // 每次进入受保护路由都以服务端身份为准，清掉过期或被改写的本地会话。
    const me = await authApi.me()
    saveSession({ token: tokenOf(), user: me.user, expiresAt: me.expiresAt })
    return true
  } catch {
    return { path: '/student/login', query: { redirect: to.fullPath } }
  }
})
export default router
