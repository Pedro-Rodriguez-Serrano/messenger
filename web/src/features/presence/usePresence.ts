import { useContext } from 'react'
import { PresenceContext } from './presenceContext'

export function usePresence() {
    return useContext(PresenceContext)
}