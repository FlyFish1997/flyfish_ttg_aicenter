<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  createProvider,
  deleteProvider,
  listProviders,
  testProvider,
  updateProvider,
} from '../api'
import { ApiError } from '../api/http'
import type { ProviderInput, ProviderView, TestResult } from '../api/types'
import AppIcon from '../components/AppIcon.vue'

const route = useRoute()

const items = ref<ProviderView[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const keyword = ref('')
const appliedKeyword = ref('')
const loading = ref(false)
const error = ref('')

const testingId = ref('')
const busyId = ref('')
const testOutcome = ref<{ providerName: string; result: TestResult } | null>(null)

const dialogOpen = ref(false)
const dialogError = ref('')
const saving = ref(false)
const editingId = ref<string | null>(null)
const editingHasKey = ref(false)
const formRef = ref<FormInstance>()

function emptyForm(): ProviderInput {
  return {
    name: '',
    providerType: 'OPENAI_COMPATIBLE',
    baseUrl: '',
    apiKey: '',
    modelName: '',
    timeoutMs: 15000,
    enabled: true,
    decisionDefault: false,
    ruleQaDefault: false,
    remark: '',
  }
}

const form = reactive<ProviderInput>(emptyForm())

const rules: FormRules = {
  name: [
    { required: true, message: '请输入模型服务名称', trigger: 'blur' },
    { max: 64, message: '名称最长 64 字', trigger: 'blur' },
  ],
  providerType: [{ required: true, message: '请选择服务类型', trigger: 'change' }],
  baseUrl: [
    { required: true, message: '请输入服务地址', trigger: 'blur' },
    { pattern: /^https?:\/\/.+/, message: '地址必须以 http:// 或 https:// 开头', trigger: 'blur' },
    { max: 512, message: '地址最长 512 字', trigger: 'blur' },
  ],
  modelName: [
    { required: true, message: '请输入模型名称', trigger: 'blur' },
    { max: 128, message: '模型名称最长 128 字', trigger: 'blur' },
  ],
}

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const result = await listProviders({
      keyword: appliedKeyword.value || undefined,
      page: page.value,
      size,
    })
    items.value = result.items
    total.value = result.total
    if (result.items.length === 0 && page.value > 1 && result.total > 0) {
      page.value = Math.max(1, Math.ceil(result.total / size))
      await load()
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '读取模型服务失败，请稍后重试。'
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
  editingHasKey.value = false
  dialogError.value = ''
  Object.assign(form, emptyForm())
  dialogOpen.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: ProviderView): void {
  editingId.value = row.providerId
  editingHasKey.value = row.hasApiKey
  dialogError.value = ''
  Object.assign(form, {
    name: row.name,
    providerType: row.providerType,
    baseUrl: row.baseUrl,
    apiKey: '',
    modelName: row.modelName,
    timeoutMs: row.timeoutMs,
    enabled: row.enabled,
    decisionDefault: row.decisionDefault,
    ruleQaDefault: Boolean(row.ruleQaDefault),
    remark: row.remark ?? '',
  } satisfies ProviderInput)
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
  if (typeof form.timeoutMs !== 'number' || !Number.isFinite(form.timeoutMs)) {
    dialogError.value = '超时必须是 1000 到 120000 之间的毫秒数。'
    return
  }
  saving.value = true
  try {
    const payload: ProviderInput = {
      name: form.name.trim(),
      providerType: form.providerType,
      baseUrl: form.baseUrl.trim(),
      modelName: form.modelName.trim(),
      timeoutMs: form.timeoutMs,
      enabled: form.enabled,
      decisionDefault: form.enabled ? form.decisionDefault : false,
      ruleQaDefault: form.enabled ? form.ruleQaDefault : false,
      remark: (form.remark ?? '').trim(),
    }
    const key = (form.apiKey ?? '').trim()
    if (key) {
      payload.apiKey = key
    }
    if (editingId.value) {
      await updateProvider(editingId.value, payload)
      ElMessage.success('模型服务已更新')
    } else {
      await createProvider(payload)
      ElMessage.success('模型服务已创建')
      keyword.value = ''
      appliedKeyword.value = ''
      page.value = 1
    }
    // 提交成功后立刻清掉内存里的密钥输入，不等弹窗关闭动画
    form.apiKey = ''
    dialogOpen.value = false
    await load()
  } catch (e) {
    dialogError.value = e instanceof ApiError ? e.message : '保存失败，请稍后重试。'
  } finally {
    saving.value = false
  }
}

function rowPayload(row: ProviderView): ProviderInput {
  return {
    name: row.name,
    providerType: row.providerType,
    baseUrl: row.baseUrl,
    modelName: row.modelName,
    timeoutMs: row.timeoutMs,
    enabled: row.enabled,
    decisionDefault: row.decisionDefault,
    ruleQaDefault: Boolean(row.ruleQaDefault),
    remark: row.remark ?? '',
  }
}

async function toggleEnabled(row: ProviderView, value: boolean): Promise<void> {
  if (busyId.value) {
    return
  }
  busyId.value = row.providerId
  try {
    const updated = await updateProvider(row.providerId, {
      ...rowPayload(row),
      enabled: value,
      decisionDefault: value ? row.decisionDefault : false,
      ruleQaDefault: value ? Boolean(row.ruleQaDefault) : false,
    })
    Object.assign(row, updated)
    ElMessage.success(value ? `已启用「${row.name}」` : `已停用「${row.name}」`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '切换状态失败，请稍后重试。')
  } finally {
    busyId.value = ''
  }
}

async function toggleDecisionDefault(row: ProviderView, value: boolean): Promise<void> {
  if (busyId.value || !row.enabled) {
    return
  }
  busyId.value = row.providerId
  try {
    await updateProvider(row.providerId, { ...rowPayload(row), decisionDefault: value })
    ElMessage.success(value ? `已将「${row.name}」设为决策默认模型` : `已取消「${row.name}」的决策默认标记`)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '切换决策默认模型失败，请稍后重试。')
  } finally {
    busyId.value = ''
  }
}

