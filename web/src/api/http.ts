export const BASE_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080'

/** Error en formato Problem Details (RFC 9457), como define el contrato. */
export interface Problem {
  type?: string
  title: string
  status: number
  detail?: string
  errors?: { field: string; message: string }[]
}

export class ApiError extends Error {
  status: number
  problem: Problem | null

  constructor(status: number, problem: Problem | null) {
    super(problem?.detail ?? problem?.title ?? `Error ${status}`)
    this.status = status
    this.problem = problem
  }
}

/**
 * Ganchos que registra session.ts. Así http.ts no importa session.ts y se evita un ciclo de imports.
 */
interface AuthHooks {
  /** Token de acceso vigente, o null si no hay sesión. */
  currentToken: () => string | null
  /** Renueva la sesión. Recibe el token que acaba de fallar y devuelve el nuevo, o null si no se pudo. */
  refresh: (failedToken: string) => Promise<string | null>
}

let authHooks: AuthHooks | null = null

export function configureAuth(hooks: AuthHooks) {
  authHooks = hooks
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  token?: string
}

function send(path: string, options: RequestOptions, bearer: string | undefined): Promise<Response> {
  const headers: Record<string, string> = {}
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (bearer) headers['Authorization'] = `Bearer ${bearer}`

  return fetch(`${BASE_URL}${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  })
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  // Pasar "token" significa "petición autenticada". El valor vigente lo decide session.ts, porque el
  // token de acceso se renueva solo y el que conserva React puede estar caducado.
  const authenticated = Boolean(options.token)
  const bearer = authenticated ? (authHooks?.currentToken() ?? options.token) : undefined

  let response = await send(path, options, bearer)

  // Token caducado: se renueva la sesión y se repite la petición una sola vez
  if (response.status === 401 && authenticated && authHooks && bearer) {
    const fresh = await authHooks.refresh(bearer)
    if (fresh) response = await send(path, options, fresh)
  }

  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}