<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { createPersona, deletePersona, listPersonas, updatePersona } from '../api'
import { ApiError } from '../api/http'
import type { PersonaInput, PersonaView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const items = ref<PersonaView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const keyword = ref('')
const appliedKeyword = ref('')
const loading = ref(false)
const error = ref('')
const busyId = ref('')

const dialogOpen = ref(false)
const dialogError = ref('')
const saving = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()

function emptyForm(): PersonaInput {
  return { name: '', title: '', description: '', systemPrompt: '', tags: '', enabled: true }
}

const form = reactive<PersonaInput>(emptyForm())

const rules: FormRules = {
  name: [
    { required: true, message: '请输入人格名称', trigger: 'blur' },
    { max: 64, message: '人格名称最长 64 字', trigger: 'blur' },
  ],
  title: [{ max: 100, message: '身份最长 100 字', trigger: 'blur' }],
  tags: [{ max: 500, message: '标签最长 500 字', trigger: 'blur' }],
  description: [{ max: 2000, message: '说明最长 2000 字', trigger: 'blur' }],
  systemPrompt: [{ max: 20000, message: '系统提示词最长 20000 字', trigger: 'blur' }],
}

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const result = await listPersonas({ keyword: appliedKeyword.value || undefined, page: page.value, size })
    items.value = result.items
    total.value = result.total
    if (result.items.length === 0 && page.value > 1 && result.total > 0) {
      page.value = Math.max(1, Math.ceil(result.total / size))
      await load()
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取人格库失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

function onSearch(): void {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
  load()
}

function clearSearch(): void {
  keyword.value = ''
  appliedKeyword.value = ''
  page.value = 1
  load()
}

function onPage(next: number): void {
  page.value = next
  load()
}

function openCreate(): void {
  editingId.value = null
  dialogError.value = ''
  Object.assign(form, emptyForm())
  dialogOpen.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: PersonaView): void {
  editingId.value = row.personaId
  dialogError.value = ''
  Object.assign(form, {
    name: row.name,
    title: row.title ?? '',
    description: row.description ?? '',
    systemPrompt: row.systemPrompt ?? '',
    tags: row.tags ?? '',
    enabled: row.enabled,
  } satisfies PersonaInput)
  dialogOpen.value = true
  nextTick(() => formRef.value?.clearValidate())
}

async function submitForm(): Promise<void> {
  if (saving.value || !formRef.value) {
    return
  }
  dialogError.value = ''
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    const payload: PersonaInput = {
      name: form.name.trim(),
      title: (form.title ?? '').trim(),
      description: (form.description ?? '').trim(),
      systemPrompt: (form.systemPrompt ?? '').trim(),
      tags: (form.tags ?? '').trim(),
      enabled: form.enabled,
    }
    if (editingId.value) {
      await updatePersona(editingId.value, payload)
      ElMessage.success('人格已更新')
    } else {
      await createPersona(payload)
      ElMessage.success('人格已创建')
      keyword.value = ''
      appliedKeyword.value = ''
      page.value = 1
    }
    dialogOpen.value = false
    await load()
  } catch (e) {
    dialogError.value = e instanceof ApiError ? e.message : '保存失败，请稍后重试。'
  } finally {
    saving.value = false
  }
}

function rowPayload(row: PersonaView, enabled: boolean): PersonaInput {
  return {
    name: row.name,
    title: row.title ?? '',
    description: row.description ?? '',
    systemPrompt: row.systemPrompt ?? '',
    tags: row.tags ?? '',
    enabled,
  }
}

async function toggleEnabled(row: PersonaView, value: boolean): Promise<void> {
  if (busyId.value) {
    return
  }
  busyId.value = row.personaId
  try {
    const updated = await updatePersona(row.personaId, rowPayload(row, value))
    Object.assign(row, updated)
    ElMessage.success(value ? `已启用「${row.name}」` : `已停用「${row.name}」`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '切换状态失败，请稍后重试。')
  } finally {
    busyId.value = ''
  }
}

async function removeRow(row: PersonaView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `删除人格「${row.name}」？系统提示词与标签会一起删除。`,
      '删除人格',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' },
    )
  } catch {
    return
  }
  try {
    await deletePersona(row.personaId)
    ElMessage.success('人格已删除')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '删除失败，请稍后重试。')
  }
}

function tagList(tags: string | null): string[] {
  return tags ? tags.split(',').map((tag) => tag.trim()).filter(Boolean) : []
}

