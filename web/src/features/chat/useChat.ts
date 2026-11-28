import { useCallback, useEffect, useMemo, useState } from 'react'
import { conversationsApi, type Message } from '../../api/conversations'
import { ApiError } from '../../api/http'
import { useAuth } from '../auth/useAuth'

const POLL_MS = 3_000
const PAGE_SIZE = 30

/** Mensaje que el usuario ha escrito pero el servidor aún no ha confirmado. */
export interface PendingMessage {
  clientId: string
  content: string
  status: 'sending' | 'failed'
  createdAt: string
}

/** Mezcla mensajes por id (sin duplicar) y los ordena por seq. */
function merge(current: Message[], incoming: Message[]): Message[] {
  const byId = new Map(current.map((m) => [m.id, m]))
  incoming.forEach((m) => byId.set(m.id, m))
  return [...byId.values()].sort((a, b) => a.seq - b.seq)
}

export function useChat(conversationId: string) {
  const { token, logout } = useAuth()
  const [messages, setMessages] = useState<Message[]>([])
  const [pending, setPending] = useState<PendingMessage[]>([])
  const [olderCursor, setOlderCursor] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const handleError = useCallback(
    (e: unknown): string => {
      if (e instanceof ApiError) {
        if (e.status === 401) logout()
        return e.message
      }
      return 'No se pudo conectar con el servidor'
    },
    [logout],
  )

  // Carga inicial + sondeo de mensajes nuevos
  useEffect(() => {
    if (!token) return
    const t = token
    let cancelled = false

    async function load(initial: boolean) {
      try {
        const page = await conversationsApi.listMessages(t, conversationId, { limit: PAGE_SIZE })
        if (cancelled) return
        setMessages((prev) => merge(prev, page.items))
        if (initial) setOlderCursor(page.nextCursor)
        setError(null)
      } catch (e) {
        if (!cancelled) setError(handleError(e))
      } finally {
        if (initial && !cancelled) setLoading(false)
      }
    }

    void load(true)
    const id = setInterval(() => void load(false), POLL_MS)
    return () => {
      cancelled = true
      clearInterval(id)
    }
  }, [token, conversationId, handleError])

  async function loadOlder() {
    if (!token || olderCursor === null) return
    try {
      const page = await conversationsApi.listMessages(token, conversationId, {
        before: olderCursor,
        limit: PAGE_SIZE,
      })
      setMessages((prev) => merge(prev, page.items))
      setOlderCursor(page.nextCursor)
    } catch (e) {
      setError(handleError(e))
    }
  }

  /** Envía un mensaje. Con el mismo clientId, un reintento nunca duplica. */
  const deliver = useCallback(
    async (clientId: string, content: string) => {
      if (!token) return
      setPending((p) => p.map((x) => (x.clientId === clientId ? { ...x, status: 'sending' } : x)))
      try {
        const sent = await conversationsApi.sendMessage(token, conversationId, clientId, content)
        setMessages((prev) => merge(prev, [sent]))
        setPending((p) => p.filter((x) => x.clientId !== clientId))
      } catch (e) {
        handleError(e)
        setPending((p) => p.map((x) => (x.clientId === clientId ? { ...x, status: 'failed' } : x)))
      }
    },
    [token, conversationId, handleError],
  )

  function send(content: string) {
    const clientId = crypto.randomUUID()
    setPending((p) => [
      ...p,
      { clientId, content, status: 'sending', createdAt: new Date().toISOString() },
    ])
    void deliver(clientId, content)
  }

  function retry(clientId: string) {
    const msg = pending.find((p) => p.clientId === clientId)
    if (msg) void deliver(clientId, msg.content) // mismo clientId: sin duplicados
  }

  function discard(clientId: string) {
    setPending((p) => p.filter((x) => x.clientId !== clientId))
  }

  // Un pendiente que ya aparece entre los mensajes del servidor no se muestra dos veces
  const visiblePending = useMemo(
    () => pending.filter((p) => !messages.some((m) => m.clientId === p.clientId)),
    [pending, messages],
  )

  return {
    messages,
    pending: visiblePending,
    hasOlder: olderCursor !== null,
    loading,
    error,
    send,
    retry,
    discard,
    loadOlder,
  }
}