import {request} from './http'
import type {UserSummary} from './contacts'

export interface ReadReceipt {
    userId: string
    lastReadSeq: number
}

export interface ReadState {
    conversationId: string
    lastReadSeq: number
}

export interface Conversation {
    id: string
    type: 'direct' | 'group'
    participants: UserSummary[]
    lastMessage?: Message | null
    unreadCount: number
    readReceipts: ReadReceipt[]
    createdAt: string
}

export interface ReadReceipt {
    userId: string
    lastReadSeq: number
}

export interface ReadState {
    conversationId: string
    lastReadSeq: number
}

export interface Conversation {
    id: string
    type: 'direct' | 'group'
    participants: UserSummary[]
    lastMessage?: Message | null
    unreadCount: number
    readReceipts: ReadReceipt[]
    createdAt: string
}

export interface Message {
    id: string
    conversationId: string
    seq: number
    senderId: string | null
    type: 'text' | 'system'
    content: string
    clientId?: string | null
    createdAt: string
}

export interface Conversation {
    id: string
    type: 'direct' | 'group'
    participants: UserSummary[]
    lastMessage?: Message | null
    createdAt: string
}

export interface MessagePage {
    items: Message[]
    nextCursor: number | null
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

export const conversationsApi = {
    list: (token: string) => request<Conversation[]>('/api/v1/conversations', {token}),

    openDirect: (token: string, userId: string) =>
        request<Conversation>('/api/v1/conversations', {
            method: 'POST',
            body: {userId},
            token,
        }),

    listMessages: (
        token: string,
        conversationId: string,
        opts: { before?: number; limit?: number } = {},
    ) => {
        const params = new URLSearchParams()
        if (opts.before !== undefined) params.set('before', String(opts.before))
        if (opts.limit !== undefined) params.set('limit', String(opts.limit))
        const qs = params.toString()
        return request<MessagePage>(
            `/api/v1/conversations/${conversationId}/messages${qs ? `?${qs}` : ''}`,
            {token},
        )
    },

    sendMessage: (token: string, conversationId: string, clientId: string, content: string) =>
        request<Message>(`/api/v1/conversations/${conversationId}/messages`, {
            method: 'POST',
            body: {clientId, content},
            token,
        }),

    markRead: (token: string, conversationId: string, upToSeq: number) =>
        request<ReadState>(`/api/v1/conversations/${conversationId}/read`, {
            method: 'POST',
            body: {upToSeq},
            token,
        }),
}