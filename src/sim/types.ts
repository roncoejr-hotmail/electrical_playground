export type Pt = { x: number; y: number }

export type PartKind =
  | 'wire'
  | 'battery'
  | 'ac'
  | 'ground'
  | 'resistor'
  | 'capacitor'
  | 'inductor'
  | 'lamp'
  | 'switch'
  | 'diode'
  | 'led'
  | 'npn'
  | 'pnp'

export type PropValue = number | boolean | string

export interface Part {
  id: string
  kind: PartKind
  /** Grid coordinates. For transistors `a` is the base pin; for ground it is the only pin. */
  a: Pt
  b: Pt
  /** Quarter turns clockwise (transistors only). */
  rot: number
  props: Record<string, PropValue>
  broken?: boolean
}

export interface PartReading {
  /** Current flowing into the part at each terminal (A). */
  currents: number[]
  terminalV: number[]
  /** V(a) - V(b) for two-terminal parts; V(c) - V(e) for transistors. */
  vab: number
  /** Current flowing through the part from a to b; collector current for transistors. */
  current: number
  /** Power absorbed (negative when the part supplies power). */
  power: number
  /** Thermal stress; the part burns out when this reaches 1. */
  heat: number
  brightness: number
}

export const ptKey = (p: Pt) => `${p.x},${p.y}`
export const ptEq = (p: Pt, q: Pt) => p.x === q.x && p.y === q.y
