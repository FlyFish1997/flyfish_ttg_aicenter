<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { login } from '../api'
import { ApiError } from '../api/http'
import { signIn } from '../stores/auth'
import AppIcon from '../components/AppIcon.vue'

const route = useRoute()
const router = useRouter()
const form = reactive({ username: '', password: '' })
const submitting = ref(false)
const error = ref('')
const expired = computed(() => route.query.expired === '1')

function safeRedirect(): string {
  const target = route.query.redirect
  if (typeof target === 'string' && target.startsWith('/') && !target.startsWith('//')) {
    return target
  }
  return '/'
}

async function submit(): Promise<void> {
  if (submitting.value) {
    return
  }
  error.value = ''
  if (!form.username.trim() || !form.password) {
    error.value = '请输入用户名和密码。'
    return
  }
  submitting.value = true
  try {
    const result = await login(form.username.trim(), form.password)
    signIn(result.token, result.username)
    await router.replace(safeRedirect())
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '登录失败，请稍后重试。'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-shell">
    <section class="login-art" aria-label="AI 中心简介">
      <div class="art-brand">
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
        <span class="art-brand-copy">
          <strong>AI 中心</strong>
          <small>flyfish 管理台</small>
        </span>
      </div>

      <div class="art-copy">
        <p class="art-kicker"><AppIcon name="spark" :size="16" /> 模型与人格的工作间</p>
        <h1>让每一次调用，<br />都有迹可循。</h1>
        <p class="art-lead">在这里接入模型服务、整理人格资产，并查看每一次调用留下的记录。</p>
      </div>

      <div class="signal-art" aria-hidden="true">
        <svg viewBox="0 0 520 520" fill="none">
          <circle cx="360" cy="300" r="46" fill="#1D332B" stroke="#33594A" />
          <circle cx="360" cy="300" r="12" fill="#E49A45" />
          <circle cx="360" cy="300" r="104" stroke="#8FC7B1" stroke-opacity=".35" />
          <circle cx="360" cy="300" r="170" stroke="#8FC7B1" stroke-opacity=".24" />
          <circle cx="360" cy="300" r="242" stroke="#8FC7B1" stroke-opacity=".15" />
          <path d="M360 196A104 104 0 0 1 464 300" stroke="#E49A45" stroke-width="3" stroke-linecap="round" />
          <path d="M360 130A170 170 0 0 1 530 300" stroke="#8FC7B1" stroke-width="3" stroke-linecap="round" stroke-opacity=".75" />
          <circle cx="464" cy="300" r="5" fill="#E49A45" />
          <circle cx="446" cy="190" r="4" fill="#8FC7B1" />
        </svg>
      </div>

      <p class="art-foot">模型接入 · 人格资产 · 调用审计</p>
    </section>

    <section class="login-panel">
      <div class="login-box">
        <p class="login-mark">管理台</p>
        <h2>登录你的工作台</h2>
        <p class="login-sub">使用管理员账号进入 AI 中心。</p>

        <p v-if="expired && !error" class="notice-line" role="status">登录已过期，请重新登录。</p>

        <form class="login-form" novalidate @submit.prevent="submit">
          <div class="field">
            <label for="login-username">用户名</label>
            <input
              id="login-username"
              v-model.trim="form.username"
              name="username"
              type="text"
              class="field-input"
              autocomplete="username"
              autocapitalize="none"
              spellcheck="false"
              required
              maxlength="64"
              placeholder="输入管理员用户名"
              :aria-invalid="error ? 'true' : undefined"
              :disabled="submitting"
            />
          </div>
          <div class="field">
            <label for="login-password">密码</label>
            <input
              id="login-password"
              v-model="form.password"
              name="password"
              type="password"
              class="field-input"
              autocomplete="current-password"
              required
              maxlength="128"
              placeholder="输入登录密码"
              :aria-invalid="error ? 'true' : undefined"
              :disabled="submitting"
            />
          </div>

          <p v-if="error" class="form-error" role="alert">{{ error }}</p>

          <button type="submit" class="btn-primary login-submit" :disabled="submitting">
            <span>{{ submitting ? '正在登录…' : '进入管理台' }}</span>
            <AppIcon v-if="!submitting" name="arrow" :size="18" />
          </button>
        </form>

        <p class="login-tip"><AppIcon name="shield" :size="15" /> 仅限管理员访问。令牌保存在本机浏览器中。</p>
      </div>
    </section>
  </div>
</template>
