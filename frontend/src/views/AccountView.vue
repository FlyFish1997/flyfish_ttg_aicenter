<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { changePassword, createMyToken, listMyTokens, revokeMyToken } from '../api'
import { ApiError } from '../api/http'
import { authState, signOutLocal } from '../stores/auth'
import type { ApiTokenCreatedView, ApiTokenView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const router = useRouter()
const pwd = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdError = ref('')
const pwdSaving = ref(false)
const tokens = ref<ApiTokenView[]>([])
const tokenError = ref('')
const createOpen = ref(false)
const tokenName = ref('')
const tokenSaving = ref(false)
const tokenDialogError = ref('')
const createdToken = ref<ApiTokenCreatedView | null>(null)

async function loadTokens(): Promise<void> {
  tokenError.value = ''
  try { tokens.value = await listMyTokens() } catch (e) { tokenError.value = e instanceof ApiError ? e.message : '读取令牌失败' }
}
async function submitPassword(): Promise<void> {
  if (pwdSaving.value) return
  pwdError.value = ''
  if (!pwd.oldPassword || !pwd.newPassword) { pwdError.value = '请输入原密码与新密码'; return }
  if (pwd.newPassword.length < 8) { pwdError.value = '新密码长度必须为 8 到 128 位'; return }
  if (pwd.newPassword !== pwd.confirm) { pwdError.value = '两次输入的新密码不一致'; return }
  pwdSaving.value = true
  try {
    await changePassword(pwd.oldPassword, pwd.newPassword)
    ElMessage.success('密码已修改，请使用新密码重新登录')
    signOutLocal()
    await router.replace('/login')
  } catch (e) { pwdError.value = e instanceof ApiError ? e.message : '修改密码失败' } finally { pwdSaving.value = false }
}
function openCreateToken(): void { tokenName.value = ''; tokenDialogError.value = ''; createdToken.value = null; createOpen.value = true }
async function saveToken(): Promise<void> {
  if (tokenSaving.value) return
  tokenDialogError.value = ''
  if (!tokenName.value.trim()) { tokenDialogError.value = '请输入令牌用途名称'; return }
  tokenSaving.value = true
  try { createdToken.value = await createMyToken(tokenName.value.trim()); await loadTokens() } catch (e) { tokenDialogError.value = e instanceof ApiError ? e.message : '生成令牌失败' } finally { tokenSaving.value = false }
}
async function copyToken(): Promise<void> {
  if (!createdToken.value) return
  try { await navigator.clipboard.writeText(createdToken.value.token); ElMessage.success('已复制令牌') } catch { ElMessage.warning('无法访问剪贴板，请手动复制') }
}
async function revoke(row: ApiTokenView): Promise<void> {
  try { await ElMessageBox.confirm(`吊销鉴权令牌「${row.name}」？使用它的外部系统会立即失效。`, '吊销令牌', { type: 'warning', confirmButtonText: '吊销', cancelButtonText: '取消' }) } catch { return }
  try { await revokeMyToken(row.tokenId); ElMessage.success('令牌已吊销'); await loadTokens() } catch (e) { ElMessage.error(e instanceof ApiError ? e.message : '吊销失败') }
}
onMounted(loadTokens)
</script>

<template>
  <section class="page">
    <header class="page-head"><div><h1>账号与令牌</h1><p>维护本人登录密码，并生成供 PRD 等外部系统调用的鉴权令牌。</p></div></header>
    <div class="account-grid">
      <section class="panel">
        <div class="panel-head"><h2>账号信息</h2></div>
        <dl class="account-meta">
          <div><dt>用户ID</dt><dd>{{ authState.userId }}</dd></div>
          <div><dt>登录名</dt><dd>{{ authState.username }}</dd></div>
          <div><dt>显示名称</dt><dd>{{ authState.displayName }}</dd></div>
          <div><dt>角色</dt><dd>{{ authState.role === 'SUPER_ADMIN' ? '超级管理员' : '用户' }}</dd></div>
        </dl>
        <form class="pwd-form" @submit.prevent="submitPassword">
          <h3>修改密码</h3>
          <div class="field"><label for="pwd-old">原密码</label><input id="pwd-old" v-model="pwd.oldPassword" class="field-input" type="password" autocomplete="current-password" maxlength="128" /></div>
          <div class="field"><label for="pwd-new">新密码（8 到 128 位）</label><input id="pwd-new" v-model="pwd.newPassword" class="field-input" type="password" autocomplete="new-password" maxlength="128" /></div>
          <div class="field"><label for="pwd-confirm">确认新密码</label><input id="pwd-confirm" v-model="pwd.confirm" class="field-input" type="password" autocomplete="new-password" maxlength="128" /></div>
          <p v-if="pwdError" class="form-error" role="alert">{{ pwdError }}</p>
          <button type="submit" class="btn-primary" :disabled="pwdSaving">{{ pwdSaving ? '保存中…' : '修改密码' }}</button>
          <p class="field-hint">修改成功后所有登录会话失效，需要用新密码重新登录；已生成的鉴权令牌不受影响。</p>
        </form>
      </section>

      <section class="panel">
        <div class="panel-head"><div><h2>鉴权令牌</h2><span class="panel-hint">允许生成多条；明文只在创建时显示一次，库中只存摘要。</span></div><button type="button" class="btn-primary" @click="openCreateToken"><AppIcon name="plus" :size="16" /><span>生成令牌</span></button></div>
        <p v-if="tokenError" class="form-error" role="alert">{{ tokenError }}</p>
        <ul class="token-list">
          <li v-for="t in tokens" :key="t.tokenId">
            <div class="token-copy"><strong>{{ t.name }}</strong><small>创建于 {{ t.createdAt }} · {{ t.lastUsedAt ? '最近使用 ' + t.lastUsedAt : '尚未使用' }}</small></div>
            <button type="button" class="row-action is-danger" :aria-label="`吊销 ${t.name}`" @click="revoke(t)"><AppIcon name="trash" :size="14" /><span>吊销</span></button>
          </li>
          <li v-if="tokens.length === 0" class="token-empty">还没有鉴权令牌。点击“生成令牌”，把明文令牌配置到 PRD 的 AI 中心配置中。</li>
        </ul>
      </section>
    </div>

    <el-dialog v-model="createOpen" title="生成鉴权令牌" width="600px">
      <template v-if="!createdToken">
        <div class="field"><label for="token-name">用途名称</label><input id="token-name" v-model="tokenName" class="field-input" maxlength="64" placeholder="例如：PRD 世界观同步" /></div>
        <p v-if="tokenDialogError" class="form-error" role="alert">{{ tokenDialogError }}</p>
      </template>
      <template v-else>
        <p class="notice-line">令牌明文只显示这一次，关闭后无法再次查看。请立即复制并妥善保存。</p>
        <label class="field-hint" for="token-plain">鉴权令牌明文</label>
        <textarea id="token-plain" class="token-plain" readonly :value="createdToken.token" rows="3" aria-label="新生成的鉴权令牌明文" />
      </template>
      <template #footer><div class="dialog-foot">
        <template v-if="!createdToken"><button type="button" class="btn-ghost" :disabled="tokenSaving" @click="createOpen = false">取消</button><button type="button" class="btn-primary" :disabled="tokenSaving" @click="saveToken">{{ tokenSaving ? '生成中…' : '生成令牌' }}</button></template>
        <template v-else><button type="button" class="btn-ghost" @click="copyToken">复制令牌</button><button type="button" class="btn-primary" @click="createOpen = false; createdToken = null">我已保存，关闭</button></template>
      </div></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.account-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.1fr); gap: 20px; align-items: start; }
