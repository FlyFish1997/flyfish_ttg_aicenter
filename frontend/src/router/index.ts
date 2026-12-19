import { createRouter, createWebHistory } from 'vue-router'
import { getToken } from '../api/http'
import AdminLayout from '../components/AdminLayout.vue'
import DashboardView from '../views/DashboardView.vue'
import LoginView from '../views/LoginView.vue'
import ProvidersView from '../views/ProvidersView.vue'
import PersonasView from '../views/PersonasView.vue'
import CallLogsView from '../views/CallLogsView.vue'
import NotFoundView from '../views/NotFoundView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginView, meta: { title: '登录', public: true } },
    {
      path: '/',
      component: AdminLayout,
      children: [
        { path: '', name: 'dashboard', component: DashboardView, meta: { title: '仪表盘' } },
        { path: 'providers', name: 'providers', component: ProvidersView, meta: { title: '模型服务' } },
        { path: 'personas', name: 'personas', component: PersonasView, meta: { title: '人格库' } },
        { path: 'call-logs', name: 'call-logs', component: CallLogsView, meta: { title: '调用日志' } },
        { path: ':pathMatch(.*)*', name: 'not-found', component: NotFoundView, meta: { title: '页面不存在' } },
      ],
    },
  ],
})

router.beforeEach((to) => {
  const loggedIn = getToken() !== ''
  if (!to.meta.public && !loggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && loggedIn) {
    return { path: '/' }
  }
  return true
})

router.afterEach((to) => {
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : '管理台'
  document.title = `${pageTitle} · AI 中心`
})

export default router
