import { useEffect, useMemo, useSyncExternalStore, type ReactNode } from 'react'
import { RealtimeClient, type ConnectionState } from '../../api/realtime'
import { useAuth } from '../auth/useAuth'
import { RealtimeContext } from './realtimeContext'

const noopSubscribe = () => () => {}

/** Abre la conexión en tiempo real mientras haya sesión y la cierra al salir. */
export function RealtimeProvider({ children }: { children: ReactNode }) {
  const { token, logout } = useAuth()

  // Crear el cliente no tiene efectos: la conexión se abre en el efecto de abajo
  const client = useMemo(() => (token ? new RealtimeClient(token, logout) : null), [token, logout])

  useEffect(() => {
    client?.start()
    return () => client?.stop()
  }, [client])

  const state = useSyncExternalStore<ConnectionState>(
    client ? client.onState : noopSubscribe,
    () => client?.getState() ?? 'closed',
  )

  return <RealtimeContext.Provider value={{ client, state }}>{children}</RealtimeContext.Provider>
}