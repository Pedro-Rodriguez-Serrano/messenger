import { authApi } from './auth'
import { ApiError, configureAuth } from './http'

const STORAGE_KEY = 'messenger.session'
const LOCK_NAME = 'messenger-refresh'

interface StoredSession {
    accessToken: string
    refreshToken: string
}

// La clave antigua guardaba solo el token de acceso. Se borra: quien la tenga vuelve a iniciar sesión.
localStorage.removeItem('messenger.token')

/** Una renovación en curso en esta pestaña: todas las peticiones que fallan comparten la misma. */
let inFlight: Promise<string | null> | null = null
const expiredListeners = new Set<() => void>()

function read(): StoredSession | null {
    try {
        const raw = localStorage.getItem(STORAGE_KEY)
        if (!raw) return null
        const parsed = JSON.parse(raw) as Partial<StoredSession>
        return parsed.accessToken && parsed.refreshToken
            ? { accessToken: parsed.accessToken, refreshToken: parsed.refreshToken }
            : null
    } catch {
        return null
    }
}

export function saveSession(tokens: StoredSession) {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(tokens))
}

export function clearSession() {
    localStorage.removeItem(STORAGE_KEY)
}

export const getAccessToken = (): string | null => read()?.accessToken ?? null
export const getRefreshToken = (): string | null => read()?.refreshToken ?? null

/** Avisa cuando la sesión caduca de forma definitiva (el servidor rechazó el token de refresco). */
export function onSessionExpired(listener: () => void): () => void {
    expiredListeners.add(listener)
    return () => {
        expiredListeners.delete(listener)
    }
}

async function refreshOnce(failedToken: string): Promise<string | null> {
    const run = async (): Promise<string | null> => {
        const current = read()
        if (!current) return null
        // Otra pestaña (o una petición anterior) ya renovó mientras esperábamos el cerrojo: se reutiliza
        if (current.accessToken !== failedToken) return current.accessToken

        try {
            const res = await authApi.refresh(current.refreshToken)
            saveSession({ accessToken: res.accessToken, refreshToken: res.refreshToken })
            return res.accessToken
        } catch (e) {
            if (e instanceof ApiError && (e.status === 401 || e.status === 400)) {
                // El servidor rechaza la sesión: caducó, se revocó o se detectó una reutilización
                clearSession()
                expiredListeners.forEach((listener) => listener())
                return null
            }
            throw e // sin red u otro fallo: la sesión sigue en pie, solo no se pudo renovar ahora
        }
    }
    // El cerrojo entre pestañas evita que dos refresquen a la vez (la segunda parecería un robo)
    return navigator.locks ? navigator.locks.request(LOCK_NAME, run) : run()
}

function refresh(failedToken: string): Promise<string | null> {
    inFlight ??= refreshOnce(failedToken).finally(() => {
        inFlight = null
    })
    return inFlight
}

// Se registra al cargar este módulo; AuthProvider lo importa antes de hacer ninguna petición
configureAuth({ currentToken: getAccessToken, refresh })