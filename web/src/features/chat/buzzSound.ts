
const STORAGE_KEY = 'messenger.sound'
const WAIT_FOR_UNLOCK_MS = 300

/**
 * Todos los ajustes del sonido en un solo sitio.
 */
const SOUND = {
    duration: 0.95,
    volume: 0.42,
    bursts: 2,
    burstGap: 0.065,
    tone: 125,
    toneDrop: 0.88,
    rattleHz: 22,
    rattleDepth: 0.38,
    noise: 0.055,
    brightness: 1400,
    thump: 0.28,
}

let context: AudioContext | null = null
let noise: AudioBuffer | null = null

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

// Preparar audio tras la primera interacción del usuario
function unlock() {
    const ctx = getContext()
    if (ctx && ctx.state === 'suspended') void ctx.resume()
}

window.addEventListener('pointerdown', unlock, { once: true })
window.addEventListener('keydown', unlock, { once: true })

/** Un segundo de ruido blanco reutilizable. */
function getNoise(ctx: AudioContext): AudioBuffer {
    if (noise) return noise

    const buffer = ctx.createBuffer(1, ctx.sampleRate, ctx.sampleRate)
    const data = buffer.getChannelData(0)

    for (let i = 0; i < data.length; i++) {
        data[i] = Math.random() * 2 - 1
    }

    noise = buffer
    return buffer
}

/** Golpe seco inicial. */
function thump(ctx: AudioContext, destination: AudioNode, at: number, level: number) {
    if (level <= 0) return

    const osc = ctx.createOscillator()
    const gain = ctx.createGain()

    osc.type = 'sine'
    osc.frequency.setValueAtTime(120, at)
    osc.frequency.exponentialRampToValueAtTime(45, at + 0.09)

    gain.gain.setValueAtTime(0.0001, at)
    gain.gain.exponentialRampToValueAtTime(level, at + 0.005)
    gain.gain.exponentialRampToValueAtTime(0.0001, at + 0.14)

    osc.connect(gain)
    gain.connect(destination)

    osc.start(at)
    osc.stop(at + 0.16)
}

/**
 * Zumbido retro musical:
 * Dos notas armónicas (Do3 + Sol3), vibración mecánica
 * suave y un golpe inicial discreto.
 */


function synthesize(ctx: AudioContext, volume: number) {
    const t0 = ctx.currentTime

    const master = ctx.createGain()
    master.gain.value = volume * 2.5
    master.connect(ctx.destination)

    const notes = [
        { frequency: 261.63, start: 0, duration: 0.55 },    // Do
        { frequency: 293.66, start: 0.24, duration: 0.55 }, // Re
        { frequency: 329.63, start: 0.48, duration: 0.85 }, // Mi
    ]

    for (const note of notes) {
        const start = t0 + note.start
        const end = start + note.duration

        const oscillator = ctx.createOscillator()
        const harmonic = ctx.createOscillator()

        const envelope = ctx.createGain()
        const harmonicGain = ctx.createGain()
        const noteGain = ctx.createGain()

        // Fundamental: sonido redondo y dulce
        oscillator.type = 'sine'
        oscillator.frequency.value = note.frequency

        // Segundo armónico: aporta un poco de carácter de piano
        harmonic.type = 'sine'
        harmonic.frequency.value = note.frequency * 2

        harmonicGain.gain.setValueAtTime(0.0001, start)
        harmonicGain.gain.linearRampToValueAtTime(0.12, start + 0.015)
        harmonicGain.gain.exponentialRampToValueAtTime(0.0001, end)

        // Ataque suave y caída progresiva
        envelope.gain.setValueAtTime(0.0001, start)
        envelope.gain.linearRampToValueAtTime(0.8, start + 0.012)
        envelope.gain.exponentialRampToValueAtTime(0.0001, end)

        noteGain.gain.value = 0.8

        oscillator.connect(envelope)
        harmonic.connect(harmonicGain)

        envelope.connect(noteGain)
        harmonicGain.connect(noteGain)
        noteGain.connect(master)

        oscillator.start(start)
        harmonic.start(start)

        oscillator.stop(end + 0.02)
        harmonic.stop(end + 0.02)

        oscillator.onended = () => {
            oscillator.disconnect()
            harmonic.disconnect()
            envelope.disconnect()
            harmonicGain.disconnect()
            noteGain.disconnect()
        }
    }

    setTimeout(() => master.disconnect(), 2000)
}



/** Reproduce el zumbido si el usuario no lo ha silenciado. */
export async function playBuzzSound(volume = SOUND.volume) {
    if (!isSoundEnabled()) return

    const ctx = getContext()
    if (!ctx) return

    if (ctx.state === 'suspended') {
        await Promise.race([
            ctx.resume().catch(() => undefined),
            new Promise((resolve) => setTimeout(resolve, WAIT_FOR_UNLOCK_MS)),
        ])
    }

    if (ctx.state === 'running') synthesize(ctx, volume)
}
