import { ApiError, BASE_URL, request } from './http'
import type { Conversation, Message } from './conversations'

export type ConnectionState = 'connecting' | 'open' | 'closed'
type Unsubscribe = () => void

export interface AckData {
  duplicate: boolean
  message: Message
}

export interface SyncCursor {
  conversationId: string
  afterSeq: number
}

export interface ConversationSync {
  conversationId: string
  messages: Message[]
  hasMore: boolean
}

interface TicketResponse {
  ticket: string
  expiresIn: number
}

interface ServerFrame {
  v: number
  type: string
  replyTo?: string
  data?: unknown
}

interface PendingRequest {
  resolve: (data: unknown) => void
  reject: (error: RealtimeError) => void
  timer: ReturnType<typeof setTimeout>
}

export interface ReadEvent {
  conversationId: string
  userId: string
  upToSeq: number
}

export interface ReadAck {
  conversationId: string
  upToSeq: number
}

export type ChosenStatus = 'online' | 'busy' | 'away' | 'invisible'
export type VisibleStatus = 'online' | 'busy' | 'away' | 'offline'

export interface PresenceItem {
  userId: string
  status: VisibleStatus
}

export interface PresenceSnapshot {
  own: ChosenStatus
  presences: PresenceItem[]
}

/** Para el propio usuario, status es lo que eligió (puede ser 'invisible'). */
export interface PresenceEvent {
  userId: string
  status: ChosenStatus | VisibleStatus
}

export interface TypingEvent {
  conversationId: string
  userId: string
  active: boolean
}

export interface BuzzEvent {
  conversationId: string
  userId: string
}

const WS_URL = BASE_URL.replace(/^http/, 'ws') + '/ws'
const PROTOCOL_VERSION = 1
const PING_MS = 25_000
const REQUEST_TIMEOUT_MS = 10_000
const MAX_BACKOFF_MS = 30_000

/**
 * Error del canal en tiempo real. code = 'TRANSPORT' si falló la conexión (sin conexión,
 * tiempo agotado, corte); cualquier otro código es un rechazo del servidor (FORBIDDEN, INVALID...).
 */
export class RealtimeError extends Error {
  code: string

  constructor(code: string, message: string) {
    super(message)
    this.code = code
  }
}

/** Cliente WebSocket con reconexión. Contrato: docs/api/realtime-events.md */
export class RealtimeClient {
  private readonly token: string
  private readonly userId: string
  private readonly onUnauthorized: () => void
  private readonly buzzListeners = new Set<(event: BuzzEvent) => void>()
  private socket: WebSocket | null = null
  private state: ConnectionState = 'closed'
  // Se incrementa en cada start/stop; invalida las operaciones asíncronas que quedaron a medias
  private generation = 0
  private attempt = 0
  private reconnectTimer: ReturnType<typeof setTimeout> | undefined
  private pingTimer: ReturnType<typeof setInterval> | undefined
  private readonly pending = new Map<string, PendingRequest>()

  private readonly stateListeners = new Set<() => void>()
  private readonly openListeners = new Set<() => void>()
  private readonly messageListeners = new Set<(message: Message) => void>()
  private readonly readListeners = new Set<(event: ReadEvent) => void>()
  private readonly conversationListeners = new Set<(conversation: Conversation) => void>()
  private readonly presenceListeners = new Set<(event: PresenceEvent) => void>()
  private readonly snapshotListeners = new Set<(snapshot: PresenceSnapshot) => void>()
  private readonly typingListeners = new Set<(event: TypingEvent) => void>()

  constructor(token: string, userId: string, onUnauthorized: () => void) {
    this.token = token
    this.userId = userId
    this.onUnauthorized = onUnauthorized
  }

  // ---------- suscripciones (arrow functions: identidad estable, útiles para React) ----------

  getState = (): ConnectionState => this.state

  /** Avisa de cualquier cambio de estado de la conexión. */
  onState = (listener: () => void): Unsubscribe => {
    this.stateListeners.add(listener)
    return () => {
      this.stateListeners.delete(listener)
    }
  }

