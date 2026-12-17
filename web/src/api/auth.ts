import { request } from './http'

export interface User {
  id: string
  username: string
  email?: string
  displayName: string
  personalMessage?: string | null
  avatarUrl?: string | null
  createdAt: string
}

export interface AuthResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
  user: User
}

export interface RegisterInput {
  username: string
  email: string
  password: string
  displayName: string
}

/** Los campos que faltan no cambian. Un personalMessage vacío lo borra. */
export interface ProfileInput {
  displayName?: string
  personalMessage?: string
}

export const authApi = {
  register: (input: RegisterInput) =>
      request<AuthResponse>('/api/v1/auth/register', { method: 'POST', body: input }),

  login: (identifier: string, password: string) =>
      request<AuthResponse>('/api/v1/auth/login', {
        method: 'POST',
        body: { identifier, password },
      }),

  refresh: (refreshToken: string) =>
      request<AuthResponse>('/api/v1/auth/refresh', { method: 'POST', body: { refreshToken } }),

  logout: (refreshToken: string) =>
      request<void>('/api/v1/auth/logout', { method: 'POST', body: { refreshToken } }),

  me: (token: string) => request<User>('/api/v1/users/me', { token }),

  updateProfile: (token: string, input: ProfileInput) =>
      request<User>('/api/v1/users/me', { method: 'PATCH', body: input, token }),
}