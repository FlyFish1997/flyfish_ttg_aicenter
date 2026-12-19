<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createWorldview, deleteWorldview, getPersona, getWorldview, listWorldviews, updateWorldview } from '../api'
import { ApiError } from '../api/http'
import type { PersonaView, WorldviewInput, WorldviewView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

/** 世界观与人格都由 PRD 推送；AI 中心只读，不提供新增 / 编辑 / 删除。 */
const admin = computed(() => false)
const items = ref<WorldviewView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const keyword = ref('')
const loading = ref(false)
const error = ref('')
const detailOpen = ref(false)
const detail = ref<WorldviewView | null>(null)
const personaDetailOpen = ref(false)
const personaDetail = ref<PersonaView | null>(null)
const dialogOpen = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const dialogError = ref('')
const form = reactive<WorldviewInput>({ name: '', content: '' })

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const result = await listWorldviews({ keyword: keyword.value.trim() || undefined, page: page.value, size })
    items.value = result.items
    total.value = result.total
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取世界观失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}
function search(): void { page.value = 1; load() }
function openCreate(): void { editingId.value = null; form.name = ''; form.content = ''; dialogError.value = ''; dialogOpen.value = true }
function openEdit(row: WorldviewView): void { editingId.value = row.worldviewId; form.name = row.name; form.content = row.content ?? ''; dialogError.value = ''; dialogOpen.value = true }
async function viewDetail(id: string): Promise<void> {
  try {
    detail.value = await getWorldview(id)
    detailOpen.value = true
  } catch (e) { ElMessage.error(e instanceof ApiError ? e.message : '读取详情失败') }
}
async function viewPersona(personaId: string): Promise<void> {
  try {
    personaDetail.value = await getPersona(personaId)
    personaDetailOpen.value = true
  } catch (e) { ElMessage.error(e instanceof ApiError ? e.message : '读取人格详情失败') }
}

function tagList(tags: string | null): string[] {
  return tags ? tags.split(',').map((t) => t.trim()).filter(Boolean) : []
}