  /** Avisa cada vez que la conexión se abre (la primera vez y tras cada reconexión). */
  onOpen = (listener: () => void): Unsubscribe => {
    this.openListeners.add(listener)
    return () => {
      this.openListeners.delete(listener)
    }
  }

  /** Avisa de cada mensaje que el cliente conoce: nuevos de otros y acks de los propios. */
  onMessage = (listener: (message: Message) => void): Unsubscribe => {
    this.messageListeners.add(listener)
    return () => {
      this.messageListeners.delete(listener)
    }
  }

  /** Avisa de que alguien te ha enviado un zumbido. */
  onBuzz = (listener: (event: BuzzEvent) => void): Unsubscribe => {
    this.buzzListeners.add(listener)
    return () => {
      this.buzzListeners.delete(listener)
    }
  }

  /** Avisa de que alguien ha leído, incluido el propio usuario (en otra pestaña o en esta). */
  onRead = (listener: (event: ReadEvent) => void): Unsubscribe => {
    this.readListeners.add(listener)
    return () => {
      this.readListeners.delete(listener)
    }
  }

  /** Avisa cuando alguien abre una conversación contigo (evento conversation.new). */
  onConversation = (listener: (conversation: Conversation) => void): Unsubscribe => {
    this.conversationListeners.add(listener)
    return () => {
      this.conversationListeners.delete(listener)
    }
  }

  /** Avisa de cada cambio de estado, incluido el propio (en otra pestaña o en esta). */
  onPresence = (listener: (event: PresenceEvent) => void): Unsubscribe => {
    this.presenceListeners.add(listener)
    return () => {
      this.presenceListeners.delete(listener)
    }
  }

  /** Avisa de cada foto de presencia: la automática al conectar y las pedidas con syncPresence. */
  onSnapshot = (listener: (snapshot: PresenceSnapshot) => void): Unsubscribe => {
    this.snapshotListeners.add(listener)
    return () => {
      this.snapshotListeners.delete(listener)
    }
  }

  /** Avisa de que alguien empieza o deja de escribir. */
  onTyping = (listener: (event: TypingEvent) => void): Unsubscribe => {
    this.typingListeners.add(listener)
    return () => {
      this.typingListeners.delete(listener)
    }
  }

  // ---------- ciclo de vida ----------

  start() {
    this.generation += 1
    this.attempt = 0
    void this.connect(this.generation)
  }

  stop() {
    this.generation += 1
    clearTimeout(this.reconnectTimer)
    this.clearPing()
    this.failPending(new RealtimeError('TRANSPORT', 'Conexión cerrada'))
    const socket = this.socket
    this.socket = null
    if (socket) {
      socket.onopen = null
      socket.onmessage = null
      socket.onclose = null
      socket.close(1000)
    }
    this.setState('closed')
  }

  // ---------- operaciones del contrato ----------

  /** message.send: resuelve con el ack del servidor. Rechaza con RealtimeError. */
  async sendMessage(conversationId: string, clientId: string, content: string): Promise<AckData> {
    const ack = await this.request<AckData>('message.send', { conversationId, clientId, content })
    this.emitMessage(ack.message)
    return ack
  }

  /** read.update: resuelve con el valor efectivo del puntero y avisa a los oyentes locales. */
  async markRead(conversationId: string, upToSeq: number): Promise<ReadAck> {
    const ack = await this.request<ReadAck>('read.update', { conversationId, upToSeq })
    // El servidor no devuelve a quien lo envió su propio "read": lo emitimos nosotros
    this.emitRead({ conversationId, userId: this.userId, upToSeq: ack.upToSeq })
    return ack
  }

  /** presence.update: cambia mi estado. Resuelve con el estado aplicado. */
  async setStatus(status: ChosenStatus): Promise<ChosenStatus> {
    const ack = await this.request<{ status: ChosenStatus }>('presence.update', { status })
    return ack.status
  }