onMounted(load)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>人格库</h1>
        <p>沉淀可复用的人格资产：身份、说明、系统提示词与标签。</p>
      </div>
      <button type="button" class="btn-primary" @click="openCreate">
        <AppIcon name="plus" :size="17" />
        <span>新增人格</span>
      </button>
    </header>

    <div class="toolbar">
      <form class="toolbar-search" role="search" @submit.prevent="onSearch">
        <label for="persona-search" class="sr-only">搜索人格库</label>
        <span class="search-field">
          <AppIcon name="search" :size="17" />
          <input
            id="persona-search"
            v-model="keyword"
            type="search"
            name="personaKeyword"
            placeholder="搜索名称、身份或标签"
            autocomplete="off"
            spellcheck="false"
            maxlength="128"
          />
        </span>
        <button type="submit" class="btn-ghost">搜索</button>
        <button v-if="keyword || appliedKeyword" type="button" class="btn-text" @click="clearSearch">清除</button>
      </form>
      <button type="button" class="btn-ghost" aria-label="刷新人格列表" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="17" :class="{ spinning: loading }" />
        <span>刷新</span>
      </button>
    </div>

    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>

    <div class="panel table-panel">
      <el-table v-loading="loading" :data="items" style="width: 100%" row-key="personaId">
        <el-table-column label="人格" min-width="168">
          <template #default="{ row }">
            <div class="cell-main">
              <strong>{{ row.name }}</strong>
              <small v-if="row.title">{{ row.title }}</small>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="标签" min-width="150">
          <template #default="{ row }">
            <div v-if="tagList(row.tags).length" class="tag-row">
              <span v-for="tag in tagList(row.tags)" :key="tag" class="tag-chip">{{ tag }}</span>
            </div>
            <span v-else class="muted-text">—</span>
          </template>
        </el-table-column>
        <el-table-column label="说明" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'muted-text': !row.description }">{{ row.description || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="系统提示词" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.systemPrompt" class="prompt-preview">{{ row.systemPrompt }}</span>
            <span v-else class="muted-text">未填写</span>
          </template>
        </el-table-column>
        <el-table-column label="启用" width="82">
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              :loading="busyId === row.personaId"
              :aria-label="`${row.enabled ? '停用' : '启用'} ${row.name}`"
              @change="(value: string | number | boolean) => toggleEnabled(row, Boolean(value))"
            />
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="168" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <div class="row-actions is-compact">
              <button type="button" class="row-action" :aria-label="`编辑 ${row.name}`" @click="openEdit(row)">
                <AppIcon name="edit" :size="14" /><span>编辑</span>
              </button>
              <button type="button" class="row-action is-danger" :aria-label="`删除 ${row.name}`" @click="removeRow(row)">
                <AppIcon name="trash" :size="14" /><span>删除</span>
              </button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <div class="empty-state">
            <span class="empty-mark is-mint"><AppIcon name="persona" :size="26" /></span>
            <template v-if="appliedKeyword">
              <p class="empty-title">没有匹配的人格</p>
              <p class="empty-desc">换一个关键词，或清除搜索条件查看全部。</p>
              <button type="button" class="btn-ghost" @click="clearSearch">清除搜索</button>
            </template>
            <template v-else>
              <p class="empty-title">还没有人格</p>
              <p class="empty-desc">创建人格，写下身份、说明与系统提示词，作为后续对话的基础。</p>
              <button type="button" class="btn-primary" @click="openCreate">
                <AppIcon name="plus" :size="16" /><span>新增人格</span>
              </button>
            </template>
          </div>
        </template>
      </el-table>

      <div v-if="total > 0" class="table-foot">
        <span class="foot-note">共 {{ total }} 个人格</span>
        <el-pagination
          :current-page="page"
          :page-size="size"
          :total="total"
          layout="prev, pager, next"
          :hide-on-single-page="true"
          @current-change="onPage"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialogOpen"
      :title="editingId ? '编辑人格' : '新增人格'"
      width="620px"
      :close-on-click-modal="false"
      @closed="dialogError = ''"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submitForm">
        <div class="form-grid">
          <el-form-item label="人格名称" prop="name">
            <el-input id="persona-name" v-model="form.name" maxlength="64" autocomplete="off" placeholder="例如：守门人" />
          </el-form-item>
          <el-form-item label="身份或称谓" prop="title">
            <el-input id="persona-title" v-model="form.title" maxlength="100" autocomplete="off" placeholder="例如：城门守卫" />
          </el-form-item>
        </div>

        <el-form-item label="标签" prop="tags">
          <el-input id="persona-tags" v-model="form.tags" maxlength="500" autocomplete="off" placeholder="守卫, 城门, 谨慎" />
          <p class="field-hint">用逗号分隔，保存时会去重并统一为英文逗号。</p>
        </el-form-item>

        <el-form-item label="说明" prop="description">
          <el-input id="persona-description" v-model="form.description" type="textarea" :rows="3" maxlength="2000" placeholder="这个人格是谁，说话与行事有什么特点。" />
        </el-form-item>

        <el-form-item label="系统提示词" prop="systemPrompt">
          <el-input id="persona-prompt" v-model="form.systemPrompt" type="textarea" :rows="8" maxlength="20000" placeholder="描述人格的身份、语气、目标与行为边界。" />
          <p class="field-hint">当前 {{ form.systemPrompt.length }} 字，上限 20000 字。</p>
        </el-form-item>

        <el-form-item label="启用状态">
          <div class="switch-line">
            <el-switch v-model="form.enabled" aria-label="启用该人格" />
            <span>{{ form.enabled ? '启用，可被后续功能引用' : '停用，保留内容但不参与调用' }}</span>
          </div>
        </el-form-item>

        <p v-if="dialogError" class="form-error" role="alert">{{ dialogError }}</p>
      </el-form>
      <template #footer>
        <div class="dialog-foot">
          <button type="button" class="btn-ghost" :disabled="saving" @click="dialogOpen = false">取消</button>
          <button type="button" class="btn-primary" :disabled="saving" @click="submitForm">
            {{ saving ? '保存中…' : editingId ? '保存修改' : '创建人格' }}
          </button>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.tag-row { display: flex; flex-wrap: wrap; gap: 6px; }
.tag-chip { display: inline-flex; align-items: center; padding: 2px 9px; border-radius: 999px; background: #e9f2ed; color: #245a4a; font-size: 12px; line-height: 1.6; white-space: nowrap; }
.prompt-preview { color: var(--ink-2); }
.spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .spinning { animation: none; } }
</style>
