const lerp = (a: number, b: number, t: number) => a + (b - a) * t
const clamp = (x: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, x))

/** Neon voltage colour scale: 0 V steel blue → green → gold at +vmax; magenta for negative. */
export function voltColor(v: number | undefined, vmax: number): string {
  if (v === undefined || !Number.isFinite(v)) return 'hsl(215 20% 40%)'
  const t = clamp(v / Math.max(vmax, 1e-3), -1, 1)
  if (t >= 0) return `hsl(${lerp(210, 45, t).toFixed(0)} ${lerp(35, 100, t).toFixed(0)}% ${lerp(48, 62, t).toFixed(0)}%)`
  return `hsl(${lerp(210, 300, -t).toFixed(0)} ${lerp(35, 90, -t).toFixed(0)}% ${lerp(48, 64, -t).toFixed(0)}%)`
}

export function heatColor(heat: number): string {
  const t = clamp(heat, 0, 1)
  return `hsl(${lerp(210, 10, t).toFixed(0)} ${lerp(60, 100, t).toFixed(0)}% ${lerp(85, 58, t).toFixed(0)}%)`
}

/** Current-dot speed in px/s: logarithmic so both µA and A are visible. */
export function flowSpeed(i: number): number {
  const a = Math.abs(i)
  if (a < 1e-7) return 0
  return Math.sign(i) * Math.min(220, 38 * Math.log10(1 + a / 1e-5))
}

export const BODY = '#d7e6ff'
export const G = 20
