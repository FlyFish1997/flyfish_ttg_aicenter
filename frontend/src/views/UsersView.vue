<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createUser, listUsers } from '../api'
import { ApiError } from '../api/http'
import type { UserView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const users = ref<UserView[]>([])
const loading = ref(false)
const error = ref('')
const dialogOpen = ref(false)
const saving = ref(false)
const dialogError = ref('')
const form = reactive({ userId: '', displayName: '' })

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
onMounted(load)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div><h1>用户管理</h1><p>新增 aicenter 用户，对应 PRD 项目的管理员。初始密码默认为用户ID。</p></div>
      <button type="button" class="btn-primary" @click="openCreate"><AppIcon name="plus" :size="17" /><span>新增用户</span></button>
    </header>
    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>
    <div class="panel table-panel">
      <el-table v-loading="loading" :data="users" style="width: 100%" row-key="userId">
        <el-table-column label="用户ID" min-width="230"><template #default="{ row }"><span class="url-text">{{ row.userId }}</span></template></el-table-column>
        <el-table-column prop="displayName" label="显示名称" min-width="140" />
        <el-table-column prop="username" label="登录名" min-width="140" />
        <el-table-column label="角色" width="130"><template #default="{ row }"><span class="tag-chip">{{ row.role === 'SUPER_ADMIN' ? '超级管理员' : '用户' }}</span></template></el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" />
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
  </section>
</template>
