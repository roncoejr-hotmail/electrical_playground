import { CATALOG } from '../sim/catalog'
import { isTransistor, newId } from '../sim/geometry'
import type { Part, PartKind, PartReading, Pt } from '../sim/types'
import { BJT_PATHS, transistorTransform, twoTerminalFrame } from './shapes'

export function makePart(kind: PartKind, a: Pt, b: Pt): Part {
  return { id: newId(kind), kind, a, b, rot: 0, props: { ...CATALOG[kind].defaults } }
}

/** Paths along which current dots flow, with the current for each. */
export function flowPaths(p: Part, r: PartReading | undefined): { key: string; d: string; transform?: string; i: number }[] {
  if (!r || p.kind === 'ground' || p.broken) return []
  if (isTransistor(p)) {
    const t = transistorTransform(p)
    return [
      { key: `${p.id}:0`, d: BJT_PATHS.base, transform: t, i: r.currents[0] },
      { key: `${p.id}:1`, d: BJT_PATHS.collector, transform: t, i: r.currents[1] },
      { key: `${p.id}:2`, d: BJT_PATHS.emitter, transform: t, i: -r.currents[2] },
    ]
  }
  const f = twoTerminalFrame(p)
  return [{ key: `${p.id}:0`, d: `M0 0 L${f.len} 0`, transform: f.transform, i: r.current }]
}

export function flowCurrents(p: Part, r: PartReading | undefined) {
  return flowPaths(p, r).map(({ key, i }) => ({ key, i }))
}

