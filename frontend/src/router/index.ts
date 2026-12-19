import { createRouter, createWebHistory } from 'vue-router'
import { getStoredRole, getToken } from '../api/http'
import AdminLayout from '../components/AdminLayout.vue'
import DashboardView from '../views/DashboardView.vue'
import LoginView from '../views/LoginView.vue'
import ProvidersView from '../views/ProvidersView.vue'
import PersonasView from '../views/PersonasView.vue'
import CallLogsView from '../views/CallLogsView.vue'
import WorldviewsView from '../views/WorldviewsView.vue'
import UsersView from '../views/UsersView.vue'
import AccountView from '../views/AccountView.vue'
import NotFoundView from '../views/NotFoundView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginView, meta: { title: '登录', public: true } },
    {
      path: '/',
      component: AdminLayout,
      children: [
        { path: '', name: 'dashboard', component: DashboardView, meta: { title: '仪表盘', adminOnly: true } },
        { path: 'providers', name: 'providers', component: ProvidersView, meta: { title: '模型服务', adminOnly: true } },
        { path: 'worldviews', name: 'worldviews', component: WorldviewsView, meta: { title: '世界观库' } },
        { path: 'personas', name: 'personas', component: PersonasView, meta: { title: '人格库', adminOnly: true } },
        { path: 'call-logs', name: 'call-logs', component: CallLogsView, meta: { title: '调用日志', adminOnly: true } },
        { path: 'users', name: 'users', component: UsersView, meta: { title: '用户管理', adminOnly: true } },
        { path: 'account', name: 'account', component: AccountView, meta: { title: '账号与令牌' } },
        { path: ':pathMatch(.*)*', name: 'not-found', component: NotFoundView, meta: { title: '页面不存在' } },
      ],
    },
  ],
})

router.beforeEach((to) => {
  const loggedIn = getToken() !== ''
  const role = getStoredRole()
  if (!to.meta.public && !loggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && loggedIn) {
    return { path: role === 'SUPER_ADMIN' ? '/' : '/worldviews' }
  }
  if (!to.meta.public && to.meta.adminOnly && role !== 'SUPER_ADMIN') {
    return { path: '/worldviews' }
  }
  return true
})

router.afterEach((to) => {
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : '管理台'
  document.title = `${pageTitle} · AI 中心`
})

export default router
