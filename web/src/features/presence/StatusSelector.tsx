import { useState, type ChangeEvent } from 'react'
import type { ChosenStatus } from '../../api/realtime'
import { STATUS_LABEL } from './presenceStatus'
import { StatusDot } from './StatusDot'
import { usePresence } from './usePresence'

const OPTIONS: ChosenStatus[] = ['online', 'busy', 'away', 'invisible']

/** Selector del estado propio, como el del MSN. */
export function StatusSelector() {
    const { own, connected, setStatus } = usePresence()
    const [error, setError] = useState<string | null>(null)

    async function onChange(e: ChangeEvent<HTMLSelectElement>) {
        setError(await setStatus(e.target.value as ChosenStatus))
    }

    return (
        <label>
            <StatusDot status={own} />
            <select value={own} onChange={onChange} disabled={!connected} aria-label="Mi estado">
                {OPTIONS.map((status) => (
                    <option key={status} value={status}>
                        {STATUS_LABEL[status]}
                    </option>
                ))}
            </select>
            {error && <small role="alert"> {error}</small>}
        </label>
    )
}