import { useState } from 'react'
import { ChatWindow } from '../chat/ChatWindow'
import { ConversationList } from '../chat/ConversationList'
import { useConversations } from '../chat/useConversations'
import { ContactsPanel } from '../contacts/ContactsPanel'
import { useAuth } from '../auth/useAuth'
import { StatusSelector } from '../presence/StatusSelector'
import { useRealtime } from '../realtime/useRealtime'
import { ProfileEditor } from '../profile/ProfileEditor'

export function HomePage() {
  const { user, logout } = useAuth()
  const { state } = useRealtime()
  const { conversations, error, openDirect } = useConversations()
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [chatError, setChatError] = useState<string | null>(null)

  async function chatWith(userId: string) {
    const result = await openDirect(userId)
    if ('error' in result) {
      setChatError(result.error)
    } else {
      setChatError(null)
      setSelectedId(result.conversation.id)
    }
  }

  const selected = conversations.find((c) => c.id === selectedId)

  return (
      <div>
        <header>
          <h1>Hola, {user?.displayName}</h1>
          <ProfileEditor />
          <StatusSelector />
          <p>Tiempo real: {state === 'open' ? 'conectado' : 'reconectando…'}</p>
          <button onClick={logout}>Cerrar sesión</button>
        </header>

        {error && <p role="alert">{error}</p>}
        {chatError && <p role="alert">{chatError}</p>}

        <div style={{ display: 'grid', gridTemplateColumns: '340px 1fr', gap: 24 }}>
          <div>
            <ContactsPanel onChat={chatWith} />
            <ConversationList
                conversations={conversations}
                selectedId={selectedId}
                onSelect={setSelectedId}
            />
          </div>
          <div>
            {selected ? (
                <ChatWindow key={selected.id} conversation={selected} />
            ) : (
                <p>Elige una conversación o pulsa "Chatear" en un amigo.</p>
            )}
          </div>
        </div>
      </div>
  )
}