  /** presence.sync: pide una foto del estado de mis amigos y avisa a los oyentes. */
  async syncPresence(): Promise<PresenceSnapshot> {
    const snapshot = await this.request<PresenceSnapshot>('presence.sync', {})
    this.snapshotListeners.forEach((listener) => listener(snapshot))
    return snapshot
  }

  /** typing.start y typing.stop son efímeros y no tienen respuesta. Sin conexión, se ignoran. */
  typingStart(conversationId: string) {
    this.sendEphemeral('typing.start', { conversationId })
  }

  typingStop(conversationId: string) {
    this.sendEphemeral('typing.stop', { conversationId })
  }

  /** buzz.send: resuelve cuando el servidor lo acepta. Rechaza con RealtimeError (RATE_LIMITED, FORBIDDEN...). */
  async sendBuzz(conversationId: string): Promise<void> {
    await this.request<{ conversationId: string }>('buzz.send', { conversationId })
  }

  private sendEphemeral(type: string, data: unknown) {
    const socket = this.socket
    if (socket && socket.readyState === WebSocket.OPEN) {
      socket.send(JSON.stringify({ v: PROTOCOL_VERSION, type, data }))
    }
  }

  private emitRead(event: ReadEvent) {
    this.readListeners.forEach((listener) => listener(event))
  }

  /** sync.request: devuelve los mensajes posteriores a cada cursor. */
  async sync(cursors: SyncCursor[]): Promise<ConversationSync[]> {
    const response = await this.request<{ conversations: ConversationSync[] }>('sync.request', {
      conversations: cursors,
    })
    return response.conversations
  }

  // ---------- internos ----------

