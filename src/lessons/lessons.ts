import { CATALOG } from '../sim/catalog'
import { normalizeWires } from '../sim/geometry'
import type { Part, PartKind, PartReading, PropValue } from '../sim/types'

export interface GoalCtx {
  parts: Part[]
  part: (id: string) => Part | undefined
  r: (id: string) => PartReading | undefined
  ofKind: (kind: PartKind) => { part: Part; r: PartReading }[]
  selectedId: string | null
  burned: Set<string>
  /** Scratch space that persists while the lesson is open. */
  mem: Record<string, unknown>
}

export interface Goal {
  id: string
  text: string
  check: (ctx: GoalCtx) => boolean
}

export interface Lesson {
  id: string
  title: string
  tagline: string
  intro: string[]
  build: () => Part[]
  goals: Goal[]
  takeaway: string
}

let seq = 0
const mk = (
  kind: PartKind,
  x1: number,
  y1: number,
  x2: number,
  y2: number,
  props: Record<string, PropValue> = {},
  id?: string,
  rot = 0,
): Part => ({
  id: id ?? `${kind}-l${seq++}`,
  kind,
  a: { x: x1, y: y1 },
  b: { x: x2, y: y2 },
  rot,
  props: { ...CATALOG[kind].defaults, ...props },
})
const w = (x1: number, y1: number, x2: number, y2: number) => mk('wire', x1, y1, x2, y2)
const transistor = (kind: 'npn' | 'pnp', x: number, y: number, id: string, props: Record<string, PropValue> = {}) =>
  mk(kind, x, y, x, y, props, id)

const near = (v: number | undefined, target: number, tol: number) =>
  v !== undefined && Math.abs(Math.abs(v) - target) <= tol
const amps = (ctx: GoalCtx, id: string) => Math.abs(ctx.r(id)?.current ?? 0)
const prop = (ctx: GoalCtx, id: string, key: string) => ctx.part(id)?.props[key]

/** Bright lamps that each see (nearly) the full battery voltage, i.e. are wired in parallel across it. */
const brightParallel = (c: GoalCtx, count: number) => {
  const lamps = c.ofKind('lamp')
  const bat = c.ofKind('battery')[0]
  if (lamps.length < count || !bat) return false
  return lamps.every((l) => l.r.brightness >= 0.8 && Math.abs(l.r.vab) >= 0.9 * Math.abs(bat.r.vab))
}

/** Battery on the left side of a rectangle spanning x0..x1, y0..y1. */
const batteryLoop = (x0: number, y0: number, y1: number, volts: number): Part[] => {
  const mid = (y0 + y1) / 2
  return [w(x0, y1, x0, mid + 2), mk('battery', x0, mid + 2, x0, mid - 2, { voltage: volts }, 'bat'), w(x0, mid - 2, x0, y0)]
}

