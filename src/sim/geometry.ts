import type { Part, Pt } from './types'

const rotate = (dx: number, dy: number, rot: number): Pt => {
  switch (((rot % 4) + 4) % 4) {
    case 1:
      return { x: -dy, y: dx }
    case 2:
      return { x: -dx, y: -dy }
    case 3:
      return { x: dy, y: -dx }
    default:
      return { x: dx, y: dy }
  }
}

export const isTransistor = (p: Part) => p.kind === 'npn' || p.kind === 'pnp'

/** Transform a point in the transistor's local frame (base pin at origin) to grid space. */
export function transistorLocal(p: Part, dx: number, dy: number): Pt {
  const mx = p.props.mirror ? -dx : dx
  const r = rotate(mx, dy, p.rot)
  return { x: p.a.x + r.x, y: p.a.y + r.y }
}

/** Terminal positions: [a, b] for two-terminal parts, [base, collector, emitter] for transistors. */
export function terminals(p: Part): Pt[] {
  if (p.kind === 'ground') return [p.a]
  if (isTransistor(p)) return [p.a, transistorLocal(p, 2, -2), transistorLocal(p, 2, 2)]
  return [p.a, p.b]
}

/** True when `q` lies strictly inside the segment a-b. */
export function onSegmentInterior(q: Pt, a: Pt, b: Pt): boolean {
  if ((q.x === a.x && q.y === a.y) || (q.x === b.x && q.y === b.y)) return false
  const cross = (b.x - a.x) * (q.y - a.y) - (b.y - a.y) * (q.x - a.x)
  if (cross !== 0) return false
  const dot = (q.x - a.x) * (b.x - a.x) + (q.y - a.y) * (b.y - a.y)
  const len2 = (b.x - a.x) ** 2 + (b.y - a.y) ** 2
  return dot > 0 && dot < len2
}

let idCounter = 0
export const newId = (kind: string) => `${kind}-${Date.now().toString(36)}-${(idCounter++).toString(36)}`

/**
 * Split wires wherever another part's terminal lands in the middle of them,
 * so dropping a part onto a wire connects it.
 */
export function normalizeWires(parts: Part[]): Part[] {
  const pins: Pt[] = []
  for (const p of parts) pins.push(...terminals(p))
  let changed = false
  const out: Part[] = []
  for (const p of parts) {
    if (p.kind !== 'wire') {
      out.push(p)
      continue
    }
    const inside = pins.filter((q) => onSegmentInterior(q, p.a, p.b))
    if (inside.length === 0) {
      out.push(p)
      continue
    }
    changed = true
    const dist = (q: Pt) => Math.hypot(q.x - p.a.x, q.y - p.a.y)
    const uniq = new Map(inside.map((q) => [`${q.x},${q.y}`, q]))
    const stops = [...uniq.values()].sort((m, n) => dist(m) - dist(n))
    const chain = [p.a, ...stops, p.b]
    for (let i = 0; i < chain.length - 1; i++) {
      out.push({ ...p, id: i === 0 ? p.id : newId('wire'), a: chain[i], b: chain[i + 1] })
    }
  }
  return changed ? out : parts
}
