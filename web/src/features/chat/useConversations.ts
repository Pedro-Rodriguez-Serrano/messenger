import { useCallback, useEffect, useRef, useState } from 'react'
import { conversationsApi, type Conversation } from '../../api/conversations'
import { ApiError } from '../../api/http'
import { useAuth } from '../auth/useAuth'
import { useRealtime } from '../realtime/useRealtime'

// Sigue sondeando mientras no exista el evento conversation.new
const REFRESH_MS = 5_000

export function useConversations() {
  const { token, logout } = useAuth()
  const { client } = useRealtime()
  const [conversations, setConversations] = useState<Conversation[]>([])
  const [error, setError] = useState<string | null>(null)

  const knownIds = useRef<Set<string>>(new Set())
  useEffect(() => {
    knownIds.current = new Set(conversations.map((c) => c.id))
  }, [conversations])

  const refresh = useCallback(async () => {
    if (!token) return
    try {
      setConversations(await conversationsApi.list(token))
      setError(null)
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) logout()
      else setError('No se pudieron cargar las conversaciones')
    }
  }, [token, logout])

  useEffect(() => {
    void refresh()
    const id = setInterval(() => void refresh(), REFRESH_MS)
    return () => clearInterval(id)
  }, [refresh])

  // En vivo: refrescar al (re)conectar y mantener al día el último mensaje de cada chat
  useEffect(() => {
    if (!client) return
    const offOpen = client.onOpen(() => void refresh())
    const offMessage = client.onMessage((m) => {
      if (!knownIds.current.has(m.conversationId)) {
        void refresh() // conversación que aún no conocemos
        return
      }
      setConversations((prev) => {
        const index = prev.findIndex((c) => c.id === m.conversationId)
        if (index === -1) return prev
        const updated = { ...prev[index], lastMessage: m }
        return [updated, ...prev.filter((_, i) => i !== index)] // la más reciente, arriba
      })
    })
    return () => {
      offOpen()
      offMessage()
    }
  }, [client, refresh])

  /** Abre (o recupera) el chat con un amigo. Devuelve la conversación o un mensaje de error. */
  async function openDirect(
    userId: string,
  ): Promise<{ conversation: Conversation } | { error: string }> {
    if (!token) return { error: 'No hay sesión' }
    try {
      const conversation = await conversationsApi.openDirect(token, userId)
      setConversations((prev) =>
        prev.some((c) => c.id === conversation.id) ? prev : [conversation, ...prev],
      )
      return { conversation }
    } catch (e) {
      if (e instanceof ApiError) {
        if (e.status === 401) logout()
        return { error: e.message }
      }
      return { error: 'No se pudo conectar con el servidor' }
    }
  }

  return { conversations, error, openDirect }
}