import type { AuthSession, LoginResult } from './types';

// v3：从「本地假登录」换成真 JWT，旧缓存里没有 token，必须作废
const STORAGE_KEY = 'insurance-mall-auth-v3';

export function readSession(): AuthSession | null {
  try {
    const value = window.localStorage.getItem(STORAGE_KEY);
    return value ? (JSON.parse(value) as AuthSession) : null;
  } catch {
    window.localStorage.removeItem(STORAGE_KEY);
    return null;
  }
}

export function saveSession(session: AuthSession): void {
  window.localStorage.setItem(STORAGE_KEY, JSON.stringify(session));
}

export function clearSession(): void {
  window.localStorage.removeItem(STORAGE_KEY);
}

/**
 * 登录接口的原始返回 → 前端统一的会话结构。
 * 客户登录和运营登录共用，角色由后端返回，前端只用于决定入口。
 */
export function sessionOf(result: LoginResult): AuthSession {
  return {
    token: result.token,
    user: {
      id: result.user_id,
      username: result.username,
      email: '',
      displayName: null,
      role: result.role ?? 'customer',
    },
  };
}
