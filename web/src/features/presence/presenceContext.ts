import { createContext } from 'react'
import type { ChosenStatus, VisibleStatus } from '../../api/realtime'

export interface PresenceValue {
    /** El estado que yo elegí */
    own: ChosenStatus
    /** true si hay conexión en tiempo real; sin ella, los estados no se conocen */
    connected: boolean
    /** Estado visible de un amigo. 'offline' si no aparece en la última foto. */
    statusOf: (userId: string) => VisibleStatus
    /** Cambia mi estado. Devuelve null si fue bien, o el mensaje de error. */
    setStatus: (status: ChosenStatus) => Promise<string | null>
    /** Pide una foto nueva del estado de mis amigos (por ejemplo, tras aceptar una amistad). */
    refresh: () => void
}

export const PresenceContext = createContext<PresenceValue>({
    own: 'online',
    connected: false,
    statusOf: () => 'offline',
    setStatus: async () => 'Sin conexión en tiempo real',
    refresh: () => {},
})