  private request<T>(type: string, data: unknown, timeoutMs = REQUEST_TIMEOUT_MS): Promise<T> {
    const socket = this.socket
    if (!socket || socket.readyState !== WebSocket.OPEN) {
      return Promise.reject(new RealtimeError('TRANSPORT', 'Sin conexión en tiempo real'))
    }
    const id = crypto.randomUUID()
    return new Promise<T>((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id)
        reject(new RealtimeError('TRANSPORT', 'Tiempo de espera agotado'))
      }, timeoutMs)
      this.pending.set(id, { resolve: (value) => resolve(value as T), reject, timer })
      socket.send(JSON.stringify({ v: PROTOCOL_VERSION, type, id, data }))
    })
  }

  private async connect(gen: number) {
    this.setState('connecting')

    let ticket: string
    try {
      const response = await request<TicketResponse>('/api/v1/realtime/tickets', {
        method: 'POST',
        token: this.token,
      })
      ticket = response.ticket
    } catch (e) {
      if (gen !== this.generation) return
      if (e instanceof ApiError && e.status === 401) {
        // El token caducó: no tiene sentido reintentar
        this.setState('closed')
        this.onUnauthorized()
        return
      }
      this.setState('closed')
      this.scheduleReconnect(gen)
      return
    }
    if (gen !== this.generation) return

    const socket = new WebSocket(`${WS_URL}?ticket=${encodeURIComponent(ticket)}`)
    this.socket = socket

    socket.onopen = () => {
      if (gen !== this.generation) return
      this.attempt = 0
      this.setState('open')
      this.startPing()
      this.openListeners.forEach((listener) => listener())
    }
    socket.onmessage = (event) => this.handleFrame(event.data)
    socket.onclose = (event) => this.handleClose(gen, event)
  }

  private handleClose(gen: number, event: CloseEvent) {
    if (gen !== this.generation) return
    this.clearPing()
    this.socket = null
    this.failPending(new RealtimeError('TRANSPORT', 'Conexión perdida'))
    this.setState('closed')

    if (event.code === 4409) return // sustituida por otra conexión: no pelear por ella
    const minDelay = event.code === 4429 ? 15_000 : 0
    this.scheduleReconnect(gen, minDelay)
  }

  /** Retroceso exponencial: 1 s, 2 s, 4 s... hasta 30 s, con variación aleatoria. */
  private scheduleReconnect(gen: number, minDelay = 0) {
    const base = Math.min(MAX_BACKOFF_MS, 1000 * 2 ** this.attempt)
    const delay = Math.max(minDelay, base * (0.5 + Math.random() * 0.5))
    this.attempt += 1
    this.reconnectTimer = setTimeout(() => void this.connect(gen), delay)
  }

  private handleFrame(raw: unknown) {
    if (typeof raw !== 'string') return
    let frame: ServerFrame
    try {
      frame = JSON.parse(raw) as ServerFrame
    } catch {
      return
    }
    if (!frame || typeof frame.type !== 'string') return

    // Respuesta a una petición nuestra
    if (frame.replyTo) {
      const entry = this.pending.get(frame.replyTo)
      if (!entry) return
      this.pending.delete(frame.replyTo)
      clearTimeout(entry.timer)
      if (frame.type === 'error') {
        const info = (frame.data ?? {}) as { code?: string; message?: string }
        entry.reject(new RealtimeError(info.code ?? 'INTERNAL', info.message ?? 'Error del servidor'))
      } else {
        entry.resolve(frame.data)
      }
      return
    }

    // Evento espontáneo del servidor
    if (frame.type === 'message.new') {
      const data = frame.data as { message?: Message } | undefined
      if (data?.message) this.emitMessage(data.message)
    }
    if (frame.type === 'conversation.new') {
      const conversation = (frame.data as { conversation?: Conversation } | undefined)?.conversation
      if (conversation) this.conversationListeners.forEach((listener) => listener(conversation))
    }
    if (frame.type === 'read') {
      const data = frame.data as Partial<ReadEvent> | undefined
      if (data?.conversationId && data.userId && typeof data.upToSeq === 'number') {
        this.emitRead({ conversationId: data.conversationId, userId: data.userId, upToSeq: data.upToSeq })
      }
    }
    if (frame.type === 'presence.snapshot') {
      const snapshot = frame.data as PresenceSnapshot | undefined
      if (snapshot && Array.isArray(snapshot.presences)) {
        this.snapshotListeners.forEach((listener) => listener(snapshot))
      }
    }

    if (frame.type === 'presence') {
      const data = frame.data as Partial<PresenceEvent> | undefined
      if (data?.userId && data.status) {
        const event: PresenceEvent = { userId: data.userId, status: data.status }
        this.presenceListeners.forEach((listener) => listener(event))
      }
    }

    if (frame.type === 'typing') {
      const data = frame.data as Partial<TypingEvent> | undefined
      if (data?.conversationId && data.userId && typeof data.active === 'boolean') {
        const event: TypingEvent = {
          conversationId: data.conversationId,
          userId: data.userId,
          active: data.active,
        }
        this.typingListeners.forEach((listener) => listener(event))
      }
    }

    if (frame.type === 'buzz') {
      const data = frame.data as Partial<BuzzEvent> | undefined
      if (data?.conversationId && data.userId) {
        const event: BuzzEvent = { conversationId: data.conversationId, userId: data.userId }
        this.buzzListeners.forEach((listener) => listener(event))
      }
    }
    // Los tipos desconocidos se ignoran, como pide el contrato
  }

  private startPing() {
    this.clearPing()
    this.pingTimer = setInterval(() => {
      // Si el pong no llega, la conexión está muerta: cerrarla dispara la reconexión
      void this.request('ping', {}).catch(() => this.socket?.close())
    }, PING_MS)
  }

  private clearPing() {
    clearInterval(this.pingTimer)
    this.pingTimer = undefined
  }

  private failPending(error: RealtimeError) {
    this.pending.forEach((entry) => {
      clearTimeout(entry.timer)
      entry.reject(error)
    })
    this.pending.clear()
  }

  private emitMessage(message: Message) {
    this.messageListeners.forEach((listener) => listener(message))
  }

  private setState(next: ConnectionState) {
    if (this.state === next) return
    this.state = next
    this.stateListeners.forEach((listener) => listener())
  }
}