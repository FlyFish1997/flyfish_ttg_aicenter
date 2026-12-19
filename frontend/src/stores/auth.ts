import { reactive } from 'vue'
import { clearSession, getStoredUsername, getToken, saveSession } from '../api/http'

/**
 * 管理端会话的轻量状态。令牌与用户名存 localStorage；接口失效统一由 http.ts 清空。
 */
export const authState = reactive({
  username: getStoredUsername(),
})

export function isLoggedIn(): boolean {
  return getToken() !== ''
}

export function signIn(token: string, username: string): void {
  saveSession(token, username)
  authState.username = username
}

export function signOutLocal(): void {
  clearSession()
  authState.username = ''
}
