<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { listCallLogs } from '../api'
import { ApiError } from '../api/http'
import type { CallLogView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

type ResultFilter = 'all' | 'success' | 'failure'
type SceneFilter = 'all' | 'CONNECTIVITY_TEST' | 'DECISION'

const filters: { value: ResultFilter; label: string }[] = [
  { value: 'all', label: '全部' },
  { value: 'success', label: '成功' },
  { value: 'failure', label: '失败' },
]

const sceneFilters: { value: SceneFilter; label: string }[] = [
  { value: 'all', label: '全部场景' },
  { value: 'CONNECTIVITY_TEST', label: '连通性测试' },
  { value: 'DECISION', label: '决策调用' },
]

const items = ref<CallLogView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const filter = ref<ResultFilter>('all')
const sceneFilter = ref<SceneFilter>('all')
const loading = ref(false)
const error = ref('')

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const result = await listCallLogs({
      page: page.value,
      size,
      success: filter.value === 'all' ? null : filter.value === 'success',
      scene: sceneFilter.value === 'all' ? null : sceneFilter.value,
    })
    items.value = result.items
    total.value = result.total
    if (result.items.length === 0 && page.value > 1 && result.total > 0) {
      page.value = Math.max(1, Math.ceil(result.total / size))
      await load()
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取调用日志失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

function setFilter(next: ResultFilter): void {
  if (filter.value === next) {
    return
  }
  filter.value = next
  page.value = 1
  load()
}

function setSceneFilter(next: SceneFilter): void {
  if (sceneFilter.value === next) {
    return
  }
  sceneFilter.value = next
  page.value = 1
  load()
}

function onPage(next: number): void {
  page.value = next
  load()
}

function sceneLabel(scene: string): string {
  if (scene === 'CONNECTIVITY_TEST') return '连通性测试'
  if (scene === 'DECISION') return '决策调用'
  return scene
}

function duration(ms: number | null): string {
  return ms === null ? '—' : `${ms} ms`
}

onMounted(load)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>调用日志</h1>
        <p>每次模型调用都会留下记录：连通性测试含响应摘要，决策调用只记元数据、工具名与结果。</p>
      </div>
      <button type="button" class="btn-ghost" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="17" :class="{ spinning: loading }" />
        <span>{{ loading ? '刷新中…' : '刷新' }}</span>
      </button>
    </header>

    <div class="toolbar">
      <div class="seg-filter" role="group" aria-label="按调用场景筛选">
        <button
          v-for="item in sceneFilters"
          :key="item.value"
          type="button"
          class="seg-button"
          :class="{ 'is-active': sceneFilter === item.value }"
          :aria-pressed="sceneFilter === item.value"
          @click="setSceneFilter(item.value)"
        >
          {{ item.label }}
        </button>
      </div>
      <div class="seg-filter" role="group" aria-label="按调用结果筛选">
        <button
          v-for="item in filters"
          :key="item.value"
          type="button"
          class="seg-button"
          :class="{ 'is-active': filter === item.value }"
          :aria-pressed="filter === item.value"
          @click="setFilter(item.value)"
        >
          {{ item.label }}
        </button>
      </div>
      <span class="toolbar-note">按调用时间倒序</span>
    </div>

    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>

    <div class="panel table-panel">
      <el-table v-loading="loading" :data="items" style="width: 100%" row-key="logId">
        <el-table-column prop="createdAt" label="时间" width="176" />
        <el-table-column label="服务" min-width="132">
          <template #default="{ row }">{{ row.providerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="模型" min-width="118">
          <template #default="{ row }">
            <span :class="{ 'muted-text': !row.modelName }">{{ row.modelName || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="场景" width="112">
          <template #default="{ row }"><span class="scene-label">{{ sceneLabel(row.scene) }}</span></template>
        </el-table-column>
        <el-table-column label="工具" width="104">
          <template #default="{ row }">
            <span :class="{ 'muted-text': !row.toolName }">{{ row.scene === 'DECISION' ? (row.toolName || '—') : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="96">
          <template #default="{ row }">
            <span class="result-pill" :class="row.success ? 'is-success' : 'is-failure'">
              <span class="result-dot" aria-hidden="true"></span>{{ row.success ? '成功' : '失败' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="98" align="right">
          <template #default="{ row }">{{ duration(row.latencyMs) }}</template>
        </el-table-column>
        <el-table-column label="HTTP" width="82" align="right">
          <template #default="{ row }">{{ row.httpStatus ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="响应摘要" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="row.scene === 'DECISION'">
              <span v-if="row.success">
                请求 {{ row.requestId || '—' }}<template v-if="row.campaignId"> · 战役 {{ row.campaignId }}</template><template v-if="row.personaId"> · 人格 {{ row.personaId }}</template>
              </span>
              <span v-else class="summary-error">{{ row.errorMessage || '未知错误' }}</span>
            </template>
            <template v-else>
              <span v-if="row.success">{{ row.replyPreview || '（空回复）' }}</span>
              <span v-else class="summary-error">{{ row.errorMessage || '未知错误' }}</span>
            </template>
          </template>
        </el-table-column>
        <template #empty>
          <div class="empty-state">
            <span class="empty-mark"><AppIcon name="logs" :size="26" /></span>
            <p class="empty-title">{{ filter === 'all' ? '还没有调用日志' : filter === 'success' ? '还没有成功的调用' : '还没有失败的调用' }}</p>
            <p class="empty-desc">
              {{ filter === 'all' ? '在模型服务页执行一次连通性测试，这里就会出现记录。' : '切换到其他结果筛选查看全部记录。' }}
            </p>
            <RouterLink v-if="filter === 'all'" to="/providers" class="btn-primary">去测试模型服务</RouterLink>
            <button v-else type="button" class="btn-ghost" @click="setFilter('all')">查看全部记录</button>
          </div>
        </template>
      </el-table>

      <div v-if="total > 0" class="table-foot">
        <span class="foot-note">共 {{ total }} 条调用记录</span>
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
  </section>
</template>

<style scoped>
.toolbar-note { font-size: 12px; color: var(--muted); }
.scene-label { color: var(--ink-2); }
.summary-error { color: #9a3b31; }
.spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .spinning { animation: none; } }
</style>
