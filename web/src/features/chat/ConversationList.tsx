import type { Conversation } from '../../api/conversations'
import { useAuth } from '../auth/useAuth'
import { StatusDot } from '../presence/StatusDot'
import { usePresence } from '../presence/usePresence'

interface Props {
    conversations: Conversation[]
    selectedId: string | null
    onSelect: (id: string) => void
}

export function ConversationList({ conversations, selectedId, onSelect }: Props) {
    const { user } = useAuth()
    const { statusOf } = usePresence()

    return (
        <section>
            <h2>Conversaciones ({conversations.length})</h2>
            {conversations.length === 0 && <p>Abre un chat desde tu lista de amigos.</p>}
            <ul>
                {conversations.map((c) => {
                    const others = c.participants.filter((p) => p.id !== user?.id)
                    const name = others.map((p) => p.displayName).join(', ') || 'Conversación'
                    const last = c.lastMessage
                    const preview = last
                        ? `${last.senderId === user?.id ? 'Tú: ' : ''}${last.content}`
                        : 'Sin mensajes todavía'
                    // En el chat abierto el contador se vaciaría a los pocos instantes: no lo mostramos
                    const unread = c.id === selectedId ? 0 : c.unreadCount
                    return (
                        <li key={c.id}>
                            <button onClick={() => onSelect(c.id)}>
                                {others.length === 1 && <StatusDot status={statusOf(others[0].id)} />}
                                {c.id === selectedId || unread > 0 ? <strong>{name}</strong> : name}
                                {unread > 0 && <strong> ({unread})</strong>}
                            </button>
                            <br />
                            <small>{preview.length > 40 ? `${preview.slice(0, 40)}…` : preview}</small>
                        </li>
                    )
                })}
            </ul>
        </section>
    )
}