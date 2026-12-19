import { request } from './http'
import type {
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

// ---------- 仪表盘 ----------
export function getOverview(): Promise<DashboardOverview> {
  return request<DashboardOverview>('/api/dashboard/overview')
}

// ---------- 模型服务 ----------
export interface ListQuery {
  keyword?: string
  page?: number
  size?: number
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
  return request<PageResult<PersonaView>>('/api/personas', { query: { ...query } })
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
}

export function listCallLogs(query: CallLogQuery = {}): Promise<PageResult<CallLogView>> {
  const params: Record<string, string | number | boolean | null | undefined> = {
    page: query.page,
    size: query.size,
  }
  if (query.success === true || query.success === false) {
    params.success = query.success
  }
  return request<PageResult<CallLogView>>('/api/call-logs', { query: params })
}
