const PREFIXES: [number, string][] = [
  [1e6, 'M'],
  [1e3, 'k'],
  [1, ''],
  [1e-3, 'm'],
  [1e-6, 'µ'],
  [1e-9, 'n'],
  [1e-12, 'p'],
]

/** Format a value with an SI prefix, e.g. 0.0045 A -> "4.50 mA". */
export function si(value: number, unit: string, digits = 3): string {
  if (!Number.isFinite(value)) return `— ${unit}`
  const abs = Math.abs(value)
  if (abs < 1e-12) return `0 ${unit}`
  const [scale, prefix] = PREFIXES.find(([s]) => abs >= s * 0.9995) ?? PREFIXES[PREFIXES.length - 1]
  const scaled = value / scale
  const str = scaled.toPrecision(digits)
  return `${parseFloat(str).toString()} ${prefix}${unit}`
}

/** Parse "4.7k", "100u", "2.2 µF", "10M" into a number. */
export function parseSI(text: string): number | null {
  const m = text.trim().match(/^(-?\d*\.?\d+(?:[eE][-+]?\d+)?)\s*([pnuµmkKM]?)[A-Za-zΩ]*$/)
  if (!m) return null
  const mult: Record<string, number> = { p: 1e-12, n: 1e-9, u: 1e-6, µ: 1e-6, m: 1e-3, '': 1, k: 1e3, K: 1e3, M: 1e6 }
  const v = parseFloat(m[1]) * mult[m[2]]
  return Number.isFinite(v) ? v : null
}
