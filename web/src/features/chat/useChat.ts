import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { conversationsApi, type Message } from '../../api/conversations'
import { ApiError } from '../../api/http'
import { RealtimeError } from '../../api/realtime'
import { useAuth } from '../auth/useAuth'
import { useRealtime } from '../realtime/useRealtime'

const POLL_MS = 3_000
const PAGE_SIZE = 30
const MAX_SYNC_PAGES = 20
const READ_DELAY_MS = 300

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
  const { token, user, logout } = useAuth()
  const userId = user?.id
  const { client, state } = useRealtime()
  const connected = state === 'open'

  const [messages, setMessages] = useState<Message[]>([])
  const [pending, setPending] = useState<PendingMessage[]>([])
  const [olderCursor, setOlderCursor] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  // Mayor seq conocido: sirve para pedir "lo que me falta" y detectar huecos
  const lastSeqRef = useRef(0)
  useEffect(() => {
    lastSeqRef.current = messages.length > 0 ? messages[messages.length - 1].seq : 0
  }, [messages])

  // Mayor seq que ya confirmé como leído en esta sesión del chat
  const readSentRef = useRef(0)

  const handleError = useCallback(
      (e: unknown): string => {
        if (e instanceof RealtimeError) return e.message
        if (e instanceof ApiError) {
          if (e.status === 401) logout()
          return e.message
        }
        return 'No se pudo conectar con el servidor'
      },
      [logout],
  )

  /** Trae por REST la página más reciente y la mezcla con lo que ya hay. */
  const loadLatest = useCallback(async () => {
    if (!token) return null
    const page = await conversationsApi.listMessages(token, conversationId, { limit: PAGE_SIZE })
    setMessages((prev) => merge(prev, page.items))
    return page
  }, [token, conversationId])

  /** Recupera lo perdido: por WebSocket si ya hay referencia, por REST si no la hay. */
  const syncNow = useCallback(async () => {
    if (!client) return
    const after = lastSeqRef.current
    if (after === 0) {
      await loadLatest() // sin referencia previa equivale a la carga inicial
      return
    }
    let cursor = after
    for (let i = 0; i < MAX_SYNC_PAGES; i++) {
      const [result] = await client.sync([{ conversationId, afterSeq: cursor }])
      if (!result || result.messages.length === 0) return
      setMessages((prev) => merge(prev, result.messages))
      cursor = result.messages[result.messages.length - 1].seq
      if (!result.hasMore) return
    }
  }, [client, conversationId, loadLatest])

  // Carga inicial
  useEffect(() => {
    let cancelled = false
    loadLatest()
        .then((page) => {
          if (cancelled || !page) return
          setOlderCursor(page.nextCursor)
          setError(null)
        })
        .catch((e) => {
          if (!cancelled) setError(handleError(e))
        })
        .finally(() => {
          if (!cancelled) setLoading(false)
        })
    return () => {
      cancelled = true
    }
  }, [loadLatest, handleError])

  // Sondeo de respaldo: solo mientras no hay conexión en tiempo real
  useEffect(() => {
    if (connected) return
    const id = setInterval(() => {
      loadLatest()
          .then(() => setError(null))
          .catch((e) => setError(handleError(e)))
    }, POLL_MS)
    return () => clearInterval(id)
  }, [connected, loadLatest, handleError])

  // Al abrir o reabrir la conexión, recuperar lo que pasó mientras no estábamos
  useEffect(() => {
    if (connected && !loading) void syncNow().catch(() => undefined)
  }, [connected, loading, syncNow])

  // Mensajes en vivo
  useEffect(() => {
    if (!client) return
    return client.onMessage((m) => {
      if (m.conversationId !== conversationId) return
      const last = lastSeqRef.current
      setMessages((prev) => merge(prev, [m]))
      // Si el seq salta, nos hemos perdido alguno: pedirlo
      if (last > 0 && m.seq > last + 1) void syncNow().catch(() => undefined)
    })
  }, [client, conversationId, syncNow])

  /**
   * Marca la conversación como leída hasta seq. Es de mejor esfuerzo y no molesta con errores:
   * si falla, se reintenta cuando llegue el siguiente mensaje.
   */
  const markReadUpTo = useCallback(
      async (seq: number) => {
        if (!token) return
        try {
          if (client && connected) {
            try {
              //await client.markRead(conversationId, seq) //todo
            } catch (e) {
              // Un rechazo del servidor es definitivo; un fallo de transporte se reintenta por REST
              if (e instanceof RealtimeError && e.code !== 'TRANSPORT') throw e
              await conversationsApi.markRead(token, conversationId, seq)
            }
          } else {
            await conversationsApi.markRead(token, conversationId, seq)
          }
          readSentRef.current = Math.max(readSentRef.current, seq)
        } catch (e) {
          if (e instanceof ApiError && e.status === 401) logout()
        }
      },
      [token, client, connected, conversationId, logout],
  )

  // Marcar como leído: hay mensajes de otros sin leer y la pestaña está visible
  useEffect(() => {
    if (loading || !userId || messages.length === 0) return
    const last = messages[messages.length - 1].seq
    const hasUnread = messages.some((m) => m.senderId !== userId && m.seq > readSentRef.current)
    if (!hasUnread) return

    const flush = () => {
      if (document.visibilityState === 'visible') void markReadUpTo(last)
    }
    const timer = setTimeout(flush, READ_DELAY_MS) // agrupa ráfagas de mensajes
    // Si la pestaña estaba oculta, se marca en cuanto vuelve a verse
    const onVisibility = () => {
      clearTimeout(timer)
      flush()
    }
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVisibility)
    }
  }, [messages, loading, userId, markReadUpTo])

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

  /**
   * Envía un mensaje. Con conexión, por WebSocket; sin ella, o si falla el transporte, por REST.
   * El clientId es el mismo en ambos casos, así que nunca se duplica.
   */
  const deliver = useCallback(
      async (clientId: string, content: string) => {
        if (!token) return
        setPending((p) => p.map((x) => (x.clientId === clientId ? { ...x, status: 'sending' } : x)))
        try {
          let sent: Message | null = null
          if (client && connected) {
            try {
              sent = (await client.sendMessage(conversationId, clientId, content)).message
            } catch (e) {
              // Un rechazo del servidor es definitivo; un fallo de transporte se reintenta por REST
              if (e instanceof RealtimeError && e.code !== 'TRANSPORT') throw e
            }
          }
          sent ??= await conversationsApi.sendMessage(token, conversationId, clientId, content)
          setMessages((prev) => merge(prev, [sent]))
          setPending((p) => p.filter((x) => x.clientId !== clientId))
          setError(null)
        } catch (e) {
          setError(handleError(e))
          setPending((p) => p.map((x) => (x.clientId === clientId ? { ...x, status: 'failed' } : x)))
        }
      },
      [token, client, connected, conversationId, handleError],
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
    connected,
    loading,
    error,
    send,
    retry,
    discard,
    loadOlder,
  }
}