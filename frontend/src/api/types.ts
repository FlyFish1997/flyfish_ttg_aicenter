/** 与 docs/接口契约.md 对齐的前端类型。 */

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface LoginView {
  token: string
  username: string
  expiresAt: string
}

export interface MeView {
  username: string
}

export interface ProviderView {
  providerId: string
  name: string
  providerType: string
  baseUrl: string
  modelName: string
  timeoutMs: number
  enabled: boolean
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
  name: string
  title: string | null
  description: string | null
  systemPrompt: string | null
  tags: string | null
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface PersonaInput {
  name: string
  title: string
  description: string
  systemPrompt: string
  tags: string
  enabled: boolean
}

export interface CallLogView {
  logId: string
  providerId: string | null
  providerName: string | null
  scene: string
  modelName: string | null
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
