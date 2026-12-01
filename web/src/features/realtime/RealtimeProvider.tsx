
import {
  useEffect,
  useMemo,
  useSyncExternalStore,
  type ReactNode,
} from 'react'

import {
  RealtimeClient,
  type ConnectionState,
} from '../../api/realtime'

import { useAuth } from '../auth/useAuth'
import { RealtimeContext } from './realtimeContext'

const noopSubscribe = () => () => {}

export function RealtimeProvider({
                                   children,
                                 }: {
  children: ReactNode
}) {
  const { token, user, logout } = useAuth()

  const userId = user?.id ?? null

  // Crear el cliente solamente cuando existe una sesión válida
  const client = useMemo(
      () =>
          token && userId
              ? new RealtimeClient(token, userId, logout)
              : null,
      [token, userId, logout],
  )

  // Gestionar la conexión
  useEffect(() => {
    if (!client) return

    client.start()

    return () => {
      client.stop()
    }
  }, [client])

  // Escuchar cambios de estado
  const state = useSyncExternalStore<ConnectionState>(
      client ? client.onState : noopSubscribe,
      client ? () => client.getState() : () => 'closed',
      () => 'closed',
  )

  return (
      <RealtimeContext.Provider value={{ client, state }}>
        {children}
      </RealtimeContext.Provider>
  )
}
