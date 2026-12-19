import { useEffect, useRef, useState, type SyntheticEvent } from 'react'
import type { Conversation } from '../../api/conversations'
import { useAuth } from '../auth/useAuth'
import { StatusDot } from '../presence/StatusDot'
import { usePresence } from '../presence/usePresence'
import { useBuzz } from './useBuzz'
import { useChat } from './useChat'
import { useTypingIndicator } from './useTypingIndicator'
import { useTypingNotifier } from './useTypingNotifier'
import { isSoundEnabled, playBuzzSound, setSoundEnabled } from './buzzSound'

const time = (iso: string) =>
    new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })

export function ChatWindow({ conversation }: { conversation: Conversation }) {
    const { user } = useAuth()
    const { statusOf } = usePresence()
    const { messages, pending, hasOlder, connected, loading, error, send, retry, discard, loadOlder } =
        useChat(conversation.id)
    const typingIds = useTypingIndicator(conversation.id)
    const { typed, stop } = useTypingNotifier(conversation.id)
    const [text, setText] = useState('')
    const listRef = useRef<HTMLDivElement>(null)
    const lastSeq = messages.length > 0 ? messages[messages.length - 1].seq : 0
    const buzz = useBuzz(conversation.id, lastSeq)
    const [soundOn, setSoundOn] = useState(() => isSoundEnabled())
    const names = new Map(conversation.participants.map((p) => [p.id, p.displayName]))
    const others = conversation.participants.filter((p) => p.id !== user?.id)
    const title = others.map((p) => p.displayName).join(', ')
    const typingNames = typingIds.map((id) => names.get(id) ?? 'Alguien')

    // "Visto": hasta qué seq han leído todos los demás (en un chat directo, el otro)
    const otherReceipts = conversation.readReceipts.filter((r) => r.userId !== user?.id)
    const seenUpTo =
        otherReceipts.length === 0 ? 0 : Math.min(...otherReceipts.map((r) => r.lastReadSeq))
    // Se marca solo el último mensaje mío que ya ha sido visto
    const lastSeenMine = [...messages]
        .reverse()
        .find((m) => m.senderId === user?.id && m.seq <= seenUpTo)

    // Líneas de zumbido que van justo después de un mensaje (o al principio, si no había ninguno)
    const notesAfter = (seq: number) => buzz.notes.filter((n) => n.afterSeq === seq)
    const renderNote = (n: (typeof buzz.notes)[number]) => (
        <p key={n.id} style={{ textAlign: 'center', fontStyle: 'italic', margin: '4px 0' }}>
            <small>
                {n.userId === user?.id
                    ? 'Has enviado un zumbido'
                    : `${names.get(n.userId) ?? 'Alguien'} te ha enviado un zumbido`}
            </small>
        </p>
    )

    // Bajar al final cuando llega o se envía un mensaje, o aparece una línea de zumbido
    const lastKey = pending.length
        ? pending[pending.length - 1].clientId
        : messages[messages.length - 1]?.id
    useEffect(() => {
        const el = listRef.current
        if (el) el.scrollTop = el.scrollHeight
    }, [lastKey, buzz.notes.length])

    function onSubmit(e: SyntheticEvent<HTMLFormElement>) {
        e.preventDefault()
        const content = text.trim()
        if (!content) return
        stop() // enviar equivale a dejar de escribir
        send(content)
        setText('')
    }

    return (
        <section className={buzz.shaking ? 'buzz-shake' : undefined}>
            <h2>
                {others.length === 1 && <StatusDot status={statusOf(others[0].id)} />}
                {title || 'Conversación'}
            </h2>
            {error && <p role="alert">{error}</p>}
            {!connected && <p role="status">Sin conexión en tiempo real. Reconectando…</p>}

            <div ref={listRef} style={{ height: 360, overflowY: 'auto', border: '1px solid #999', padding: 8 }}>
                {loading && <p>Cargando mensajes...</p>}
                {hasOlder && <button onClick={() => void loadOlder()}>Cargar anteriores</button>}
                {!loading && messages.length === 0 && pending.length === 0 && buzz.notes.length === 0 && (
                    <p>Aún no hay mensajes. ¡Saluda!</p>
                )}

                {notesAfter(0).map(renderNote)}

                {messages.map((m) => (
                    <div key={m.id}>
                        <p>
                            <strong>{m.senderId === user?.id ? 'Tú' : (names.get(m.senderId ?? '') ?? '?')}</strong>{' '}
                            <small>{time(m.createdAt)}</small>: {m.content}
                        </p>
                        {lastSeenMine?.id === m.id && (
                            <p style={{ textAlign: 'right', margin: 0 }}>
                                <small>✓ Visto</small>
                            </p>
                        )}
                        {notesAfter(m.seq).map(renderNote)}
                    </div>
                ))}

                {pending.map((p) => (
                    <p key={p.clientId} style={{ opacity: 0.6 }}>
                        <strong>Tú</strong>: {p.content}{' '}
                        {p.status === 'sending' ? (
                            <small>(enviando…)</small>
                        ) : (
                            <small role="alert">
                                No se pudo enviar{' '}
                                <button onClick={() => retry(p.clientId)}>Reintentar</button>{' '}
                                <button onClick={() => discard(p.clientId)}>Descartar</button>
                            </small>
                        )}
                    </p>
                ))}
            </div>

            {/* Siempre ocupa su línea para que el chat no salte cuando aparece el aviso */}
            <p role="status" style={{ minHeight: '1.4em', margin: '4px 0' }}>
                {typingNames.length > 0 && (
                    <small>
                        {typingNames.join(' y ')} {typingNames.length === 1 ? 'está' : 'están'} escribiendo…
                    </small>
                )}
            </p>
            {buzz.error && <p role="alert">{buzz.error}</p>}

            <form onSubmit={onSubmit}>
                <input
                    placeholder="Escribe un mensaje"
                    value={text}
                    maxLength={2000}
                    onChange={(e) => {
                        setText(e.target.value)
                        typed(e.target.value)
                    }}
                />
                <button disabled={!text.trim()}>Enviar</button>{' '}
                <button type="button" onClick={() => void buzz.send()} disabled={!buzz.canSend}>
                    {buzz.secondsLeft > 0 ? `Zumbido (${buzz.secondsLeft})` : 'Zumbido'}
                </button>
                {' '}
                <label>
                    <input
                        type="checkbox"
                        checked={soundOn}
                        onChange={(e) => {
                            setSoundOn(e.target.checked)
                            setSoundEnabled(e.target.checked)
                            if (e.target.checked) void playBuzzSound() // una muestra para comprobar el volumen
                        }}
                    />{' '}
                    Sonido
                </label>
            </form>
        </section>
    )
}