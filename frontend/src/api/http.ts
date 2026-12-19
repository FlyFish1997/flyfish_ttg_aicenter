/**
 * 轻量 fetch 封装：统一解包 ApiResponse、附带 Bearer 令牌、处理 401。
 */

const TOKEN_KEY = 'aicenter_token'
const USER_KEY = 'aicenter_user'
const ROLE_KEY = 'aicenter_role'
const USERID_KEY = 'aicenter_userid'
const DISPLAY_KEY = 'aicenter_displayname'

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

export class ApiError extends Error {
  code: number
  status: number

  constructor(message: string, code: number, status: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

export function getToken(): string {
  return localStorage.getItem(TOKEN_KEY) ?? ''
}

export function getStoredUsername(): string {
  return localStorage.getItem(USER_KEY) ?? ''
}

export function getStoredRole(): string {
  return localStorage.getItem(ROLE_KEY) ?? ''
}

export function getStoredUserId(): string {
  return localStorage.getItem(USERID_KEY) ?? ''
}

export function getStoredDisplayName(): string {
  return localStorage.getItem(DISPLAY_KEY) ?? ''
}

export function saveSession(token: string, user: { userId: string; username: string; displayName: string; role: string }): void {
  localStorage.setItem(TOKEN_KEY, token)
  localStorage.setItem(USER_KEY, user.username)
  localStorage.setItem(ROLE_KEY, user.role)
  localStorage.setItem(USERID_KEY, user.userId)
  localStorage.setItem(DISPLAY_KEY, user.displayName)
}

export function clearSession(): void {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  localStorage.removeItem(ROLE_KEY)
  localStorage.removeItem(USERID_KEY)
  localStorage.removeItem(DISPLAY_KEY)
}

type QueryValue = string | number | boolean | null | undefined

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  query?: Record<string, QueryValue>
}

function buildUrl(path: string, query?: Record<string, QueryValue>): string {
  if (!query) return path
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== null && value !== undefined && value !== '') params.set(key, String(value))
  }
  const text = params.toString()
  return text ? `${path}?${text}` : path
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`

  let response: Response
  try {
    response = await fetch(buildUrl(path, options.query), {
      method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    })
  } catch {
    throw new ApiError('无法连接 AI 中心服务，请确认后端已启动。', -1, 0)
  }

  let payload: ApiEnvelope<T> | null = null
  try {
    payload = (await response.json()) as ApiEnvelope<T>
  } catch {
    payload = null
  }

  if (response.status === 401 && !path.startsWith('/api/auth/login')) {
    clearSession()
    if (window.location.pathname !== '/login') window.location.assign('/login?expired=1')
  }

  if (!response.ok || !payload || payload.code !== 0) {
    const message = payload?.message || `请求失败（HTTP ${response.status}）`
    throw new ApiError(message, payload?.code ?? -1, response.status)
  }
  return payload.data
}
