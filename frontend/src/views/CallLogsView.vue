<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listCallLogs, listUsers } from '../api'
import { ApiError } from '../api/http'
import type { CallLogScene, CallLogView, UserView } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

type ResultFilter = 'all' | 'success' | 'failure'
type SceneFilter = 'all' | CallLogScene

const filters: { value: ResultFilter; label: string }[] = [
  { value: 'all', label: '全部' },
  { value: 'success', label: '成功' },
  { value: 'failure', label: '失败' },
]

const sceneFilters: { value: SceneFilter; label: string }[] = [
  { value: 'all', label: '全部场景' },
  { value: 'CONNECTIVITY_TEST', label: '连通性测试' },
  { value: 'DECISION', label: '决策调用' },
  { value: 'RULE_QA', label: '规则问答' },
]

const TOOL_LABELS: Record<string, string> = {
  move: '移动',
  attack: '攻击',
  use_item: '使用物品',
  use_skill: '使用技能',
  dialogue: '对话',
  explore: '探索',
  give_item: '赠予物品',
  end_turn: '结束回合',
}

const route = useRoute()
const router = useRouter()

// ---------- 用户维度总览（默认视图） ----------
const users = ref<UserView[]>([])
const usersLoading = ref(false)
const usersError = ref('')

const summaryTotals = computed(() => users.value.reduce(
  (sum, u) => ({
    calls: sum.calls + (u.callCount ?? 0),
    tokens: sum.tokens + (u.totalTokens ?? 0),
  }),
  { calls: 0, tokens: 0 },
))

// ---------- 指定用户的调用明细 ----------
const selectedUserId = ref(typeof route.query.userId === 'string' ? route.query.userId : '')
const selectedUser = computed(() => users.value.find((u) => u.userId === selectedUserId.value) ?? null)
const detailMode = computed(() => selectedUserId.value !== '')
const items = ref<CallLogView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const filter = ref<ResultFilter>('all')
const sceneFilter = ref<SceneFilter>('all')
const loading = ref(false)
const error = ref('')

async function loadUsers(): Promise<void> {
  usersLoading.value = true
  usersError.value = ''
  try {
    users.value = await listUsers()
  } catch (e) {
    usersError.value = e instanceof ApiError ? e.message : '读取用户调用统计失败，请稍后重试。'
  } finally {
    usersLoading.value = false
  }
}

