import { useContext } from 'react'
import { RealtimeContext } from './realtimeContext'

export function useRealtime() {
  return useContext(RealtimeContext)
}