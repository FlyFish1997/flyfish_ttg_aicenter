<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { createUser, listUsers, updateUserQuota } from '../api'
import { ApiError } from '../api/http'
import type { UserView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const users = ref<UserView[]>([])
const router = useRouter()
const loading = ref(false)
const error = ref('')
const dialogOpen = ref(false)
const saving = ref(false)
const dialogError = ref('')
const form = reactive({ userId: '', displayName: '' })
const quotaOpen = ref(false)
const quotaSaving = ref(false)
const quotaError = ref('')
const quotaTarget = ref<UserView | null>(null)
const quotaForm = reactive({ callLimit: '', tokenLimit: '' })

async function load(): Promise<void> {
  loading.value = true; error.value = ''
  try { users.value = await listUsers() } catch (e) { error.value = e instanceof ApiError ? e.message : '读取用户失败' } finally { loading.value = false }
}
function openCreate(): void { form.userId = ''; form.displayName = ''; dialogError.value = ''; dialogOpen.value = true }
async function save(): Promise<void> {
  if (saving.value) return
  dialogError.value = ''
  if (!/^[A-Za-z0-9_-]{4,32}$/.test(form.userId.trim())) { dialogError.value = '用户ID必须为 4 到 32 位字母、数字、下划线或连字符'; return }
  saving.value = true
  try {
    await createUser(form.userId.trim(), form.displayName.trim())
    ElMessage.success(`用户已创建，初始密码为用户ID`)
    dialogOpen.value = false
    await load()
  } catch (e) { dialogError.value = e instanceof ApiError ? e.message : '创建失败' } finally { saving.value = false }
}

function openQuota(row: UserView): void {
  quotaTarget.value = row
  quotaForm.callLimit = row.callLimit === null || row.callLimit === undefined ? '' : String(row.callLimit)
  quotaForm.tokenLimit = row.tokenLimit === null || row.tokenLimit === undefined ? '' : String(row.tokenLimit)
  quotaError.value = ''
  quotaOpen.value = true
}

function openUserLogs(row: UserView): void {
  void router.push({ path: '/call-logs', query: { userId: row.userId } })
}

function parseLimit(raw: string, label: string): number | null {
  const text = raw.trim()
  if (text === '') return null
  if (!/^\d+$/.test(text)) throw new Error(`${label}必须为非负整数，或留空表示不限`)
  const value = Number(text)
  if (!Number.isSafeInteger(value) || value > 2_000_000_000) throw new Error(`${label}不得超过 2000000000`)
  return value
}

async function saveQuota(): Promise<void> {
  if (quotaSaving.value || !quotaTarget.value) return
  quotaError.value = ''
  let callLimit: number | null
  let tokenLimit: number | null
  try {
    callLimit = parseLimit(quotaForm.callLimit, '调用次数上限')
    tokenLimit = parseLimit(quotaForm.tokenLimit, 'Token 用量上限')
  } catch (e) {
    quotaError.value = e instanceof Error ? e.message : '额度格式不正确'
    return
  }
  quotaSaving.value = true
  try {
    await updateUserQuota(quotaTarget.value.userId, callLimit, tokenLimit)
    ElMessage.success(`已保存「${quotaTarget.value.displayName || quotaTarget.value.userId}」的调用额度`)
    quotaOpen.value = false
    await load()
  } catch (e) {
    quotaError.value = e instanceof ApiError ? e.message : '保存额度失败'
  } finally {
    quotaSaving.value = false
  }
}
onMounted(load)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div><h1>用户管理</h1><p>新增 aicenter 用户，对应 PRD 项目的管理员。初始密码默认为用户ID。调用次数与 Token 用量按调用归属用户累计，管理员可以设置上限。</p></div>
      <button type="button" class="btn-primary" @click="openCreate"><AppIcon name="plus" :size="17" /><span>新增用户</span></button>
    </header>
    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>
    <div class="panel table-panel">
      <el-table v-loading="loading" :data="users" style="width: 100%" row-key="userId">
        <el-table-column label="用户ID" min-width="230"><template #default="{ row }"><span class="url-text">{{ row.userId }}</span></template></el-table-column>
        <el-table-column prop="displayName" label="显示名称" min-width="140" />
        <el-table-column prop="username" label="登录名" min-width="140" />
        <el-table-column label="角色" width="130"><template #default="{ row }"><span class="tag-chip">{{ row.role === 'SUPER_ADMIN' ? '超级管理员' : '用户' }}</span></template></el-table-column>
        <el-table-column label="累计调用次数" min-width="170">
          <template #default="{ row }">
            <span data-testid="user-call-usage">{{ row.callCount }} 次</span>
            <span class="quota-muted"> / 上限 {{ row.callLimit === null || row.callLimit === undefined ? '不限' : row.callLimit + ' 次' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="累计 Token 用量" min-width="290">
          <template #default="{ row }">
            <span data-testid="user-token-usage">{{ row.totalTokens }} Token</span>
            <span class="quota-muted">（输入 {{ row.promptTokens }} / 输出 {{ row.completionTokens }}） / 上限 {{ row.tokenLimit === null || row.tokenLimit === undefined ? '不限' : row.tokenLimit + ' Token' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" />
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <button type="button" class="btn-ghost quota-button" data-testid="user-logs-open" @click="openUserLogs(row)">查看调用</button>
            <button type="button" class="btn-ghost quota-button" data-testid="user-quota-open" @click="openQuota(row)">设置额度</button>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <el-dialog v-model="dialogOpen" title="新增用户" width="520px">
      <form @submit.prevent="save">
        <div class="field"><label for="new-user-id">用户ID（同时是登录名与初始密码）</label><input id="new-user-id" v-model="form.userId" class="field-input" maxlength="32" autocomplete="off" spellcheck="false" placeholder="与 PRD 管理员对应，例如 prd_admin_01" /></div>
        <div class="field" style="margin-top:16px"><label for="new-user-name">显示名称（可选）</label><input id="new-user-name" v-model="form.displayName" class="field-input" maxlength="64" placeholder="默认与用户ID相同" /></div>
        <p class="field-hint">新用户角色为“用户”。首次登录后可自行修改密码，并生成属于自己的鉴权令牌（可多条）。</p>
        <p v-if="dialogError" class="form-error" role="alert">{{ dialogError }}</p>
      </form>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" :disabled="saving" @click="dialogOpen = false">取消</button><button type="button" class="btn-primary" :disabled="saving" @click="save">{{ saving ? '创建中…' : '创建用户' }}</button></div></template>
    </el-dialog>

    <el-dialog v-model="quotaOpen" title="设置用户调用额度" width="560px">
      <template v-if="quotaTarget">
        <div class="quota-summary">
          <strong>{{ quotaTarget.displayName || quotaTarget.username }}</strong>
          <span class="quota-muted">（{{ quotaTarget.userId }}）</span>
        </div>
        <p class="quota-summary">当前累计：调用 <strong>{{ quotaTarget.callCount }}</strong> 次；Token 用量 <strong>{{ quotaTarget.totalTokens }}</strong>（输入 {{ quotaTarget.promptTokens }} / 输出 {{ quotaTarget.completionTokens }}）。</p>
        <div class="field">
          <label for="quota-call-limit">累计调用次数上限</label>
          <input id="quota-call-limit" v-model="quotaForm.callLimit" class="field-input" inputmode="numeric" maxlength="10" autocomplete="off" placeholder="留空 = 不限；0 = 不允许继续调用" />
        </div>
        <div class="field" style="margin-top:16px">
          <label for="quota-token-limit">累计 Token 用量上限</label>
          <input id="quota-token-limit" v-model="quotaForm.tokenLimit" class="field-input" inputmode="numeric" maxlength="10" autocomplete="off" placeholder="留空 = 不限；0 = 不允许继续调用" />
        </div>
        <p class="field-hint">调用次数按归属该用户的模型调用日志条数计，包含失败记录与连通性测试。Token 用量只累计上游响应 usage 上报的 total_tokens；上游未上报时不计数，也不估算。额度在每次模型调用前检查，当前调用可能使用量超过上限，下一次调用即被拒绝（42900）。</p>
        <p v-if="quotaError" class="form-error" role="alert" data-testid="user-quota-error">{{ quotaError }}</p>
      </template>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" :disabled="quotaSaving" @click="quotaOpen = false">取消</button><button type="button" class="btn-primary" :disabled="quotaSaving" data-testid="user-quota-save" @click="saveQuota">{{ quotaSaving ? '保存中…' : '保存额度' }}</button></div></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.quota-muted { color: var(--muted); font-size: 12px; }
.quota-button { padding: 4px 10px; font-size: 12px; }
.quota-summary { margin-bottom: 14px; font-size: 13px; line-height: 1.7; }
</style>
