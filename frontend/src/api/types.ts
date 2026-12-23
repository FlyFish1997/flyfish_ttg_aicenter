/** 与 docs/接口契约.md 对齐的前端类型。 */

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface LoginView {
  token: string
  userId: string
  username: string
  displayName: string
  role: 'SUPER_ADMIN' | 'USER'
  expiresAt: string
}

export interface MeView {
  userId: string
  username: string
  displayName: string
  role: 'SUPER_ADMIN' | 'USER'
}

export interface UserView {
  userId: string
  username: string
  displayName: string
  role: string
  enabled: boolean
  createdAt: string
  callCount: number
  promptTokens: number
  completionTokens: number
  totalTokens: number
  /** null = 不限；0 = 不允许继续调用。 */
  callLimit: number | null
  /** null = 不限；按上游 usage 上报的 total_tokens 累计。 */
  tokenLimit: number | null
}

export interface ApiTokenView {
  tokenId: string
  name: string
  createdAt: string
  lastUsedAt: string | null
}

export interface ApiTokenCreatedView extends ApiTokenView {
  token: string
}

export interface PersonaBrief {
  personaId: string
  name: string
  title: string | null
  enabled: boolean
}

export interface WorldviewView {
  worldviewId: string
  name: string
  content: string | null
  dimension: string
  ownerUserId: string
  externalId: string | null
  personaCount: number
  personas: PersonaBrief[]
  createdAt: string
  updatedAt: string
}

export interface WorldviewInput {
  name: string
  content: string
}

export interface ProviderView {
  providerId: string
  name: string
  providerType: string
  baseUrl: string
  modelName: string
  timeoutMs: number
  enabled: boolean
  decisionDefault: boolean
  /** 规则问答默认模型；与 decisionDefault 相互独立，仅已启用服务可为 true，全局至多一条。 */
  ruleQaDefault: boolean
  remark: string
  hasApiKey: boolean
  createdAt: string
  updatedAt: string
}

export interface ProviderInput {
  name: string
  providerType: string
  baseUrl: string
  apiKey?: string
  modelName: string
  timeoutMs: number
  enabled: boolean
  decisionDefault: boolean
  /** 新建缺省 false；更新时仅已启用服务可标记为 true，停用会清除该标记。 */
  ruleQaDefault: boolean
  remark: string
}

export interface TestResult {
  success: boolean
  latencyMs: number
  httpStatus: number | null
  reply: string | null
  error: string | null
  logId: string
  testedAt: string
}

export interface PersonaView {
  personaId: string
  worldviewId: string
  worldviewName: string | null
  name: string
  title: string | null
  description: string | null
  tags: string | null
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface PersonaInput {
  worldviewId: string
  name: string
  title: string
  description: string
  tags: string
  enabled: boolean
}

/** 调用日志场景；与后端 scene 取值对齐。 */
export type CallLogScene = 'CONNECTIVITY_TEST' | 'DECISION' | 'RULE_QA'

export interface CallLogView {
  logId: string
  providerId: string | null
  providerName: string | null
  scene: CallLogScene
  modelName: string | null
  userId: string | null
  promptTokens: number | null
  completionTokens: number | null
  totalTokens: number | null
  requestId: string | null
  campaignId: string | null
  personaId: string | null
  toolName: string | null
  success: boolean
  latencyMs: number | null
  httpStatus: number | null
  replyPreview: string | null
  errorMessage: string | null
  createdAt: string
}

export interface SystemInfo {
  appName: string
  version: string
  javaVersion: string
  osName: string
  serverTime: string
  dbProduct: string
  dbVersion: string
}

export interface DashboardOverview {
  providerTotal: number
  providerEnabled: number
  personaTotal: number
  personaEnabled: number
  callTotal: number
  callSuccess: number
  callFailure: number
  todayCalls: number
  recentLogs: CallLogView[]
  system: SystemInfo
}