export const LESSONS: Lesson[] = [
  {
    id: 'loop',
    title: 'Close the Loop',
    tagline: 'Batteries, switches & bulbs',
    intro: [
      'Electricity only flows around a complete loop. The battery pushes charge out of its + terminal, through the circuit, and back into its − terminal.',
      'Watch the glowing dots: they show current flowing. Wire colors show voltage — brighter and warmer means higher voltage.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 3),
      w(8, 6, 10, 6),
      mk('switch', 10, 6, 14, 6, { closed: false }, 'sw'),
      w(14, 6, 20, 6),
      w(20, 6, 20, 8),
      mk('lamp', 20, 8, 20, 12, { ratedVoltage: 6 }, 'lamp'),
      w(20, 12, 20, 14),
      w(20, 14, 8, 14),
    ],
    goals: [
      { id: 'close', text: 'Click the switch to complete the loop.', check: (c) => !!prop(c, 'sw', 'closed') && amps(c, 'lamp') > 1e-3 },
      {
        id: 'bright',
        text: 'Select the battery and raise its voltage until the bulb shines at 90%+ brightness.',
        check: (c) => (c.r('lamp')?.brightness ?? 0) >= 0.9,
      },
      { id: 'open', text: 'Open the switch again. Notice the current stops everywhere at once.', check: (c) => !prop(c, 'sw', 'closed') },
    ],
    takeaway: 'A circuit must be a closed loop. A switch simply opens or closes that loop.',
  },
  {
    id: 'ohm',
    title: "Ohm's Law",
    tagline: 'V = I × R',
    intro: [
      'A resistor limits current. Ohm\'s law ties it all together: current (I) = voltage (V) ÷ resistance (R).',
      'Select the resistor to see the live math. Use its slider, or type an exact value.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 9),
      w(8, 6, 12, 6),
      mk('resistor', 12, 6, 16, 6, { resistance: 1000 }, 'r1'),
      w(16, 6, 20, 6),
      w(20, 6, 20, 14),
      w(20, 14, 8, 14),
    ],
    goals: [
      { id: 'half', text: 'Make exactly 4.5 mA flow (hint: double the resistance).', check: (c) => near(amps(c, 'r1'), 4.5e-3, 0.15e-3) },
      {
        id: 'twenty',
        text: 'Now set the battery to 5 V and make 20 mA flow. What resistance did you need?',
        check: (c) => near(Number(prop(c, 'bat', 'voltage')), 5, 0.05) && near(amps(c, 'r1'), 20e-3, 0.6e-3),
      },
      {
        id: 'series',
        text: 'Add a second resistor in the loop (drop it on a wire). Both carry the same current!',
        check: (c) => {
          const rs = c.ofKind('resistor')
          if (rs.length < 2) return false
          const currents = rs.map((x) => Math.abs(x.r.current))
          const lo = Math.min(...currents)
          return lo > 1e-4 && Math.max(...currents) - lo < lo * 0.02
        },
      },
    ],
    takeaway: 'Double the resistance → half the current. Double the voltage → double the current.',
  },
  {
    id: 'led',
    title: 'LEDs Need Protection',
    tagline: 'Current-limiting resistors',
    intro: [
      'LEDs are diodes that glow. Unlike bulbs they have almost no resistance once they turn on, so the current can run away and destroy them.',
      'A resistor in series keeps the current safe. For most LEDs, 10–20 mA is perfect and above ~30 mA is trouble.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 9),
      w(8, 6, 12, 6),
      mk('resistor', 12, 6, 16, 6, { resistance: 10000 }, 'r1'),
      w(16, 6, 20, 6),
      mk('led', 20, 6, 20, 10, { color: 'red' }, 'led'),
      w(20, 10, 20, 14),
      w(20, 14, 8, 14),
    ],
    goals: [
      { id: 'bright', text: 'The LED is dim. Lower the resistance to make it glow brightly.', check: (c) => (c.r('led')?.brightness ?? 0) >= 0.5 },
      { id: 'burn', text: 'Go too far: burn out the LED! (It\'s fine — we have plenty.)', check: (c) => c.burned.has('led') },
      {
        id: 'safe',
        text: 'Hit "Repair" and pick a resistor that gives a safe 10–25 mA.',
        check: (c) => !c.part('led')?.broken && amps(c, 'led') >= 10e-3 && amps(c, 'led') <= 25e-3,
      },
    ],
    takeaway: 'Resistor = (Vsupply − V_LED) ÷ I. For 9 V and a red LED at 15 mA: (9 − 1.8) ÷ 0.015 ≈ 480 Ω.',
  },
  {
    id: 'parallel',
    title: 'Series vs Parallel',
    tagline: 'Sharing voltage or sharing current',
    intro: [
      'These two bulbs are in series: one after the other. They share the battery\'s voltage, so each only gets half and glows dimly.',
      'In parallel, each bulb gets its own path straight across the battery and the full voltage.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 6),
      w(8, 6, 10, 6),
      mk('lamp', 10, 6, 14, 6, { ratedVoltage: 6 }, 'lamp1'),
      mk('lamp', 14, 6, 18, 6, { ratedVoltage: 6 }, 'lamp2'),
      w(18, 6, 20, 6),
      w(20, 6, 20, 14),
      w(20, 14, 8, 14),
    ],
    goals: [
      {
        id: 'parallel',
        text: 'Rewire the bulbs so both shine at 80%+ brightness.',
        check: (c) => {
          return brightParallel(c, 2)
        },
      },
      {
        id: 'three',
        text: 'Add a third bulb in parallel. Each stays bright, but the battery works harder.',
        check: (c) => {
          return brightParallel(c, 3)
        },
      },
    ],
    takeaway: 'Series parts share voltage and carry the same current. Parallel parts share voltage equally and split the current.',
  },
  {
    id: 'divider',
    title: 'Voltage Divider',
    tagline: 'Making any voltage you want',
    intro: [
      'Two resistors in series split the battery voltage in proportion to their resistance. The point between them sits at an in-between voltage.',
      'Vout = Vin × R2 ÷ (R1 + R2). Hover the junction to read its voltage.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 9),
      w(8, 6, 20, 6),
      mk('resistor', 20, 6, 20, 10, { resistance: 10000 }, 'r1'),
      mk('resistor', 20, 10, 20, 14, { resistance: 10000 }, 'r2'),
      w(20, 14, 8, 14),
    ],
    goals: [
      { id: 'three', text: 'Make the voltage across the bottom resistor (R2) 3.0 V.', check: (c) => near(c.r('r2')?.vab, 3, 0.1) },
      { id: 'six', text: 'Now make it 6.0 V.', check: (c) => near(c.r('r2')?.vab, 6, 0.1) },
      {
        id: 'efficient',
        text: 'Keep 6 V but draw less than 0.1 mA from the battery (same ratio, bigger resistors).',
        check: (c) => near(c.r('r2')?.vab, 6, 0.1) && amps(c, 'r2') < 1e-4,
      },
    ],
    takeaway: 'Only the ratio of the resistors sets the output voltage; their size sets how much current is wasted.',
  },
  {
    id: 'capacitor',
    title: 'Capacitors Store Charge',
    tagline: 'Charging, holding, discharging',
    intro: [
      'A capacitor fills up with charge like a tiny rechargeable tank. Through a resistor it charges gradually — the time constant τ = R × C sets the pace.',
      'Here τ = 1 kΩ × 1000 µF = 1 second. Then you can use the stored energy to flash an LED.',
    ],
    build: () => [
      ...batteryLoop(6, 6, 14, 9),
      w(6, 6, 8, 6),
      mk('switch', 8, 6, 12, 6, { closed: false }, 'swc'),
      mk('resistor', 12, 6, 16, 6, { resistance: 1000 }, 'rc'),
      w(16, 6, 18, 6),
      w(18, 6, 18, 8),
      mk('capacitor', 18, 8, 18, 12, { capacitance: 1000e-6, rating: 16 }, 'cap'),
      w(18, 12, 18, 14),
      w(18, 14, 6, 14),
      w(18, 6, 22, 6),
      mk('switch', 22, 6, 26, 6, { closed: false }, 'swd'),
      w(26, 6, 28, 6),
      mk('led', 28, 6, 28, 10, { color: 'green' }, 'led'),
      mk('resistor', 28, 10, 28, 14, { resistance: 220 }, 'rd'),
      w(28, 14, 18, 14),
    ],
    goals: [
      { id: 'charge', text: 'Close the left switch and watch the capacitor charge above 8 V.', check: (c) => !c.part('cap')?.broken && Math.abs(c.r('cap')?.vab ?? 0) > 8 },
      {
        id: 'hold',
        text: 'Open the left switch. The capacitor holds its charge!',
        check: (c) => !prop(c, 'swc', 'closed') && Math.abs(c.r('cap')?.vab ?? 0) > 7,
      },
      {
        id: 'flash',
        text: 'Close the right switch to light the LED with stored energy.',
        check: (c) => !prop(c, 'swc', 'closed') && !!prop(c, 'swd', 'closed') && amps(c, 'led') > 2e-3,
      },
    ],
    takeaway: 'Capacitors charge and discharge exponentially: about 63% of the way in one time constant, ~99% in five.',
  },
  {
    id: 'diode',
    title: 'Diodes: One-Way Streets',
    tagline: 'Forward bias, reverse bias, rectifying AC',
    intro: [
      'A diode only lets current flow from its anode (triangle) to its cathode (bar). Forward-biased it drops about 0.7 V; reversed, it blocks almost completely.',
    ],
    build: () => [
      ...batteryLoop(8, 6, 14, 6),
      w(8, 6, 12, 6),
      mk('diode', 12, 6, 16, 6, {}, 'd1'),
      w(16, 6, 20, 6),
      w(20, 6, 20, 8),
      mk('lamp', 20, 8, 20, 12, { ratedVoltage: 6 }, 'lamp'),
      w(20, 12, 20, 14),
      w(20, 14, 8, 14),
    ],
    goals: [
      { id: 'inspect', text: 'Select the diode and find its forward voltage drop (~0.7 V).', check: (c) => c.selectedId === 'd1' },
      {
        id: 'flip',
        text: 'Flip the diode around (Flip button or F key). The bulb goes dark.',
        check: (c) => amps(c, 'd1') < 1e-6 && Math.abs(c.r('d1')?.vab ?? 0) > 1,
      },
      {
        id: 'ac',
        text: 'Replace the battery with an AC Generator. The diode only passes half of each wave.',
        check: (c) => {
          if (c.ofKind('ac').length === 0 || c.ofKind('diode').length === 0) return false
          const d = c.ofKind('diode')[0]
          if (d.r.current > 1e-3) c.mem.fwd = true
          if (Math.abs(d.r.current) < 1e-6 && Math.abs(d.r.vab) > 1) c.mem.rev = true
          return !!c.mem.fwd && !!c.mem.rev
        },
      },
    ],
    takeaway: 'Diodes steer current. Turning AC into DC (rectification) is their most famous job.',
  },
  {
    id: 'transistor',
    title: 'The Transistor Switch',
    tagline: 'A small current controls a big one',
    intro: [
      'A transistor is a valve controlled by electricity. A trickle of current into the base allows β times as much current to flow from collector to emitter.',
      'Here a switch feeds the base through a 10 kΩ resistor, and the transistor drives an LED.',
    ],
    build: () => [
      w(4, 16, 4, 12),
      mk('battery', 4, 12, 4, 8, { voltage: 9 }, 'bat'),
      w(4, 8, 4, 4),
      w(4, 4, 18, 4),
      mk('switch', 8, 4, 8, 8, { closed: false }, 'sw'),
      mk('resistor', 8, 8, 8, 12, { resistance: 10000 }, 'rb'),
      w(8, 12, 8, 14),
      w(8, 14, 16, 14),
      mk('resistor', 18, 4, 18, 8, { resistance: 470 }, 'rl'),
      mk('led', 18, 8, 18, 12, { color: 'blue' }, 'led'),
      transistor('npn', 16, 14, 'q1'),
      w(18, 16, 18, 18),
      w(18, 18, 4, 18),
      w(4, 18, 4, 16),
    ],
    goals: [
      { id: 'on', text: 'Close the switch: a tiny base current turns the LED on.', check: (c) => amps(c, 'led') > 5e-3 },
      {
        id: 'gain',
        text: 'Select the transistor and compare base current to collector current.',
        check: (c) => c.selectedId === 'q1' && amps(c, 'led') > 1e-3,
      },
      {
        id: 'dim',
        text: 'Starve the base: raise the base resistor until the LED current is between 2 and 8 mA.',
        check: (c) => amps(c, 'led') >= 2e-3 && amps(c, 'led') <= 8e-3,
      },
    ],
    takeaway: 'Saturated, a transistor acts like a closed switch. With less base current it amplifies: Ic ≈ β × Ib.',
  },
  {
    id: 'blinker',
    title: 'Grand Finale: The Blinker',
    tagline: 'Two transistors + two capacitors = oscillator',
    intro: [
      'This classic astable multivibrator uses two transistors that keep switching each other off through capacitors. The LEDs take turns flashing — forever.',
      'Each half-cycle lasts about 0.7 × R × C, where R is a base resistor and C a capacitor.',
    ],
    build: () => [
      w(4, 24, 4, 15),
      mk('battery', 4, 15, 4, 11, { voltage: 9 }, 'bat'),
      w(4, 11, 4, 2),
      w(4, 2, 28, 2),
      w(4, 24, 24, 24),
      mk('resistor', 8, 2, 8, 6, { resistance: 47000 }, 'rb1'),
      w(8, 6, 8, 18),
      w(8, 18, 10, 18),
      mk('resistor', 28, 2, 28, 6, { resistance: 51000 }, 'rb2'),
      w(28, 6, 28, 18),
      w(28, 18, 26, 18),
      mk('resistor', 12, 2, 12, 6, { resistance: 470 }, 'rc1'),
      mk('led', 12, 6, 12, 10, { color: 'red' }, 'led1'),
      w(12, 10, 12, 16),
      mk('resistor', 24, 2, 24, 6, { resistance: 470 }, 'rc2'),
      mk('led', 24, 6, 24, 10, { color: 'blue' }, 'led2'),
      w(24, 10, 24, 16),
      transistor('npn', 10, 18, 'q1'),
      transistor('npn', 26, 18, 'q2', { mirror: true }),
      w(12, 20, 12, 24),
      w(24, 20, 24, 24),
      mk('capacitor', 12, 12, 16, 12, { capacitance: 10e-6 }, 'c1'),
      w(16, 12, 22, 18),
      w(22, 18, 26, 18),
      mk('capacitor', 24, 12, 20, 12, { capacitance: 10e-6 }, 'c2'),
      w(20, 12, 14, 18),
      w(14, 18, 10, 18),
    ],
    goals: [
      {
        id: 'blink',
        text: 'Watch both LEDs take turns lighting up.',
        check: (c) => {
          if (amps(c, 'led1') > 5e-3 && amps(c, 'led2') < 1e-3) c.mem.a = true
          if (amps(c, 'led2') > 5e-3 && amps(c, 'led1') < 1e-3) c.mem.b = true
          return !!c.mem.a && !!c.mem.b
        },
      },
      {
        id: 'faster',
        text: 'Make it blink faster: shrink both capacitors to 4.7 µF or less.',
        check: (c) => c.ofKind('capacitor').length >= 2 && c.ofKind('capacitor').every((x) => Number(x.part.props.capacitance) <= 4.8e-6),
      },
      {
        id: 'slower',
        text: 'Make it blink slowly: raise both base resistors above 100 kΩ.',
        check: (c) => Number(prop(c, 'rb1', 'resistance')) > 1e5 && Number(prop(c, 'rb2', 'resistance')) > 1e5,
      },
    ],
    takeaway: 'Feedback + delay = oscillation. The same idea makes clocks tick inside every computer.',
  },
]

export const buildLesson = (lesson: Lesson) => normalizeWires(lesson.build())
