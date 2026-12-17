import { useState, type SyntheticEvent } from 'react'
import { ApiError } from '../../api/http'
import { useAuth } from '../auth/useAuth'

/** Nombre visible y mensaje personal, como la cabecera del MSN. Se edita con un botón. */
export function ProfileEditor() {
    const { user, updateProfile } = useAuth()
    const [editing, setEditing] = useState(false)
    const [displayName, setDisplayName] = useState('')
    const [personalMessage, setPersonalMessage] = useState('')
    const [errors, setErrors] = useState<string[]>([])
    const [busy, setBusy] = useState(false)

    function startEditing() {
        setDisplayName(user?.displayName ?? '')
        setPersonalMessage(user?.personalMessage ?? '')
        setErrors([])
        setEditing(true)
    }

    async function onSubmit(e: SyntheticEvent<HTMLFormElement>) {
        e.preventDefault()
        setBusy(true)
        setErrors([])
        try {
            // Un mensaje personal vacío lo borra en el servidor
            await updateProfile({ displayName: displayName.trim(), personalMessage: personalMessage.trim() })
            setEditing(false)
        } catch (err) {
            if (err instanceof ApiError && err.problem?.errors?.length) {
                setErrors(err.problem.errors.map((x) => `${x.field}: ${x.message}`))
            } else {
                setErrors([err instanceof ApiError ? err.message : 'No se pudo guardar el perfil'])
            }
        } finally {
            setBusy(false)
        }
    }

    if (!user) return null

    if (!editing) {
        return (
            <div>
                <h1>{user.displayName}</h1>
                <p>
                    <em>{user.personalMessage || 'Escribe un mensaje personal'}</em>{' '}
                    <button onClick={startEditing}>Editar</button>
                </p>
            </div>
        )
    }

    return (
        <form onSubmit={onSubmit}>
            <input
                aria-label="Nombre visible"
                placeholder="Nombre visible"
                value={displayName}
                maxLength={50}
                onChange={(e) => setDisplayName(e.target.value)}
                required
            />
            <input
                aria-label="Mensaje personal"
                placeholder="Mensaje personal"
                value={personalMessage}
                maxLength={150}
                onChange={(e) => setPersonalMessage(e.target.value)}
            />
            {errors.length > 0 && (
                <ul role="alert">
                    {errors.map((m) => (
                        <li key={m}>{m}</li>
                    ))}
                </ul>
            )}
            <button disabled={busy}>{busy ? 'Guardando...' : 'Guardar'}</button>{' '}
            <button type="button" onClick={() => setEditing(false)} disabled={busy}>
                Cancelar
            </button>
        </form>
    )
}