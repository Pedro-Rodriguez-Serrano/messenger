import { STATUS_COLOR, STATUS_LABEL, type AnyStatus } from './presenceStatus'

/** Punto de color con el estado. Lleva texto accesible y tooltip. */
export function StatusDot({ status }: { status: AnyStatus }) {
    return (
        <span
            role="img"
            aria-label={STATUS_LABEL[status]}
            title={STATUS_LABEL[status]}
            style={{
                display: 'inline-block',
                width: 10,
                height: 10,
                borderRadius: '50%',
                background: STATUS_COLOR[status],
                marginRight: 6,
            }}
        />
    )
}