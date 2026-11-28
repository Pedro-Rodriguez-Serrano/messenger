import { createContext } from 'react'
import type { ConnectionState, RealtimeClient } from '../../api/realtime'

export interface RealtimeValue {
  /** null mientras no hay sesión */
  client: RealtimeClient | null
  state: ConnectionState
}

export const RealtimeContext = createContext<RealtimeValue>({ client: null, state: 'closed' })