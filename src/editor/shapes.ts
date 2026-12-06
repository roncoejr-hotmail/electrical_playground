import { si } from '../format'
import { num } from '../sim/catalog'
import type { Part } from '../sim/types'
import { G } from './colors'

/** Transistor symbol paths in local px (base pin at origin). */
export const BJT_PATHS = {
  base: 'M0 0 L24 0',
  collector: 'M40 -40 L40 -18 L24 -6',
  emitter: 'M24 6 L40 18 L40 40',
}

export function transistorTransform(p: Part) {
  return `translate(${p.a.x * G} ${p.a.y * G}) rotate(${p.rot * 90}) scale(${p.props.mirror ? -1 : 1} 1)`
}

export function twoTerminalFrame(p: Part) {
  const ax = p.a.x * G
  const ay = p.a.y * G
  const dx = p.b.x * G - ax
  const dy = p.b.y * G - ay
  const len = Math.hypot(dx, dy)
  const deg = (Math.atan2(dy, dx) * 180) / Math.PI
  return { ax, ay, len, deg, transform: `translate(${ax} ${ay}) rotate(${deg})` }
}

/** Short value label shown next to a part on the board. */
export function partLabel(p: Part): string | null {
  switch (p.kind) {
    case 'battery':
      return si(num(p.props.voltage, 9), 'V')
    case 'ac':
      return `${si(num(p.props.amplitude, 9), 'V')} ${si(num(p.props.frequency, 1), 'Hz')}`
    case 'resistor':
      return si(num(p.props.resistance, 1000), 'Ω')
    case 'capacitor':
      return si(num(p.props.capacitance, 1e-4), 'F')
    case 'inductor':
      return si(num(p.props.inductance, 1), 'H')
    case 'lamp':
      return `${si(num(p.props.ratedVoltage, 6), 'V')} bulb`
    case 'npn':
      return 'NPN'
    case 'pnp':
      return 'PNP'
    default:
      return null
  }
}