async function toggleRuleQaDefault(row: ProviderView, value: boolean): Promise<void> {
  if (busyId.value || !row.enabled) {
    return
  }
  busyId.value = row.providerId
  try {
    await updateProvider(row.providerId, { ...rowPayload(row), ruleQaDefault: value })
    ElMessage.success(value ? `已将「${row.name}」设为规则问答默认模型` : `已取消「${row.name}」的规则问答默认标记`)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '切换规则问答默认模型失败，请稍后重试。')
  } finally {
    busyId.value = ''
  }
}

function onFormEnabledChange(value: string | number | boolean): void {
  form.enabled = Boolean(value)
  if (!form.enabled) {
    form.decisionDefault = false
    form.ruleQaDefault = false
  }
}

async function removeRow(row: ProviderView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `删除模型服务「${row.name}」？历史调用日志会保留。`,
      '删除模型服务',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' },
    )
  } catch {
    return
  }
  try {
    await deleteProvider(row.providerId)
    ElMessage.success('模型服务已删除')
    if (testOutcome.value?.providerName === row.name) {
      testOutcome.value = null
    }
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '删除失败，请稍后重试。')
  }
}

async function testRow(row: ProviderView): Promise<void> {
  if (testingId.value) {
    return
  }
  testingId.value = row.providerId
  testOutcome.value = null
  try {
    const result = await testProvider(row.providerId)
    testOutcome.value = { providerName: row.name, result }
    if (result.success) {
      ElMessage.success(`「${row.name}」连接成功，耗时 ${result.latencyMs} ms`)
    } else {
      ElMessage.error(`「${row.name}」连接失败，详情见页面提示。`)
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '测试请求失败，请稍后重试。')
  } finally {
    testingId.value = ''
  }
}

function handleDialogClosed(): void {
  // 无论保存成功、取消还是右上角关闭，都把密钥输入从组件状态里清掉
  form.apiKey = ''
  dialogError.value = ''
}

function formatTimeout(ms: number): string {
  return ms % 1000 === 0 ? `${ms / 1000} 秒` : `${ms} ms`
}

onMounted(async () => {
  await load()
  if (route.query.new === '1') {
    openCreate()
  }
})
</script>

