import { request } from './http'
import type {
  ApiTokenCreatedView,
  ApiTokenView,
  CallLogView,
  DashboardOverview,
  LoginView,
  MeView,
  PageResult,
  PersonaInput,
  PersonaView,
  ProviderInput,
  ProviderView,
  TestResult,
  UserView,
  WorldviewInput,
  WorldviewView,
} from './types'

// ---------- 鉴权 ----------
export function login(username: string, password: string): Promise<LoginView> {
  return request<LoginView>('/api/auth/login', { method: 'POST', body: { username, password } })
}

export function logout(): Promise<null> {
  return request<null>('/api/auth/logout', { method: 'POST' })
}

export function me(): Promise<MeView> {
  return request<MeView>('/api/auth/me')
}

export function changePassword(oldPassword: string, newPassword: string): Promise<null> {
  return request<null>('/api/auth/change-password', { method: 'POST', body: { oldPassword, newPassword } })
}

export function listMyTokens(): Promise<ApiTokenView[]> {
  return request<ApiTokenView[]>('/api/auth/tokens')
}

export function createMyToken(name: string): Promise<ApiTokenCreatedView> {
  return request<ApiTokenCreatedView>('/api/auth/tokens', { method: 'POST', body: { name } })
}

export function revokeMyToken(tokenId: string): Promise<null> {
  return request<null>(`/api/auth/tokens/${tokenId}`, { method: 'DELETE' })
}

export function listUsers(): Promise<UserView[]> {
  return request<UserView[]>('/api/admin/users')
}

export function createUser(userId: string, displayName: string): Promise<UserView> {
  return request<UserView>('/api/admin/users', { method: 'POST', body: { userId, displayName } })
}

export function updateUserQuota(userId: string, callLimit: number | null, tokenLimit: number | null): Promise<UserView> {
  return request<UserView>(`/api/admin/users/${encodeURIComponent(userId)}/quota`, {
    method: 'PUT',
    body: { callLimit, tokenLimit },
  })
}

export function listWorldviews(query: ListQuery = {}): Promise<PageResult<WorldviewView>> {
  return request<PageResult<WorldviewView>>('/api/worldviews', { query: { ...query } })
}

export function getWorldview(worldviewId: string): Promise<WorldviewView> {
  return request<WorldviewView>(`/api/worldviews/${worldviewId}`)
}

export function createWorldview(input: WorldviewInput): Promise<WorldviewView> {
  return request<WorldviewView>('/api/worldviews', { method: 'POST', body: input })
}

export function updateWorldview(worldviewId: string, input: WorldviewInput): Promise<WorldviewView> {
  return request<WorldviewView>(`/api/worldviews/${worldviewId}`, { method: 'PUT', body: input })
}

export function deleteWorldview(worldviewId: string): Promise<null> {
  return request<null>(`/api/worldviews/${worldviewId}`, { method: 'DELETE' })
}

// ---------- 仪表盘 ----------
export function getOverview(): Promise<DashboardOverview> {
  return request<DashboardOverview>('/api/dashboard/overview')
}

// ---------- 模型服务 ----------
export interface ListQuery {
  keyword?: string
  page?: number
  size?: number
  worldviewId?: string
}

export function listProviders(query: ListQuery = {}): Promise<PageResult<ProviderView>> {
  return request<PageResult<ProviderView>>('/api/providers', { query: { ...query } })
}

export function createProvider(input: ProviderInput): Promise<ProviderView> {
  return request<ProviderView>('/api/providers', { method: 'POST', body: input })
}

export function updateProvider(providerId: string, input: ProviderInput): Promise<ProviderView> {
  return request<ProviderView>(`/api/providers/${providerId}`, { method: 'PUT', body: input })
}

export function deleteProvider(providerId: string): Promise<null> {
  return request<null>(`/api/providers/${providerId}`, { method: 'DELETE' })
}

export function testProvider(providerId: string): Promise<TestResult> {
  return request<TestResult>(`/api/providers/${providerId}/test`, { method: 'POST' })
}

// ---------- 人格库 ----------
export function listPersonas(query: ListQuery = {}): Promise<PageResult<PersonaView>> {
  const params: Record<string, string | number | boolean | null | undefined> = {
    keyword: query.keyword,
    page: query.page,
    size: query.size,
  }
  if (query.worldviewId) params.worldviewId = query.worldviewId
  return request<PageResult<PersonaView>>('/api/personas', { query: params })
}

export function getPersona(personaId: string): Promise<PersonaView> {
  return request<PersonaView>(`/api/personas/${personaId}`)
}

export function createPersona(input: PersonaInput): Promise<PersonaView> {
  return request<PersonaView>('/api/personas', { method: 'POST', body: input })
}

export function updatePersona(personaId: string, input: PersonaInput): Promise<PersonaView> {
  return request<PersonaView>(`/api/personas/${personaId}`, { method: 'PUT', body: input })
}

export function deletePersona(personaId: string): Promise<null> {
  return request<null>(`/api/personas/${personaId}`, { method: 'DELETE' })
}

// ---------- 调用日志 ----------
export interface CallLogQuery {
  page?: number
  size?: number
  success?: boolean | null
  scene?: string | null
  userId?: string | null
}

export function listCallLogs(query: CallLogQuery = {}): Promise<PageResult<CallLogView>> {
  const params: Record<string, string | number | boolean | null | undefined> = {
    page: query.page,
    size: query.size,
  }
  if (query.success === true || query.success === false) {
    params.success = query.success
  }
  if (query.scene) {
    params.scene = query.scene
  }
  if (query.userId && query.userId.trim()) {
    params.userId = query.userId.trim()
  }
  return request<PageResult<CallLogView>>('/api/call-logs', { query: params })
}
