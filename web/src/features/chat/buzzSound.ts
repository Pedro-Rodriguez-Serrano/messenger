const STORAGE_KEY = 'messenger.sound'
const DURATION_S = 0.9
const WAIT_FOR_UNLOCK_MS = 300

let context: AudioContext | null = null

export function isSoundEnabled(): boolean {
    try {
        return localStorage.getItem(STORAGE_KEY) !== 'off'
    } catch {
        return true
    }
}

export function setSoundEnabled(enabled: boolean) {
    try {
        localStorage.setItem(STORAGE_KEY, enabled ? 'on' : 'off')
    } catch {
        // sin almacenamiento: la preferencia solo dura mientras la página esté abierta
    }
}

function getContext(): AudioContext | null {
    const Ctor =
        window.AudioContext ??
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
    if (!Ctor) return null
    context ??= new Ctor()
    return context
}

// Los navegadores no dejan sonar hasta que el usuario toca la página: en cuanto lo hace
// (un clic o una tecla), se prepara el audio para que el primer zumbido ya suene
function unlock() {
    const ctx = getContext()
    if (ctx && ctx.state === 'suspended') void ctx.resume()
}
window.addEventListener('pointerdown', unlock, { once: true })
window.addEventListener('keydown', unlock, { once: true })

/**
 * Zumbido grave de unos 0,9 s: dos ondas de sierra algo desafinadas que bajan de tono,
 * un filtro paso bajo y un trémolo cuadrado de 28 Hz que da el "bzzzt".
 */
function synthesize(ctx: AudioContext, volume: number) {
    const now = ctx.currentTime
    const end = now + DURATION_S

    // Volumen general: entra deprisa y se apaga poco a poco
    const master = ctx.createGain()
    master.gain.setValueAtTime(0.0001, now)
    master.gain.exponentialRampToValueAtTime(volume, now + 0.02)
    master.gain.exponentialRampToValueAtTime(0.0001, end)

    const filter = ctx.createBiquadFilter()
    filter.type = 'lowpass'
    filter.frequency.value = 900
    filter.Q.value = 4

    // Trémolo: la ganancia oscila entre 0 y 1, 28 veces por segundo
    const tremolo = ctx.createGain()
    tremolo.gain.value = 0.5
    const lfoDepth = ctx.createGain()
    lfoDepth.gain.value = 0.5
    const lfo = ctx.createOscillator()
    lfo.type = 'square'
    lfo.frequency.value = 28
    lfo.connect(lfoDepth)
    lfoDepth.connect(tremolo.gain)

    const low = ctx.createOscillator()
    low.type = 'sawtooth'
    low.frequency.setValueAtTime(130, now)
    low.frequency.linearRampToValueAtTime(95, end)

    const high = ctx.createOscillator()
    high.type = 'sawtooth'
    high.frequency.setValueAtTime(134, now) // algo desafinada: el batido da el aspecto de zumbido
    high.frequency.linearRampToValueAtTime(98, end)

    low.connect(filter)
    high.connect(filter)
    filter.connect(tremolo)
    tremolo.connect(master)
    master.connect(ctx.destination)

    for (const node of [low, high, lfo]) {
        node.start(now)
        node.stop(end + 0.05)
    }
    high.onended = () => master.disconnect()
}

/** Hace sonar el zumbido, si el usuario no lo ha silenciado y el navegador lo permite. */
export async function playBuzzSound(volume = 0.25) {
    if (!isSoundEnabled()) return
    const ctx = getContext()
    if (!ctx) return

    if (ctx.state === 'suspended') {
        // Si el navegador sigue bloqueando el audio, se descarta: un zumbido tardío sería peor
        await Promise.race([
            ctx.resume().catch(() => undefined),
            new Promise((resolve) => setTimeout(resolve, WAIT_FOR_UNLOCK_MS)),
        ])
    }
    if (ctx.state === 'running') synthesize(ctx, volume)
}