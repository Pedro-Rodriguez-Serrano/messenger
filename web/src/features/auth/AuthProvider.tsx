import { useCallback, useEffect, useState, type ReactNode } from 'react'
import {
  authApi,
  type AuthResponse,
  type ProfileInput,
  type RegisterInput,
  type User,
} from '../../api/auth'
import {
  clearSession,
  getAccessToken,
  getRefreshToken,
  onSessionExpired,
  saveSession,
} from '../../api/session'
import { AuthContext } from './authContext'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [token, setToken] = useState<string | null>(() => getAccessToken())
  const [loading, setLoading] = useState(() => getAccessToken() !== null)

  // Al arrancar: si hay sesión guardada, comprobar que sigue siendo válida (y renovarla si hace falta)
  useEffect(() => {
    const saved = getAccessToken()
    if (!saved) return
    authApi
        .me(saved)
        .then(setUser)
        .catch(() => setToken(null))
        .finally(() => setLoading(false))
  }, [])

  // Si la renovación falla de forma definitiva, session.ts ya borró la sesión: solo hay que avisar a React
  useEffect(
      () =>
          onSessionExpired(() => {
            setToken(null)
            setUser(null)
          }),
      [],
  )

  function startSession(res: AuthResponse) {
    saveSession({ accessToken: res.accessToken, refreshToken: res.refreshToken })
    setToken(res.accessToken)
    setUser(res.user)
  }

  async function login(identifier: string, password: string) {
    startSession(await authApi.login(identifier, password))
  }

  async function register(input: RegisterInput) {
    startSession(await authApi.register(input))
  }

  // useCallback: la función mantiene la misma identidad entre renders,
  // así los hooks que dependen de ella no se reejecutan sin parar
  const logout = useCallback(() => {
    const refreshToken = getRefreshToken()
    clearSession()
    setToken(null)
    setUser(null)
    // Se revoca también en el servidor, sin esperar la respuesta
    if (refreshToken) void authApi.logout(refreshToken).catch(() => undefined)
  }, [])

  const updateProfile = useCallback(async (input: ProfileInput) => {
    const current = getAccessToken()
    if (!current) return
    setUser(await authApi.updateProfile(current, input))
  }, [])

  return (
      <AuthContext.Provider value={{ user, token, loading, login, register, logout, updateProfile }}>
        {children}
      </AuthContext.Provider>
  )
}