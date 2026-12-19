<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { logout } from '../api'
import { authState, isSuperAdmin, signOutLocal } from '../stores/auth'
import AppIcon from './AppIcon.vue'

const emit = defineEmits<{ navigate: [] }>()
const route = useRoute()
const router = useRouter()
const loggingOut = ref(false)

const items = computed(() => {
  const admin = isSuperAdmin()
  return [
    ...(admin ? [{ to: '/', label: '仪表盘', icon: 'dashboard', admin: true }] : []),
    ...(admin ? [{ to: '/providers', label: '模型服务', icon: 'provider', admin: true }] : []),
    { to: '/worldviews', label: '世界观库', icon: 'world', admin: false },
    ...(admin ? [{ to: '/personas', label: '人格库', icon: 'persona', admin: true }] : []),
    ...(admin ? [{ to: '/call-logs', label: '调用日志', icon: 'logs', admin: true }] : []),
    ...(admin ? [{ to: '/users', label: '用户管理', icon: 'users', admin: true }] : []),
    { to: '/account', label: '账号与令牌', icon: 'key', admin: false },
  ]
})

function isActive(to: string): boolean {
  return to === '/' ? route.path === '/' : route.path.startsWith(to)
}

async function handleLogout(): Promise<void> {
  if (loggingOut.value) return
  loggingOut.value = true
  try {
    await logout()
  } catch {
    // 令牌可能已失效；本地会话照常清理
  } finally {
    loggingOut.value = false
    signOutLocal()
    emit('navigate')
    await router.replace('/login')
  }
}
</script>

<template>
  <div class="side-inner">
    <RouterLink to="/" class="brand" aria-label="AI 中心首页" @click="emit('navigate')">
      <span class="brand-mark" aria-hidden="true">
        <svg viewBox="0 0 44 44" width="40" height="40" fill="none">
          <rect x="1" y="1" width="42" height="42" rx="13" fill="#1D332B" stroke="#33594A" />
          <circle cx="22" cy="22" r="3.2" fill="#E49A45" />
          <path d="M22 11.5a10.5 10.5 0 0 1 10.5 10.5" stroke="#E49A45" stroke-width="2" stroke-linecap="round" />
          <path d="M22 6.5a15.5 15.5 0 0 1 15.5 15.5" stroke="#8FC7B1" stroke-width="2" stroke-linecap="round" opacity=".8" />
          <path d="M22 32.5A10.5 10.5 0 0 1 11.5 22" stroke="#E49A45" stroke-width="2" stroke-linecap="round" />
          <path d="M22 37.5A15.5 15.5 0 0 1 6.5 22" stroke="#8FC7B1" stroke-width="2" stroke-linecap="round" opacity=".8" />
        </svg>
      </span>
      <span class="brand-copy">
        <strong>AI 中心</strong>
        <small>管理模型与人格资产</small>
      </span>
    </RouterLink>

    <nav class="side-nav" aria-label="主导航">
      <ul>
        <li v-for="item in items" :key="item.to">
          <RouterLink :to="item.to" class="nav-item" :class="{ 'is-active': isActive(item.to) }" :aria-current="isActive(item.to) ? 'page' : undefined" @click="emit('navigate')">
            <AppIcon :name="item.icon" :size="19" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </li>
      </ul>
    </nav>

    <div class="side-foot">
      <div class="side-account">
        <span class="avatar" aria-hidden="true">{{ (authState.displayName || authState.username || 'A').slice(0, 1).toUpperCase() }}</span>
        <span class="account-copy">
          <strong>{{ authState.displayName || authState.username || '管理员' }}</strong>
          <small>{{ isSuperAdmin() ? '超级管理员' : '用户' }}</small>
        </span>
        <button type="button" class="icon-button" aria-label="退出登录" title="退出登录" :disabled="loggingOut" @click="handleLogout">
          <AppIcon name="logout" :size="18" />
        </button>
      </div>
    </div>
  </div>
</template>
