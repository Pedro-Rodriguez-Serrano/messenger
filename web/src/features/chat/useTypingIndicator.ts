import { useEffect, useRef, useState } from 'react'
import { useRealtime } from '../realtime/useRealtime'

const EXPIRE_MS = 5_000

/**
 * Ids de quienes están escribiendo en esta conversación.
 * Cada aviso se apaga solo a los 5 s, o al llegar un mensaje suyo.
 */
export function useTypingIndicator(conversationId: string): string[] {
    const { client } = useRealtime()
    const [typingIds, setTypingIds] = useState<string[]>([])
    const timers = useRef<Map<string, ReturnType<typeof setTimeout>>>(new Map())

    useEffect(() => {
        if (!client) return
        const timerMap = timers.current

        const remove = (userId: string) => {
            clearTimeout(timerMap.get(userId))
            timerMap.delete(userId)
            setTypingIds((prev) => prev.filter((id) => id !== userId))
        }

        const offTyping = client.onTyping((event) => {
            if (event.conversationId !== conversationId) return
            if (!event.active) {
                remove(event.userId)
                return
            }
            // Cada typing renueva el plazo de 5 s
            clearTimeout(timerMap.get(event.userId))
            timerMap.set(event.userId, setTimeout(() => remove(event.userId), EXPIRE_MS))
            setTypingIds((prev) => (prev.includes(event.userId) ? prev : [...prev, event.userId]))
        })

        // Si llega un mensaje suyo, ya no está escribiendo
        const offMessage = client.onMessage((m) => {
            if (m.conversationId === conversationId && m.senderId) remove(m.senderId)
        })

        return () => {
            offTyping()
            offMessage()
            timerMap.forEach((timer) => clearTimeout(timer))
            timerMap.clear()
        }
    }, [client, conversationId])

    return typingIds
}