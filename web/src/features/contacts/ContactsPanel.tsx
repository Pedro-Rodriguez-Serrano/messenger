import { useEffect, useState } from 'react'
import { StatusDot } from '../presence/StatusDot'
import { STATUS_LABEL } from '../presence/presenceStatus'
import { usePresence } from '../presence/usePresence'
import { AddContactForm } from './AddContactForm'
import { useContacts } from './useContacts'

export function ContactsPanel({ onChat }: { onChat: (userId: string) => void }) {
    const {
        friends, incoming, outgoing, loading, error,
        sendRequest, accept, rejectOrCancel, removeFriend,
    } = useContacts()
    const { statusOf, refresh } = usePresence()
    const [actionError, setActionError] = useState<string | null>(null)

    // Un amigo nuevo (o uno eliminado) cambia a quién debo ver: pedir una foto de presencia
    useEffect(() => {
        refresh()
    }, [friends.length, refresh])

    async function handle(action: Promise<string | null>) {
        setActionError(await action)
    }

    if (loading) return <p>Cargando contactos...</p>

    // Conectados primero (el orden de sort es estable: dentro de cada grupo se conserva)
    const rank = (id: string) => (statusOf(id) === 'offline' ? 1 : 0)
    const sortedFriends = [...friends].sort((a, b) => rank(a.user.id) - rank(b.user.id))

    return (
        <section>
            <AddContactForm onSend={sendRequest} />
            {error && <p role="alert">{error}</p>}
            {actionError && <p role="alert">{actionError}</p>}

            <h2>Solicitudes recibidas ({incoming.length})</h2>
            {incoming.length === 0 && <p>No tienes solicitudes pendientes.</p>}
            <ul>
                {incoming.map((r) => (
                    <li key={r.id}>
                        {r.user.displayName} (@{r.user.username}){' '}
                        <button onClick={() => handle(accept(r.id))}>Aceptar</button>{' '}
                        <button onClick={() => handle(rejectOrCancel(r.id))}>Rechazar</button>
                    </li>
                ))}
            </ul>

            <h2>Solicitudes enviadas ({outgoing.length})</h2>
            <ul>
                {outgoing.map((r) => (
                    <li key={r.id}>
                        {r.user.displayName} (@{r.user.username}){' '}
                        <button onClick={() => handle(rejectOrCancel(r.id))}>Cancelar</button>
                    </li>
                ))}
            </ul>

            <h2>Mis amigos ({friends.length})</h2>
            {friends.length === 0 && <p>Todavía no tienes amigos. Añade a alguien por su usuario.</p>}
            <ul>
                {sortedFriends.map((c) => {
                    const status = statusOf(c.user.id)
                    return (
                        <li key={c.user.id}>
                            <StatusDot status={status} />
                            <strong>{c.user.displayName}</strong> <small>({STATUS_LABEL[status]})</small>
                            {c.user.personalMessage && <em> — {c.user.personalMessage}</em>}{' '}
                            <button onClick={() => onChat(c.user.id)}>Chatear</button>{' '}
                            <button
                                onClick={() => {
                                    if (window.confirm(`¿Eliminar a ${c.user.displayName}?`)) {
                                        void handle(removeFriend(c.user.id))
                                    }
                                }}
                            >
                                Eliminar
                            </button>
                        </li>
                    )
                })}
            </ul>
        </section>
    )
}