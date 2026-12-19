<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getPersona, listPersonas, listWorldviews } from '../api'
import { ApiError } from '../api/http'
import type { PersonaView, WorldviewView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

/** 人格由 PRD 推送，AI 中心只读查阅；人格必须挂靠一个世界观。 */
const items = ref<PersonaView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const keyword = ref('')
const appliedKeyword = ref('')
const worldviewId = ref('')
const worldviews = ref<WorldviewView[]>([])
const loading = ref(false)
const error = ref('')
const detailOpen = ref(false)
const detail = ref<PersonaView | null>(null)

async function openDetail(personaId: string): Promise<void> {
  try {
    detail.value = await getPersona(personaId)
    detailOpen.value = true
  } catch (e) { ElMessage.error(e instanceof ApiError ? e.message : '读取人格详情失败') }
}

async function load(): Promise<void> {
  loading.value = true; error.value = ''
  try {
    const result = await listPersonas({ keyword: appliedKeyword.value || undefined, page: page.value, size, worldviewId: worldviewId.value || undefined })
    items.value = result.items; total.value = result.total
  } catch (e) { error.value = e instanceof ApiError ? e.message : '读取人格库失败，请稍后重试。' } finally { loading.value = false }
}
function search(): void { appliedKeyword.value = keyword.value.trim(); page.value = 1; load() }
function clearSearch(): void { keyword.value = ''; appliedKeyword.value = ''; worldviewId.value = ''; page.value = 1; load() }
async function loadWorldviews(): Promise<void> { try { worldviews.value = (await listWorldviews({ page: 1, size: 100 })).items } catch { worldviews.value = [] } }
function tagList(tags: string | null): string[] { return tags ? tags.split(',').map((t) => t.trim()).filter(Boolean) : [] }
onMounted(() => { load(); loadWorldviews() })
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div><h1>人格库</h1><p>人格与世界观一样由 PRD 推送，AI 中心只读查阅；人格必须挂靠一个世界观。</p></div>
    </header>
    <div class="toolbar">
      <form class="toolbar-search" role="search" @submit.prevent="search">
        <label for="persona-search" class="sr-only">搜索人格库</label>
        <span class="search-field"><AppIcon name="search" :size="17" /><input id="persona-search" v-model="keyword" type="search" placeholder="搜索名称、身份、标签或说明" autocomplete="off" /></span>
        <el-select v-model="worldviewId" placeholder="全部世界观" clearable style="width: 190px" aria-label="按世界观筛选" @change="search">
          <el-option v-for="w in worldviews" :key="w.worldviewId" :label="w.name" :value="w.worldviewId" />
        </el-select>
        <button type="submit" class="btn-ghost">搜索</button>
        <button v-if="keyword || appliedKeyword || worldviewId" type="button" class="btn-text" @click="clearSearch">清除</button>
      </form>
      <button type="button" class="btn-ghost" aria-label="刷新人格列表" :disabled="loading" @click="load"><AppIcon name="refresh" :size="17" /><span>刷新</span></button>
    </div>
    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>
    <div class="panel table-panel">
      <el-table v-loading="loading" :data="items" style="width: 100%" row-key="personaId">
        <el-table-column label="人格" min-width="168"><template #default="{ row }"><div class="cell-main"><strong>{{ row.name }}</strong><small v-if="row.title">{{ row.title }}</small></div></template></el-table-column>
        <el-table-column label="所属世界观" min-width="160"><template #default="{ row }"><span :class="{ 'muted-text': !row.worldviewName }">{{ row.worldviewName || '—' }}</span></template></el-table-column>
        <el-table-column label="标签" min-width="150"><template #default="{ row }"><div v-if="tagList(row.tags).length" class="tag-row"><span v-for="tag in tagList(row.tags)" :key="tag" class="tag-chip">{{ tag }}</span></div><span v-else class="muted-text">—</span></template></el-table-column>
        <el-table-column label="说明" min-width="190" show-overflow-tooltip><template #default="{ row }"><span :class="{ 'muted-text': !row.description }">{{ row.description || '—' }}</span></template></el-table-column>
        <el-table-column label="系统提示词" min-width="190" show-overflow-tooltip><template #default="{ row }"><span v-if="row.systemPrompt">{{ row.systemPrompt }}</span><span v-else class="muted-text">未填写</span></template></el-table-column>
        <el-table-column label="状态" width="86"><template #default="{ row }"><span class="tag-chip" :class="{ 'muted-text': !row.enabled }">{{ row.enabled ? '启用' : '停用' }}</span></template></el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="168" />
        <el-table-column label="操作" width="96" fixed="right">
          <template #default="{ row }">
            <button type="button" class="row-action is-test" :aria-label="`查看 ${row.name} 详情`" @click="openDetail(row.personaId)"><AppIcon name="search" :size="14" /><span>查看</span></button>
          </template>
        </el-table-column>
        <template #empty><div class="empty-state"><span class="empty-mark is-mint"><AppIcon name="persona" :size="26" /></span><p class="empty-title">还没有人格</p><p class="empty-desc">人格由 PRD 系统推送；请在 PRD 中维护人格并同步到 AI 中心。</p></div></template>
      </el-table>
      <div v-if="total > 0" class="table-foot"><span class="foot-note">共 {{ total }} 个人格</span><el-pagination :current-page="page" :page-size="size" :total="total" layout="prev, pager, next" :hide-on-single-page="true" @current-change="(p: number) => { page = p; load() }" /></div>
    </div>

    <el-dialog v-model="detailOpen" :title="detail?.name || '人格详情'" width="720px">
      <template v-if="detail">
        <dl class="detail-meta">
          <div><dt>所属世界观</dt><dd>{{ detail.worldviewName || '—' }}</dd></div>
          <div><dt>身份 / 定位</dt><dd>{{ detail.title || '—' }}</dd></div>
          <div><dt>状态</dt><dd>{{ detail.enabled ? '启用' : '停用' }}</dd></div>
          <div><dt>人格ID</dt><dd>{{ detail.personaId }}</dd></div>
          <div><dt>创建时间</dt><dd>{{ detail.createdAt }}</dd></div>
          <div><dt>更新时间</dt><dd>{{ detail.updatedAt }}</dd></div>
        </dl>
        <h3 class="detail-sub">标签</h3>
        <div v-if="tagList(detail.tags).length" class="tag-row"><span v-for="tag in tagList(detail.tags)" :key="tag" class="tag-chip">{{ tag }}</span></div>
        <p v-else class="muted-text">未设置标签。</p>
        <h3 class="detail-sub">人格说明</h3>
        <div class="detail-box is-short">{{ detail.description || '（暂无说明）' }}</div>
        <h3 class="detail-sub">系统提示词</h3>
        <div class="detail-box">{{ detail.systemPrompt || '（暂无系统提示词）' }}</div>
      </template>
      <template #footer><div class="dialog-foot"><button type="button" class="btn-ghost" @click="detailOpen = false">关闭</button></div></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.tag-row { display: flex; flex-wrap: wrap; gap: 6px; }
.tag-chip { display: inline-flex; align-items: center; padding: 2px 9px; border-radius: 999px; background: #e9f2ed; color: #245a4a; font-size: 12px; line-height: 1.6; white-space: nowrap; }
.detail-meta { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; margin: 0 0 16px; }
.detail-meta dt { font-size: 12px; color: var(--muted); }
.detail-meta dd { margin: 4px 0 0; font-size: 13px; color: var(--ink); overflow-wrap: anywhere; }
.detail-sub { margin: 18px 0 8px; font-size: 15px; }
.detail-box { max-height: 240px; overflow: auto; padding: 14px 16px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface-2); white-space: pre-wrap; line-height: 1.8; overflow-wrap: anywhere; }
.detail-box.is-short { max-height: 140px; }
</style>
