import { useCallback, useEffect, useRef } from 'react'
import { useRealtime } from '../realtime/useRealtime'

const START_EVERY_MS = 3_000
const IDLE_STOP_MS = 4_000

/**
 * Avisa de que el usuario escribe: un typing.start como mucho cada 3 s mientras teclea,
 * y un typing.stop al vaciar el campo, enviar, quedarse quieto 4 s o salir del chat.
 */
export function useTypingNotifier(conversationId: string) {
    const { client, state } = useRealtime()
    const connected = state === 'open'
    const lastStartRef = useRef(0)
    const activeRef = useRef(false)
    const idleTimerRef = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

    /** Avisa de que he dejado de escribir (si había avisado de que escribía). */
    const stop = useCallback(() => {
        clearTimeout(idleTimerRef.current)
        if (activeRef.current) client?.typingStop(conversationId)
        activeRef.current = false
        lastStartRef.current = 0
    }, [client, conversationId])

    /** Llamar con el texto del campo cada vez que cambia. */
    const typed = useCallback(
        (text: string) => {
            if (!client || !connected) return
            if (text.trim() === '') {
                stop()
                return
            }
            const now = Date.now()
            if (now - lastStartRef.current >= START_EVERY_MS) {
                client.typingStart(conversationId)
                lastStartRef.current = now
            }
            activeRef.current = true
            clearTimeout(idleTimerRef.current)
            idleTimerRef.current = setTimeout(stop, IDLE_STOP_MS)
        },
        [client, connected, conversationId, stop],
    )

    // Al salir del chat o cambiar de conversación, avisa de que he parado
    useEffect(() => stop, [stop])

    return { typed, stop }
}