async function save(): Promise<void> {
  if (saving.value) return
  if (!form.name.trim()) { dialogError.value = '请输入世界观名称'; return }
  saving.value = true; dialogError.value = ''
  try {
    const payload: WorldviewInput = { name: form.name.trim(), content: form.content }
    if (editingId.value) { await updateWorldview(editingId.value, payload); ElMessage.success('世界观已更新') }
    else { await createWorldview(payload); ElMessage.success('世界观已创建') }
    dialogOpen.value = false; await load()
  } catch (e) { dialogError.value = e instanceof ApiError ? e.message : '保存失败' } finally { saving.value = false }
}
async function removeRow(row: WorldviewView): Promise<void> {
  try { await ElMessageBox.confirm(`删除世界观「${row.name}」？名下还有人格时不能删除。`, '删除世界观', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }) } catch { return }
  try { await deleteWorldview(row.worldviewId); ElMessage.success('世界观已删除'); await load() } catch (e) { ElMessage.error(e instanceof ApiError ? e.message : '删除失败') }
}
onMounted(load)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>世界观库</h1>
        <p>{{ admin ? '管理世界观与其名下人格；PRD 同步的世界观按「管理员用户id/店家id」维度归档。' : '查阅同步到你名下的世界观及其人格。' }}</p>
      </div>
      <button v-if="admin" type="button" class="btn-primary" @click="openCreate"><AppIcon name="plus" :size="17" /><span>新增世界观</span></button>
    </header>
    <div class="toolbar">
      <form class="toolbar-search" role="search" @submit.prevent="search">
        <label for="worldview-search" class="sr-only">搜索世界观</label>
        <span class="search-field"><AppIcon name="search" :size="17" /><input id="worldview-search" v-model="keyword" type="search" placeholder="搜索名称、维度或来源ID" /></span>
        <button type="submit" class="btn-ghost">搜索</button>
      </form>
      <button type="button" class="btn-ghost" :disabled="loading" @click="load"><AppIcon name="refresh" :size="17" /><span>刷新</span></button>
    </div>
    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>
    <div class="panel table-panel">
      <el-table v-loading="loading" :data="items" style="width: 100%" row-key="worldviewId">
        <el-table-column label="名称" min-width="180"><template #default="{ row }"><div class="cell-main"><strong>{{ row.name }}</strong><small v-if="row.externalId">来源 PRD：#{{ row.externalId }}</small><small v-else>AI 中心手工创建</small></div></template></el-table-column>
        <el-table-column label="归属维度" min-width="220"><template #default="{ row }"><span class="url-text">{{ row.dimension }}</span></template></el-table-column>
        <el-table-column label="人格数" width="90" prop="personaCount" />
        <el-table-column prop="updatedAt" label="更新时间" width="168" />
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <button type="button" class="row-action is-test" @click="viewDetail(row.worldviewId)"><AppIcon name="search" :size="14" /><span>查看</span></button>
              <button v-if="admin" type="button" class="row-action" @click="openEdit(row)"><AppIcon name="edit" :size="14" /><span>编辑</span></button>
              <button v-if="admin" type="button" class="row-action is-danger" @click="removeRow(row)"><AppIcon name="trash" :size="14" /><span>删除</span></button>
            </div>
          </template>
        </el-table-column>
        <template #empty><div class="empty-state"><span class="empty-mark"><AppIcon name="world" :size="26" /></span><p class="empty-title">还没有世界观</p><p class="empty-desc">{{ admin ? '点击“新增世界观”，或在 PRD 同步后到这里查看。' : '当前没有同步到你的世界观。' }}</p><button v-if="admin" type="button" class="btn-primary" @click="openCreate"><AppIcon name="plus" :size="16" /><span>新增世界观</span></button></div></template>
      </el-table>
      <div v-if="total > 0" class="table-foot"><span class="foot-note">共 {{ total }} 个世界观</span><el-pagination :current-page="page" :page-size="size" :total="total" layout="prev, pager, next" :hide-on-single-page="true" @current-change="(p: number) => { page = p; load() }" /></div>
    </div>

    <el-dialog v-model="dialogOpen" :title="editingId ? '编辑世界观' : '新增世界观'" width="620px">
      <form @submit.prevent="save">
        <div class="field"><label for="wv-name">世界观名称</label><input id="wv-name" v-model="form.name" class="field-input" maxlength="200" required placeholder="例如：灰港谜案" /></div>
        <div class="field" style="margin-top:16px"><label for="wv-content">世界观正文</label><textarea id="wv-content" v-model="form.content" class="field-input" style="height:220px;padding:10px 14px;resize:vertical" maxlength="20000" placeholder="纯文本，允许 Markdown" /></div>
        <p v-if="dialogError" class="form-error" role="alert">{{ dialogError }}</p>
      </form>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" :disabled="saving" @click="dialogOpen = false">取消</button><button type="button" class="btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : editingId ? '保存修改' : '创建世界观' }}</button></div></template>
    </el-dialog>

    <el-dialog v-model="detailOpen" :title="detail?.name || '世界观详情'" width="720px">
      <template v-if="detail">
        <dl class="wv-meta"><div><dt>世界观ID</dt><dd>{{ detail.worldviewId }}</dd></div><div><dt>归属维度</dt><dd>{{ detail.dimension }}</dd></div><div><dt>来源</dt><dd>{{ detail.externalId ? 'PRD #' + detail.externalId : 'AI 中心手工创建' }}</dd></div></dl>
        <div class="wv-content">{{ detail.content || '（暂无正文）' }}</div>
        <h3 class="wv-sub">名下人格（{{ detail.personaCount }}）</h3>
        <div v-if="detail.personas.length" class="wv-personas">
          <button v-for="p in detail.personas" :key="p.personaId" type="button" class="wv-persona-btn" :aria-label="`查看人格详情 ${p.name}`" @click="viewPersona(p.personaId)">
            <strong>{{ p.name }}</strong>
            <small>{{ p.title || '未填写身份' }}{{ p.enabled ? '' : ' · 停用' }}</small>
            <AppIcon name="arrow" :size="13" />
          </button>
        </div>
        <p v-else class="muted-text">该世界观下还没有人格。</p>
        <p class="field-hint">点击人格卡片查看完整详情（说明、标签、系统提示词）。</p>
      </template>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" @click="detailOpen = false">关闭</button></div></template>
    </el-dialog>

    <el-dialog v-model="personaDetailOpen" :title="personaDetail?.name || '人格详情'" width="720px" append-to-body>
      <template v-if="personaDetail">
        <dl class="wv-meta">
          <div><dt>所属世界观</dt><dd>{{ personaDetail.worldviewName || '—' }}</dd></div>
          <div><dt>身份 / 定位</dt><dd>{{ personaDetail.title || '—' }}</dd></div>
          <div><dt>状态</dt><dd>{{ personaDetail.enabled ? '启用' : '停用' }}</dd></div>
          <div><dt>人格ID</dt><dd>{{ personaDetail.personaId }}</dd></div>
          <div><dt>创建时间</dt><dd>{{ personaDetail.createdAt }}</dd></div>
          <div><dt>更新时间</dt><dd>{{ personaDetail.updatedAt }}</dd></div>
        </dl>
        <h3 class="wv-sub">标签</h3>
        <div v-if="tagList(personaDetail.tags).length" class="wv-personas"><span v-for="tag in tagList(personaDetail.tags)" :key="tag" class="tag-chip">{{ tag }}</span></div>
        <p v-else class="muted-text">未设置标签。</p>
        <h3 class="wv-sub">人格说明</h3>
        <div class="wv-content is-short">{{ personaDetail.description || '（暂无说明）' }}</div>
        <h3 class="wv-sub">系统提示词</h3>
        <div class="wv-content">{{ personaDetail.systemPrompt || '（暂无系统提示词）' }}</div>
      </template>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" @click="personaDetailOpen = false">关闭</button></div></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.wv-meta { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; margin: 0 0 16px; }
.wv-meta dt { font-size: 12px; color: var(--muted); }
.wv-meta dd { margin: 4px 0 0; font-size: 13px; color: var(--ink); overflow-wrap: anywhere; }
.wv-content { max-height: 260px; overflow: auto; padding: 14px 16px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface-2); white-space: pre-wrap; line-height: 1.8; overflow-wrap: anywhere; }
.wv-content.is-short { max-height: 140px; }
.wv-sub { margin: 20px 0 10px; font-size: 15px; }
.wv-personas { display: flex; flex-wrap: wrap; gap: 8px; }
.wv-persona-btn { display: inline-flex; align-items: center; gap: 8px; padding: 9px 12px; border: 1px solid var(--line-strong); border-radius: 10px; background: var(--surface); color: var(--ink); cursor: pointer; text-align: left; transition: border-color .15s ease, background-color .15s ease; }
.wv-persona-btn:hover { border-color: var(--green); background: var(--surface-2); }
.wv-persona-btn strong { font-size: 13px; font-weight: 600; }
.wv-persona-btn small { font-size: 12px; color: var(--muted); }
.wv-persona-btn svg { color: var(--green); }
</style>
