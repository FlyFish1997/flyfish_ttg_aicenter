<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getOverview } from '../api'
import { ApiError } from '../api/http'
import type { DashboardOverview } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const overview = ref<DashboardOverview | null>(null)
const loading = ref(true)
const error = ref('')

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    overview.value = await getOverview()
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取概况失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

onMounted(load)

const successRate = computed(() => {
  const data = overview.value
  if (!data || data.callTotal === 0) {
    return '—'
  }
  return `${Math.round((data.callSuccess / data.callTotal) * 100)}%`
})

function sceneLabel(scene: string): string {
  if (scene === 'CONNECTIVITY_TEST') return '连通性测试'
  if (scene === 'DECISION') return '决策调用'
  if (scene === 'RULE_QA') return '规则问答'
  return scene
}

function duration(ms: number | null): string {
  return ms === null || ms === undefined ? '—' : `${ms} ms`
}
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>仪表盘</h1>
        <p>查看模型接入、人格资产与调用概况。</p>
      </div>
      <button type="button" class="btn-ghost" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="17" />
        <span>{{ loading ? '刷新中…' : '刷新' }}</span>
      </button>
    </header>

    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>

    <div class="dash-grid">
      <section class="pulse-board" aria-labelledby="pulse-title">
        <div class="pulse-rings" aria-hidden="true">
          <svg viewBox="0 0 420 420" fill="none">
            <circle cx="300" cy="210" r="42" stroke="#E49A45" stroke-opacity=".55" />
            <circle cx="300" cy="210" r="86" stroke="#8FC7B1" stroke-opacity=".26" />
            <circle cx="300" cy="210" r="142" stroke="#8FC7B1" stroke-opacity=".17" />
            <circle cx="300" cy="210" r="204" stroke="#8FC7B1" stroke-opacity=".1" />
            <circle cx="300" cy="210" r="7" class="pulse-dot" fill="#E49A45" />
            <path d="M300 168A42 42 0 0 1 342 210" stroke="#E49A45" stroke-width="2.5" stroke-linecap="round" />
          </svg>
        </div>

        <p id="pulse-title" class="pulse-label">累计调用</p>
        <p class="pulse-number">
          <span class="pulse-value">{{ overview?.callTotal ?? '—' }}</span>
          <span class="pulse-unit">次</span>
        </p>
        <p class="pulse-note">
          今日调用 <strong>{{ overview?.todayCalls ?? 0 }}</strong> 次
          <span class="pulse-sep" aria-hidden="true"></span>
          成功率 <strong>{{ successRate }}</strong>
        </p>
        <dl class="pulse-metrics">
          <div>
            <dt>成功</dt>
            <dd>{{ overview?.callSuccess ?? 0 }}</dd>
          </div>
          <div>
            <dt>失败</dt>
            <dd>{{ overview?.callFailure ?? 0 }}</dd>
          </div>
          <div>
            <dt>模型服务</dt>
            <dd>{{ overview?.providerEnabled ?? 0 }}<small> / {{ overview?.providerTotal ?? 0 }} 启用</small></dd>
          </div>
        </dl>
      </section>

      <section class="panel access-panel" aria-labelledby="access-title">
        <div class="panel-head">
          <h2 id="access-title">接入清单</h2>
          <span class="panel-hint">当前可用资产</span>
        </div>

        <ul class="access-list">
          <li>
            <span class="access-icon"><AppIcon name="provider" :size="20" /></span>
            <span class="access-copy">
              <strong>模型服务</strong>
              <small>{{ overview?.providerEnabled ?? 0 }} 个启用，共 {{ overview?.providerTotal ?? 0 }} 个</small>
            </span>
            <RouterLink to="/providers" class="text-link" aria-label="管理模型服务">管理 <AppIcon name="arrow" :size="14" /></RouterLink>
          </li>
          <li>
            <span class="access-icon is-mint"><AppIcon name="persona" :size="20" /></span>
            <span class="access-copy">
              <strong>人格库</strong>
              <small>{{ overview?.personaEnabled ?? 0 }} 个人格启用，共 {{ overview?.personaTotal ?? 0 }} 个</small>
            </span>
            <RouterLink to="/personas" class="text-link" aria-label="管理人格库">管理 <AppIcon name="arrow" :size="14" /></RouterLink>
          </li>
        </ul>

        <RouterLink v-if="overview && overview.providerTotal === 0" to="/providers?new=1" class="access-cta">
          <AppIcon name="plus" :size="16" />
          <span>接入第一个模型服务</span>
        </RouterLink>

        <div v-if="overview" class="sys-strip">
          <span>版本 {{ overview.system.version }}</span>
          <span>Java {{ overview.system.javaVersion }}</span>
          <span>{{ overview.system.dbProduct }}</span>
        </div>
      </section>
    </div>

    <section class="panel recent-panel" aria-labelledby="recent-title">
      <div class="panel-head">
        <div>
          <h2 id="recent-title">最近调用</h2>
          <span class="panel-hint">最近 8 条模型调用记录</span>
        </div>
        <RouterLink to="/call-logs" class="text-link" aria-label="查看全部调用日志">查看全部 <AppIcon name="arrow" :size="14" /></RouterLink>
      </div>

      <el-table :data="overview?.recentLogs ?? []" style="width: 100%">
        <el-table-column prop="createdAt" label="时间" width="176" />
        <el-table-column label="服务" min-width="140">
          <template #default="{ row }">{{ row.providerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="模型" min-width="130">
          <template #default="{ row }">{{ row.modelName || '—' }}</template>
        </el-table-column>
        <el-table-column label="场景" width="118">
          <template #default="{ row }">{{ sceneLabel(row.scene) }}</template>
        </el-table-column>
        <el-table-column label="结果" width="100">
          <template #default="{ row }">
            <span class="result-pill" :class="row.success ? 'is-success' : 'is-failure'">
              <span class="result-dot" aria-hidden="true"></span>{{ row.success ? '成功' : '失败' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="100" align="right">
          <template #default="{ row }">{{ duration(row.latencyMs) }}</template>
        </el-table-column>
        <template #empty>
          <div class="empty-state is-compact">
            <p class="empty-title">还没有调用记录</p>
            <p class="empty-desc">到模型服务页执行一次连通性测试，这里就会出现记录。</p>
          </div>
        </template>
      </el-table>
    </section>
  </section>
</template>

<style scoped>
.dash-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(300px, 1fr);
  gap: 20px;
  margin-bottom: 20px;
}

.pulse-board {
  position: relative;
  overflow: hidden;
  min-height: 268px;
  padding: 30px 34px;
  border-radius: var(--radius-lg);
  color: #eef5ef;
  background:
    radial-gradient(120% 140% at 100% 50%, rgba(46, 92, 76, 0.55) 0%, transparent 55%),
    linear-gradient(135deg, #14231e 0%, #1a3028 100%);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.pulse-rings {
  position: absolute;
  right: -40px;
  top: 50%;
  width: 420px;
  height: 420px;
  transform: translateY(-50%);
  pointer-events: none;
}

.pulse-rings svg { width: 100%; height: 100%; }

.pulse-dot { animation: signal-breathe 3.2s ease-in-out infinite; transform-origin: 300px 210px; }

.pulse-label { position: relative; margin: 0; font-size: 14px; color: #a9c4b7; letter-spacing: .04em; }

.pulse-number {
  position: relative;
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin: 6px 0 2px;
}

.pulse-value {
  font-family: var(--font-display);
  font-size: clamp(54px, 7vw, 76px);
  line-height: 1.05;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: #f6f1e7;
}

.pulse-unit { font-size: 15px; color: #a9c4b7; }

.pulse-note { position: relative; margin: 0; font-size: 14px; color: #b8cec2; }
.pulse-note strong { color: #f6f1e7; font-weight: 600; margin-left: 2px; }
.pulse-sep { display: inline-block; width: 1px; height: 12px; margin: 0 12px; background: #3f5d50; vertical-align: -1px; }

.pulse-metrics {
  position: relative;
  display: flex;
  gap: 34px;
  margin: 22px 0 0;
  padding-top: 18px;
  border-top: 1px solid rgba(160, 196, 178, 0.18);
}

.pulse-metrics dt { font-size: 12px; color: #93b1a2; }
.pulse-metrics dd { margin: 4px 0 0; font-size: 20px; font-weight: 600; color: #f6f1e7; }
.pulse-metrics small { font-size: 12px; font-weight: 400; color: #a9c4b7; }

.access-panel { display: flex; flex-direction: column; }
.access-list { list-style: none; margin: 4px 0 0; padding: 0; display: flex; flex-direction: column; }
.access-list li { display: flex; align-items: center; gap: 12px; padding: 14px 0; border-bottom: 1px solid var(--line); }
.access-list li:last-child { border-bottom: none; }
.access-icon { width: 38px; height: 38px; border-radius: 10px; display: grid; place-items: center; background: #fdf1e3; color: #a65c17; flex: none; }
.access-icon.is-mint { background: #e5f2ec; color: #1f6f5c; }
.access-copy { display: flex; flex-direction: column; min-width: 0; gap: 2px; }
.access-copy strong { font-size: 14px; font-weight: 600; }
.access-copy small { font-size: 12px; color: var(--muted); }
.access-list .text-link { margin-left: auto; }
.access-cta { display: inline-flex; align-items: center; justify-content: center; gap: 6px; margin-top: auto; padding: 10px 12px; border-radius: 9px; background: #fdf1e3; color: #8f4d10; font-size: 13px; font-weight: 600; text-decoration: none; }
.access-cta:hover { background: #fbe6cc; }
.sys-strip { margin-top: 14px; padding-top: 14px; border-top: 1px dashed var(--line); display: flex; flex-wrap: wrap; gap: 6px 14px; font-size: 12px; color: var(--muted); }
.recent-panel :deep(.el-table) { margin-top: 4px; }
@keyframes signal-breathe {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: .55; transform: scale(.8); }
}
@media (max-width: 1080px) {
  .dash-grid { grid-template-columns: 1fr; }
}
@media (max-width: 560px) {
  .pulse-board { padding: 24px 22px; min-height: 240px; }
  .pulse-rings { right: -150px; opacity: .6; }
  .pulse-metrics { gap: 22px; }
}
</style>