async function load(): Promise<void> {
  if (!selectedUserId.value) return
  loading.value = true
  error.value = ''
  try {
    const result = await listCallLogs({
      page: page.value,
      size,
      success: filter.value === 'all' ? null : filter.value === 'success',
      scene: sceneFilter.value === 'all' ? null : sceneFilter.value,
      userId: selectedUserId.value,
    })
    items.value = result.items
    total.value = result.total
    if (result.items.length === 0 && page.value > 1 && result.total > 0) {
      page.value = Math.max(1, Math.ceil(result.total / size))
      await load()
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取调用明细失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

function openUserDetail(row: UserView): void {
  if (selectedUserId.value === row.userId) return
  void router.push({ path: '/call-logs', query: { userId: row.userId } })
}

function backToSummary(): void {
  void router.push('/call-logs')
}

async function refresh(): Promise<void> {
  if (detailMode.value) {
    await load()
  } else {
    await loadUsers()
  }
}

function setFilter(next: ResultFilter): void {
  if (filter.value === next) return
  filter.value = next
  page.value = 1
  void load()
}

function setSceneFilter(next: SceneFilter): void {
  if (sceneFilter.value === next) return
  sceneFilter.value = next
  page.value = 1
  void load()
}

function onPage(next: number): void {
  page.value = next
  void load()
}

function enterDetail(userId: string): void {
  selectedUserId.value = userId
  page.value = 1
  filter.value = 'all'
  sceneFilter.value = 'all'
  items.value = []
  total.value = 0
  error.value = ''
  if (userId) void load()
}

function sceneLabel(scene: string): string {
  if (scene === 'CONNECTIVITY_TEST') return '连通性测试'
  if (scene === 'DECISION') return '决策调用'
  if (scene === 'RULE_QA') return '规则问答'
  return scene
}

function toolLabel(toolName: string | null): string {
  if (!toolName) return ''
  return TOOL_LABELS[toolName] ?? toolName
}

function duration(ms: number | null): string {
  return ms === null ? '—' : `${ms} ms`
}

function limitText(value: number | null): string {
  return value === null || value === undefined ? '不限' : String(value)
}

onMounted(async () => {
  await loadUsers()
  if (selectedUserId.value) await load()
})

watch(
  () => route.query.userId,
  (next) => {
    const normalized = typeof next === 'string' ? next : ''
    if (normalized !== selectedUserId.value) enterDetail(normalized)
  },
)
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>{{ detailMode ? '用户调用明细' : '调用日志' }}</h1>
        <p v-if="!detailMode">先按用户查看累计调用次数与 Token 用量；点击具体用户查看调用明细。</p>
        <p v-else>
          <span class="detail-user">{{ selectedUser ? (selectedUser.displayName || selectedUser.username) : selectedUserId }}</span>
          <span class="detail-id">（{{ selectedUserId }}）</span>
          <template v-if="selectedUser"> · 累计调用 {{ selectedUser.callCount }} 次 · Token {{ selectedUser.totalTokens }}（输入 {{ selectedUser.promptTokens }} / 输出 {{ selectedUser.completionTokens }}）</template>
        </p>
      </div>
      <button type="button" class="btn-ghost" :disabled="loading || usersLoading" @click="refresh">
        <AppIcon name="refresh" :size="17" :class="{ spinning: loading || usersLoading }" />
        <span>{{ loading || usersLoading ? '刷新中…' : '刷新' }}</span>
      </button>
    </header>

    <!-- ============ 用户维度调用总览 ============ -->
    <template v-if="!detailMode">
      <div class="toolbar">
        <span class="toolbar-note" data-testid="user-usage-summary">
          共 {{ users.length }} 位用户 · 累计调用 {{ summaryTotals.calls }} 次 · 累计 Token {{ summaryTotals.tokens }}
        </span>
      </div>
      <p v-if="usersError" class="form-error panel-error" role="alert">{{ usersError }}</p>
      <div class="panel table-panel">
        <el-table
          v-loading="usersLoading"
          :data="users"
          style="width: 100%"
          row-key="userId"
          class="user-summary-table"
          data-testid="call-log-user-summary"
          @row-click="openUserDetail"
        >
          <el-table-column label="用户" min-width="260">
            <template #default="{ row }">
              <div class="user-cell">
                <strong>{{ row.displayName || row.username }}</strong>
                <small>{{ row.username }} · {{ row.userId }}</small>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="角色" width="130">
            <template #default="{ row }"><span class="tag-chip">{{ row.role === 'SUPER_ADMIN' ? '超级管理员' : '用户' }}</span></template>
          </el-table-column>
          <el-table-column label="累计调用次数" min-width="180">
            <template #default="{ row }">
              <strong data-testid="summary-call-count">{{ row.callCount }} 次</strong>
              <span class="summary-limit"> / 上限 {{ limitText(row.callLimit) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="累计 Token 用量" min-width="300">
            <template #default="{ row }">
              <strong data-testid="summary-token-count">{{ row.totalTokens }} Token</strong>
              <span class="summary-limit">（输入 {{ row.promptTokens }} / 输出 {{ row.completionTokens }}） / 上限 {{ limitText(row.tokenLimit) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <button type="button" class="btn-ghost detail-button" data-testid="user-detail-open" @click.stop="openUserDetail(row)">查看调用明细</button>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty-state is-compact">
              <p class="empty-title">还没有用户</p>
              <p class="empty-desc">先在用户管理新增用户。</p>
            </div>
          </template>
        </el-table>
      </div>
    </template>

    <!-- ============ 指定用户的调用明细 ============ -->
    <template v-else>
      <div class="toolbar">
        <button type="button" class="btn-ghost back-button" data-testid="call-log-back" @click="backToSummary">
          <AppIcon name="arrow" :size="15" class="back-icon" /><span>返回用户列表</span>
        </button>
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

      <div class="panel table-panel" data-testid="call-log-detail">
        <el-table v-loading="loading" :data="items" style="width: 100%" row-key="logId">
          <el-table-column prop="createdAt" label="时间" width="176" />
          <el-table-column label="服务" min-width="112">
            <template #default="{ row }">{{ row.providerName || '—' }}</template>
          </el-table-column>
          <el-table-column label="模型" min-width="128">
            <template #default="{ row }">
              <span :class="{ 'muted-text': !row.modelName }">{{ row.modelName || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="场景" width="112">
            <template #default="{ row }"><span class="scene-label">{{ sceneLabel(row.scene) }}</span></template>
          </el-table-column>
          <el-table-column label="工具" width="112">
            <template #default="{ row }">
              <span v-if="row.scene === 'DECISION' && row.toolName" class="tool-label" data-testid="call-log-tool">{{ toolLabel(row.toolName) }}</span>
              <span v-else class="muted-text">—</span>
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
          <el-table-column label="Token（入/出/总）" width="170" align="right">
            <template #default="{ row }">
              <span v-if="row.totalTokens === null || row.totalTokens === undefined" class="muted-text">未上报</span>
              <span v-else>{{ row.promptTokens ?? '—' }} / {{ row.completionTokens ?? '—' }} / {{ row.totalTokens }}</span>
            </template>
          </el-table-column>
          <el-table-column label="HTTP" width="82" align="right">
            <template #default="{ row }">{{ row.httpStatus ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="响应摘要" min-width="260" show-overflow-tooltip>
            <template #default="{ row }">
              <template v-if="row.scene === 'DECISION' || row.scene === 'RULE_QA'">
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
              <p class="empty-title">{{ filter === 'all' ? '该用户还没有调用记录' : filter === 'success' ? '该用户还没有成功的调用' : '该用户还没有失败的调用' }}</p>
              <p class="empty-desc">
                {{ filter === 'all' ? '用户发起模型调用后，这里会出现该用户的调用明细。' : '切换到其他结果筛选查看该用户的全部记录。' }}
              </p>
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
    </template>
  </section>
</template>

<style scoped>
.toolbar-note { font-size: 12px; color: var(--muted); }
.scene-label { color: var(--ink-2); }
.tool-label { color: var(--ink-2); }
.summary-error { color: #9a3b31; }
.spinning { animation: spin 1s linear infinite; }
.user-cell { display: flex; flex-direction: column; gap: 2px; }
.user-cell strong { font-size: 14px; }
.user-cell small { font-size: 12px; color: var(--muted); overflow-wrap: anywhere; }
.summary-limit { font-size: 12px; color: var(--muted); }
.detail-button { padding: 4px 10px; font-size: 12px; }
.user-summary-table :deep(.el-table__row) { cursor: pointer; }
.detail-user { font-weight: 600; color: var(--ink); }
.detail-id { font-family: ui-monospace, monospace; font-size: 12px; color: var(--muted); }
.back-button { padding: 6px 12px; font-size: 13px; }
.back-icon { transform: rotate(180deg); }
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .spinning { animation: none; } }
</style>