<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h1>模型服务</h1>
        <p>接入 OpenAI 兼容的模型端点；可分别标记唯一一条已启用的服务为决策默认模型与规则问答默认模型。</p>
      </div>
      <button type="button" class="btn-primary" @click="openCreate">
        <AppIcon name="plus" :size="17" />
        <span>新增模型服务</span>
      </button>
    </header>

    <div class="toolbar">
      <form class="toolbar-search" role="search" @submit.prevent="onSearch">
        <label for="provider-search" class="sr-only">搜索模型服务</label>
        <span class="search-field">
          <AppIcon name="search" :size="17" />
          <input
            id="provider-search"
            v-model="keyword"
            type="search"
            name="providerKeyword"
            placeholder="搜索名称、地址或模型"
            autocomplete="off"
            spellcheck="false"
            maxlength="128"
          />
        </span>
        <button type="submit" class="btn-ghost">搜索</button>
        <button v-if="keyword || appliedKeyword" type="button" class="btn-text" @click="clearSearch">清除</button>
      </form>
      <button type="button" class="btn-ghost" aria-label="刷新模型服务列表" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="17" :class="{ spinning: loading }" />
        <span>刷新</span>
      </button>
    </div>

    <div v-if="testOutcome" class="test-banner" :class="testOutcome.result.success ? 'is-success' : 'is-failure'" role="status">
      <span class="test-banner-icon"><AppIcon :name="testOutcome.result.success ? 'shield' : 'alert'" :size="20" /></span>
      <div class="test-banner-copy">
        <strong>{{ testOutcome.providerName }}：{{ testOutcome.result.success ? '连接成功' : '连接失败' }}</strong>
        <p v-if="testOutcome.result.success">
          耗时 {{ testOutcome.result.latencyMs }} ms · HTTP {{ testOutcome.result.httpStatus ?? '—' }} · 模型回复：{{ testOutcome.result.reply || '（空）' }}
        </p>
        <p v-else>耗时 {{ testOutcome.result.latencyMs }} ms · {{ testOutcome.result.error || '未知错误' }}</p>
      </div>
      <button type="button" class="icon-button" aria-label="关闭测试结果" @click="testOutcome = null">
        <AppIcon name="close" :size="17" />
      </button>
    </div>

    <p v-if="error" class="form-error panel-error" role="alert">{{ error }}</p>

    <div class="panel table-panel">
      <el-table v-loading="loading" :data="items" style="width: 100%" row-key="providerId">
        <el-table-column label="名称" min-width="156">
          <template #default="{ row }">
            <div class="cell-main">
              <strong>{{ row.name }}</strong>
              <small v-if="row.remark">{{ row.remark }}</small>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="接口地址" min-width="180">
          <template #default="{ row }">
            <span class="url-text">{{ row.baseUrl }}</span>
          </template>
        </el-table-column>
        <el-table-column label="模型" min-width="116">
          <template #default="{ row }"><span class="model-name">{{ row.modelName }}</span></template>
        </el-table-column>
        <el-table-column label="API 密钥" width="120">
          <template #default="{ row }">
            <span v-if="row.hasApiKey" class="key-chip"><AppIcon name="shield" :size="13" />已配置</span>
            <span v-else class="muted-text">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="超时" width="86">
          <template #default="{ row }">{{ formatTimeout(row.timeoutMs) }}</template>
        </el-table-column>
        <el-table-column label="启用" width="74">
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              :loading="busyId === row.providerId"
              :aria-label="`${row.enabled ? '停用' : '启用'} ${row.name}`"
              @change="(value: string | number | boolean) => toggleEnabled(row, Boolean(value))"
            />
          </template>
        </el-table-column>
        <el-table-column label="决策默认" width="96">
          <template #default="{ row }">
            <el-switch
              :model-value="row.decisionDefault"
              :loading="busyId === row.providerId"
              :disabled="!row.enabled"
              :aria-label="`${row.decisionDefault ? '取消' : '设为'}决策默认模型 ${row.name}`"
              @change="(value: string | number | boolean) => toggleDecisionDefault(row, Boolean(value))"
            />
          </template>
        </el-table-column>
        <el-table-column label="规则问答默认" width="118">
          <template #default="{ row }">
            <el-switch
              :model-value="row.ruleQaDefault"
              :loading="busyId === row.providerId"
              :disabled="!row.enabled"
              :title="row.enabled ? (row.ruleQaDefault ? '取消规则问答默认模型' : '设为规则问答默认模型') : '停用的模型服务不能设为规则问答默认模型'"
              :aria-label="`${row.ruleQaDefault ? '取消' : '设为'}规则问答默认模型 ${row.name}`"
              data-testid="provider-rule-qa-default"
              @change="(value: string | number | boolean) => toggleRuleQaDefault(row, Boolean(value))"
            />
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="160" />
        <el-table-column label="操作" width="188" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <button
                type="button"
                class="row-action is-test"
                :disabled="testingId === row.providerId"
                :aria-label="`测试 ${row.name}`"
                @click="testRow(row)"
              >
                <AppIcon name="play" :size="13" />
                <span>{{ testingId === row.providerId ? '测试中' : '测试' }}</span>
              </button>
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
            <span class="empty-mark"><AppIcon name="provider" :size="26" /></span>
            <template v-if="appliedKeyword">
              <p class="empty-title">没有匹配的模型服务</p>
              <p class="empty-desc">换一个关键词，或清除搜索条件查看全部。</p>
              <button type="button" class="btn-ghost" @click="clearSearch">清除搜索</button>
            </template>
            <template v-else>
              <p class="empty-title">还没有模型服务</p>
              <p class="empty-desc">接入第一个 OpenAI 兼容端点，保存后可以直接测试连通性。</p>
              <button type="button" class="btn-primary" @click="openCreate">
                <AppIcon name="plus" :size="16" /><span>新增模型服务</span>
              </button>
            </template>
          </div>
        </template>
      </el-table>

      <div v-if="total > 0" class="table-foot">
        <span class="foot-note">共 {{ total }} 个模型服务</span>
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
      :title="editingId ? '编辑模型服务' : '新增模型服务'"
      width="580px"
      :close-on-click-modal="false"
      @closed="handleDialogClosed"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submitForm">
        <div class="form-grid">
          <el-form-item label="名称" prop="name">
            <el-input id="provider-name" v-model="form.name" maxlength="64" autocomplete="off" placeholder="例如：本地千问" />
          </el-form-item>
          <el-form-item label="服务类型" prop="providerType">
            <el-select id="provider-type" v-model="form.providerType" style="width: 100%">
              <el-option label="OpenAI 兼容" value="OPENAI_COMPATIBLE" />
            </el-select>
          </el-form-item>
        </div>

        <el-form-item label="接口地址" prop="baseUrl">
          <el-input id="provider-base-url" v-model="form.baseUrl" maxlength="512" autocomplete="off" spellcheck="false" placeholder="http://127.0.0.1:11434/v1" />
          <p class="field-hint">以 http:// 或 https:// 开头。调用时会在末尾拼接 /chat/completions。</p>
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="模型名称" prop="modelName">
            <el-input id="provider-model" v-model="form.modelName" maxlength="128" autocomplete="off" spellcheck="false" placeholder="例如：qwen2.5" />
          </el-form-item>
          <el-form-item label="超时（毫秒）" prop="timeoutMs">
            <el-input-number v-model="form.timeoutMs" :min="1000" :max="120000" :step="1000" controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>

        <el-form-item label="API 密钥" prop="apiKey">
          <el-input
            id="provider-api-key"
            v-model="form.apiKey"
            type="password"
            maxlength="512"
            autocomplete="new-password"
            autocapitalize="none"
            spellcheck="false"
            :placeholder="editingId && editingHasKey ? '留空表示保留原密钥' : '可留空，适用于本地免鉴权端点'"
          />
          <p class="field-hint">
            {{ editingId && editingHasKey ? '已保存密钥。留空不修改；填写新值会覆盖旧密钥。保存后只显示“已配置”，不回显明文或片段。' : '密钥加密后存入 H2；保存后只显示“已配置”，不回显明文或片段。' }}
          </p>
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input id="provider-remark" v-model="form.remark" type="textarea" :rows="2" maxlength="500" placeholder="可选，例如：内网测试机" />
        </el-form-item>

        <el-form-item label="启用状态">
          <div class="switch-line">
            <el-switch v-model="form.enabled" aria-label="启用该模型服务" @change="onFormEnabledChange" />
            <span>{{ form.enabled ? '保存后即可用于调用' : '保存后仅停用，不参与调用' }}</span>
          </div>
        </el-form-item>

        <el-form-item label="决策默认模型">
          <div class="switch-line">
            <el-switch v-model="form.decisionDefault" :disabled="!form.enabled" aria-label="设为决策默认模型" />
            <span>
              {{ !form.enabled ? '停用的模型服务不能设为决策默认模型' : form.decisionDefault ? '保存后作为 /v2/decisions 使用的模型' : '不设为决策默认模型' }}
            </span>
          </div>
        </el-form-item>

        <el-form-item label="规则问答默认模型">
          <div class="switch-line">
            <el-switch
              v-model="form.ruleQaDefault"
              :disabled="!form.enabled"
              aria-label="设为规则问答默认模型"
              data-testid="provider-rule-qa-default-form"
            />
            <span data-testid="provider-rule-qa-default-hint">
              {{ !form.enabled ? '停用的模型服务不能设为规则问答默认模型' : form.ruleQaDefault ? '保存后作为 /v2/rule-qa 使用的模型（与决策默认模型相互独立）' : '不设为规则问答默认模型' }}
            </span>
          </div>
        </el-form-item>

        <p v-if="dialogError" class="form-error" role="alert">{{ dialogError }}</p>
      </el-form>
      <template #footer>
        <div class="dialog-foot">
          <button type="button" class="btn-ghost" :disabled="saving" @click="dialogOpen = false">取消</button>
          <button type="button" class="btn-primary" :disabled="saving" @click="submitForm">
            {{ saving ? '保存中…' : editingId ? '保存修改' : '创建模型服务' }}
          </button>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.test-banner {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  margin-bottom: 16px;
  border-radius: var(--radius);
  border: 1px solid transparent;
}
.test-banner.is-success { background: #eaf5ef; border-color: #bcdccb; color: #1c5a44; }
.test-banner.is-failure { background: #fbeeea; border-color: #efc9bf; color: #8f342b; }
.test-banner-icon { flex: none; margin-top: 1px; }
.test-banner-copy { flex: 1; min-width: 0; }
.test-banner-copy strong { display: block; font-size: 14px; font-weight: 600; }
.test-banner-copy p { margin: 4px 0 0; font-size: 13px; line-height: 1.6; overflow-wrap: anywhere; }
.test-banner .icon-button { color: currentColor; }
.spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .spinning { animation: none; } }
</style>
