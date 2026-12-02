import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { RealtimeError, type ChosenStatus, type VisibleStatus } from '../../api/realtime'
import { useAuth } from '../auth/useAuth'
import { useRealtime } from '../realtime/useRealtime'
import { PresenceContext, type PresenceValue } from './presenceContext'

const CHOSEN: string[] = ['online', 'busy', 'away', 'invisible']
const NOBODY: Record<string, VisibleStatus> = {}

function isChosen(value: string): value is ChosenStatus {
    return CHOSEN.includes(value)
}

/** Mantiene mi estado y el de mis amigos a partir de los eventos del servidor. */
export function PresenceProvider({ children }: { children: ReactNode }) {
    const { user } = useAuth()
    const me = user?.id
    const { client, state } = useRealtime()
    const connected = state === 'open'

    const [own, setOwn] = useState<ChosenStatus>('online')
    // Solo los amigos no desconectados: el que no aparece, está desconectado
    const [known, setKnown] = useState<Record<string, VisibleStatus>>({})

    useEffect(() => {
        if (!client) return

        // Una conexión nueva empieza sin datos: el servidor manda enseguida la foto completa
        const offOpen = client.onOpen(() => setKnown({}))

        const offSnapshot = client.onSnapshot((snapshot) => {
            setOwn(snapshot.own)
            setKnown(Object.fromEntries(snapshot.presences.map((p) => [p.userId, p.status])))
        })

        const offPresence = client.onPresence((event) => {
            // Para mí, llega lo que elegí (puede ser 'invisible')
            if (event.userId === me) {
                if (isChosen(event.status)) setOwn(event.status)
                return
            }
            const status = event.status
            if (status === 'invisible') return // solo se envía a uno mismo
            setKnown((prev) => {
                const next = { ...prev }
                if (status === 'offline') delete next[event.userId]
                else next[event.userId] = status
                return next
            })
        })

        return () => {
            offOpen()
            offSnapshot()
            offPresence()
        }
    }, [client, me])

    // Sin conexión no sabemos el estado de nadie: se ve a todos desconectados
    const friends = connected ? known : NOBODY

    const statusOf = useCallback(
        (userId: string): VisibleStatus => friends[userId] ?? 'offline',
        [friends],
    )

    const setStatus = useCallback(
        async (status: ChosenStatus): Promise<string | null> => {
            if (!client) return 'Sin conexión en tiempo real'
            try {
                setOwn(await client.setStatus(status))
                return null
            } catch (e) {
                return e instanceof RealtimeError ? e.message : 'No se pudo cambiar el estado'
            }
        },
        [client],
    )

    const refresh = useCallback(() => {
        void client?.syncPresence().catch(() => undefined) // sin conexión, ya llegará la foto al abrir
    }, [client])

    const value = useMemo<PresenceValue>(
        () => ({ own, connected, statusOf, setStatus, refresh }),
        [own, connected, statusOf, setStatus, refresh],
    )

    return <PresenceContext.Provider value={value}>{children}</PresenceContext.Provider>
}