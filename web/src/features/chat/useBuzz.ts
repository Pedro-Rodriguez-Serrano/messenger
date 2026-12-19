import { useCallback, useEffect, useRef, useState } from 'react'
import { RealtimeError } from '../../api/realtime'
import { useAuth } from '../auth/useAuth'
import { useRealtime } from '../realtime/useRealtime'
import { playBuzzSound } from './buzzSound'

const COOLDOWN_SECONDS = 10
const SHAKE_MS = 1_200

/** Línea local ("X te ha enviado un zumbido"): no se guarda y se pierde al recargar. */
export interface BuzzNote {
    id: string
    userId: string
    /** seq del último mensaje conocido cuando ocurrió; la línea se pinta justo después */
    afterSeq: number
}

/** Zumbidos de una conversación: recibirlos, enviarlos y el enfriamiento de 10 s. */
export function useBuzz(conversationId: string, lastSeq: number) {
    const { user } = useAuth()
    const { client, state } = useRealtime()
    const connected = state === 'open'

    const [shaking, setShaking] = useState(false)
    const [notes, setNotes] = useState<BuzzNote[]>([])
    const [secondsLeft, setSecondsLeft] = useState(0)
    const [error, setError] = useState<string | null>(null)

    const lastSeqRef = useRef(lastSeq)
    useEffect(() => {
        lastSeqRef.current = lastSeq
    }, [lastSeq])

    const shakeTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
    useEffect(() => () => clearTimeout(shakeTimer.current), [])

    const shake = useCallback(() => {
        setShaking(true)
        clearTimeout(shakeTimer.current)
        shakeTimer.current = setTimeout(() => setShaking(false), SHAKE_MS)
    }, [])

    const addNote = useCallback((userId: string) => {
        setNotes((prev) => [...prev, { id: crypto.randomUUID(), userId, afterSeq: lastSeqRef.current }])
    }, [])

    // Zumbidos recibidos
    useEffect(() => {
        if (!client) return
        return client.onBuzz((event) => {
            if (event.conversationId !== conversationId) return
            addNote(event.userId)
            shake()
            void playBuzzSound()
        })
    }, [client, conversationId, addNote, shake])

    // Cuenta atrás del enfriamiento
    useEffect(() => {
        if (secondsLeft <= 0) return
        const timer = setTimeout(() => setSecondsLeft((s) => s - 1), 1_000)
        return () => clearTimeout(timer)
    }, [secondsLeft])

    const send = useCallback(async () => {
        if (!client || !user) return
        setError(null)
        try {
            await client.sendBuzz(conversationId)
            addNote(user.id) // quien lo envía también ve la línea y sacude su ventana
            shake()
            void playBuzzSound()
            setSecondsLeft(COOLDOWN_SECONDS)
        } catch (e) {
            setError(e instanceof RealtimeError ? e.message : 'No se pudo enviar el zumbido')
            // El servidor recuerda el último zumbido aunque hayas cambiado de chat: espera igual
            if (e instanceof RealtimeError && e.code === 'RATE_LIMITED') setSecondsLeft(COOLDOWN_SECONDS)
        }
    }, [client, user, conversationId, addNote, shake])

    return { shaking, notes, error, canSend: connected && secondsLeft === 0, secondsLeft, send }
}