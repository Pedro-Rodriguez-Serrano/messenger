import type { ChosenStatus, VisibleStatus } from '../../api/realtime'

export type AnyStatus = ChosenStatus | VisibleStatus

export const STATUS_LABEL: Record<AnyStatus, string> = {
    online: 'Conectado',
    busy: 'Ocupado',
    away: 'Ausente',
    offline: 'Desconectado',
    invisible: 'Aparecer sin conexión',
}

// Provisional: la piel XP moverá estos colores a src/styles/
export const STATUS_COLOR: Record<AnyStatus, string> = {
    online: '#2ea043',
    busy: '#d1242f',
    away: '#d29922',
    offline: '#8c959f',
    invisible: '#8c959f',
}