.account-meta { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin: 4px 0 22px; }
.account-meta dt { font-size: 12px; color: var(--muted); } .account-meta dd { margin: 3px 0 0; font-size: 13px; overflow-wrap: anywhere; }
.pwd-form { display: flex; flex-direction: column; gap: 14px; padding-top: 18px; border-top: 1px solid var(--line); }
.pwd-form h3 { margin: 0; font-size: 15px; }
.pwd-form .btn-primary { align-self: flex-start; }
.token-list { list-style: none; margin: 8px 0 0; padding: 0; }
.token-list li { display: flex; align-items: center; gap: 12px; padding: 12px 0; border-bottom: 1px solid var(--line); }
.token-copy { display: flex; flex-direction: column; gap: 3px; flex: 1; min-width: 0; } .token-copy strong { font-size: 14px; } .token-copy small { font-size: 12px; color: var(--muted); }
.token-empty { color: var(--muted); font-size: 13px; line-height: 1.8; border-bottom: none !important; }
.token-plain { width: 100%; margin-top: 6px; padding: 10px 12px; border: 1px solid var(--line-strong); border-radius: 8px; font-family: ui-monospace, monospace; font-size: 12.5px; resize: none; word-break: break-all; }
@media (max-width: 1000px) { .account-grid { grid-template-columns: 1fr; } }
</style>
