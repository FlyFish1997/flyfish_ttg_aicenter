import { reactive } from 'vue'
import { clearSession, getStoredRole, getStoredUserId, getStoredUsername, getStoredDisplayName, getToken, saveSession } from '../api/http'

/**
 * 管理端会话状态。角色与用户信息随登录响应保存到 localStorage。
 */
export const authState = reactive({
  username: getStoredUsername(),
  userId: getStoredUserId(),
  displayName: getStoredDisplayName() || getStoredUsername(),
  role: getStoredRole(),
})

export function isLoggedIn(): boolean {
  return getToken() !== ''
}

export function isSuperAdmin(): boolean {
  return authState.role === 'SUPER_ADMIN'
}

export function signIn(token: string, user: { userId: string; username: string; displayName: string; role: string }): void {
  saveSession(token, user)
  authState.username = user.username
  authState.userId = user.userId
  authState.displayName = user.displayName
  authState.role = user.role
}

export function signOutLocal(): void {
  clearSession()
  authState.username = ''
  authState.userId = ''
  authState.displayName = ''
  authState.role = ''
}
