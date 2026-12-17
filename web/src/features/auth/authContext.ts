import { createContext } from 'react'
import type { ProfileInput, RegisterInput, User } from '../../api/auth'

export interface AuthState {
  user: User | null
  /**
   * Solo indica que hay sesión. El token de acceso real lo gestiona api/session.ts y cambia cada
   * 15 minutos; si React lo guardara, cada renovación recrearía la conexión en tiempo real.
   */
  token: string | null
  /** true mientras se comprueba si la sesión guardada sigue siendo válida */
  loading: boolean
  login: (identifier: string, password: string) => Promise<void>
  register: (input: RegisterInput) => Promise<void>
  logout: () => void
  updateProfile: (input: ProfileInput) => Promise<void>
}

export const AuthContext = createContext<AuthState | null>(null)