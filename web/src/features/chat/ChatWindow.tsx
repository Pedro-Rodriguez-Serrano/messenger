
import { useEffect, useRef, useState, type SyntheticEvent } from 'react'
import type { Conversation } from '../../api/conversations'
import { useAuth } from '../auth/useAuth'
import { useChat } from './useChat'

const time = (iso: string) =>
    new Date(iso).toLocaleTimeString([], {
        hour: '2-digit',
        minute: '2-digit',
    })

export function ChatWindow({ conversation }: { conversation: Conversation }) {
    const { user } = useAuth()

    const {
        messages,
        pending,
        hasOlder,
        connected,
        loading,
        error,
        send,
        retry,
        discard,
        loadOlder,
    } = useChat(conversation.id)

    const [text, setText] = useState('')
    const listRef = useRef<HTMLDivElement>(null)

    // Protección frente a propiedades que el backend todavía no devuelve
    const participants = conversation.participants ?? []
    const readReceipts = conversation.readReceipts ?? []

    // Nombres de los participantes
    const names = new Map(
        participants.map((p) => [p.id, p.displayName])
    )

    // Título de la conversación
    const title = participants
        .filter((p) => p.id !== user?.id)
        .map((p) => p.displayName)
        .join(', ')

    // Visto: hasta qué seq han leído los demás participantes
    const others = readReceipts.filter(
        (r) => r.userId !== user?.id
    )

    const seenUpTo =
        others.length === 0
            ? 0
            : Math.min(...others.map((r) => r.lastReadSeq))

    // Último mensaje mío que ya ha sido visto
    const lastSeenMine = [...messages]
        .reverse()
        .find(
            (m) =>
                m.senderId === user?.id &&
                m.seq <= seenUpTo
        )

    // Bajar al final cuando llega o se envía un mensaje
    const lastKey = pending.length
        ? pending[pending.length - 1].clientId
        : messages[messages.length - 1]?.id

    useEffect(() => {
        const el = listRef.current

        if (el) {
            el.scrollTop = el.scrollHeight
        }
    }, [lastKey])

    function onSubmit(e: SyntheticEvent<HTMLFormElement>) {
        e.preventDefault()

        const content = text.trim()

        if (!content) return

        send(content)
        setText('')
    }

    return (
        <section>
            <h2>{title || 'Conversación'}</h2>

            {error && (
                <p role="alert">{error}</p>
            )}

            {!connected && (
                <p role="status">
                    Sin conexión en tiempo real. Reconectando…
                </p>
            )}

            <div
                ref={listRef}
                style={{
                    height: 360,
                    overflowY: 'auto',
                    border: '1px solid #999',
                    padding: 8,
                }}
            >
                {loading && (
                    <p>Cargando mensajes...</p>
                )}

                {hasOlder && (
                    <button
                        onClick={() => void loadOlder()}
                    >
                        Cargar anteriores
                    </button>
                )}

                {!loading &&
                    messages.length === 0 &&
                    pending.length === 0 && (
                        <p>
                            Aún no hay mensajes. ¡Saluda!
                        </p>
                    )}

                {messages.map((m) => (
                    <div key={m.id}>
                        <p>
                            <strong>
                                {m.senderId === user?.id
                                    ? 'Tú'
                                    : (names.get(m.senderId ?? '') ?? '?')}
                            </strong>{' '}

                            <small>
                                {time(m.createdAt)}
                            </small>
                            : {m.content}
                        </p>

                        {lastSeenMine?.id === m.id && (
                            <p
                                style={{
                                    textAlign: 'right',
                                    margin: 0,
                                }}
                            >
                                <small>✓ Visto</small>
                            </p>
                        )}
                    </div>
                ))}

                {pending.map((p) => (
                    <p
                        key={p.clientId}
                        style={{ opacity: 0.6 }}
                    >
                        <strong>Tú</strong>: {p.content}{' '}

                        {p.status === 'sending' ? (
                            <small>(enviando…)</small>
                        ) : (
                            <small role="alert">
                                No se pudo enviar{' '}

                                <button
                                    onClick={() => retry(p.clientId)}
                                >
                                    Reintentar
                                </button>{' '}

                                <button
                                    onClick={() => discard(p.clientId)}
                                >
                                    Descartar
                                </button>
                            </small>
                        )}
                    </p>
                ))}
            </div>

            <form onSubmit={onSubmit}>
                <input
                    placeholder="Escribe un mensaje"
                    value={text}
                    maxLength={2000}
                    onChange={(e) => setText(e.target.value)}
                />

                <button disabled={!text.trim()}>
                    Enviar
                </button>
            </form>
        </section>
    )
}
