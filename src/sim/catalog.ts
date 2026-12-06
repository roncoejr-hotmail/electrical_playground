import type { PartKind, PropValue } from './types'

export interface PropSpec {
  key: string
  label: string
  type: 'range' | 'select' | 'toggle'
  min?: number
  max?: number
  step?: number
  log?: boolean
  unit?: string
  options?: { value: string; label: string }[]
}

export type Category = 'Power' | 'Wiring' | 'Passive' | 'Semiconductors'

export interface PartInfo {
  kind: PartKind
  name: string
  category: Category
  placement: 'drag' | 'click'
  hotkey?: string
  defaults: Record<string, PropValue>
  props: PropSpec[]
  summary: string
  analogy: string
  formula?: string
  tips: string[]
}

export interface LedColor {
  value: string
  label: string
  vf: number
  hex: string
}

export const LED_COLORS: LedColor[] = [
  { value: 'red', label: 'Red', vf: 1.8, hex: '#ff3b4e' },
  { value: 'orange', label: 'Orange', vf: 2.0, hex: '#ff8a1f' },
  { value: 'yellow', label: 'Yellow', vf: 2.1, hex: '#ffe23b' },
  { value: 'green', label: 'Green', vf: 2.2, hex: '#3bff7a' },
  { value: 'blue', label: 'Blue', vf: 3.0, hex: '#3b8bff' },
  { value: 'white', label: 'White', vf: 3.1, hex: '#f4f7ff' },
]

export const ledColor = (value: PropValue | undefined): LedColor =>
  LED_COLORS.find((c) => c.value === value) ?? LED_COLORS[0]

export const LAMP_POWER = 0.5
export const LED_MAX_CURRENT = 0.03

export const CATALOG: Record<PartKind, PartInfo> = {
  battery: {
    kind: 'battery',
    name: 'Battery',
    category: 'Power',
    placement: 'drag',
    defaults: { voltage: 9 },
    props: [{ key: 'voltage', label: 'Voltage', type: 'range', min: 0, max: 24, step: 0.1, unit: 'V' }],
    summary:
      'A battery pushes charge around a circuit. Its voltage is the "pressure" difference between the + terminal (long plate) and the − terminal (short plate).',
    analogy: 'Like a water pump that lifts water up a hill so it can flow back down through the circuit.',
    formula: 'P = V × I (power delivered)',
    tips: [
      'Current only flows when there is a complete loop from + back to −.',
      'Connecting + straight to − is a short circuit: huge current, hot battery!',
    ],
  },
  ac: {
    kind: 'ac',
    name: 'AC Generator',
    category: 'Power',
    placement: 'drag',
    defaults: { amplitude: 9, frequency: 1 },
    props: [
      { key: 'amplitude', label: 'Peak voltage', type: 'range', min: 0, max: 24, step: 0.1, unit: 'V' },
      { key: 'frequency', label: 'Frequency', type: 'range', min: 0.1, max: 50, log: true, unit: 'Hz' },
    ],
    summary:
      'An alternating-current source whose voltage swings smoothly between +peak and −peak, reversing the direction of current many times per second.',
    analogy: 'A pump that keeps reversing direction, sloshing water back and forth.',
    formula: 'V(t) = Vpeak × sin(2π f t)',
    tips: [
      'Wall outlets are AC (50–60 Hz). Here it is slowed down so you can watch it.',
      'Pair it with a diode to see rectification: only half the wave gets through.',
    ],
  },
  ground: {
    kind: 'ground',
    name: 'Ground',
    category: 'Power',
    placement: 'click',
    defaults: {},
    props: [],
    summary:
      'Ground is the 0 V reference point. Every voltage in the circuit is measured relative to it. It does not supply or absorb current by itself.',
    analogy: 'Sea level — we measure every height relative to it.',
    tips: ['If you skip ground, the simulator picks a battery − terminal as 0 V for you.'],
  },
  wire: {
    kind: 'wire',
    name: 'Wire',
    category: 'Wiring',
    placement: 'drag',
    hotkey: 'w',
    defaults: {},
    props: [],
    summary: 'A wire connects points so they share the same voltage. Its color shows that voltage; moving dots show current.',
    analogy: 'A wide, frictionless pipe.',
    tips: ['Drop a part\'s pin onto the middle of a wire to connect it.', 'Wires that just cross do not connect.'],
  },
  switch: {
    kind: 'switch',
    name: 'Switch',
    category: 'Wiring',
    placement: 'drag',
    defaults: { closed: false },
    props: [{ key: 'closed', label: 'Closed', type: 'toggle' }],
    summary: 'A switch opens or closes a gap in the circuit. Closed = current can flow, open = the loop is broken.',
    analogy: 'A valve in the pipe.',
    tips: ['Click a switch on the board to flip it.'],
  },
  resistor: {
    kind: 'resistor',
    name: 'Resistor',
    category: 'Passive',
    placement: 'drag',
    defaults: { resistance: 1000, rating: 0.25 },
    props: [
      { key: 'resistance', label: 'Resistance', type: 'range', min: 1, max: 1e6, log: true, unit: 'Ω' },
      {
        key: 'rating',
        label: 'Power rating',
        type: 'select',
        options: [
          { value: '0.125', label: '⅛ W' },
          { value: '0.25', label: '¼ W' },
          { value: '0.5', label: '½ W' },
          { value: '1', label: '1 W' },
          { value: '5', label: '5 W' },
        ],
      },
    ],
    summary:
      'A resistor limits how much current flows. The bigger the resistance (measured in ohms, Ω), the smaller the current for the same voltage.',
    analogy: 'A narrow section of pipe that restricts the flow.',
    formula: 'Ohm\'s law: V = I × R     Power: P = I² × R',
    tips: [
      'Resistors turn electrical energy into heat. Too much power and they burn!',
      'In series resistances add: R = R₁ + R₂. In parallel: 1/R = 1/R₁ + 1/R₂.',
    ],
  },
  capacitor: {
    kind: 'capacitor',
    name: 'Capacitor',
    category: 'Passive',
    placement: 'drag',
    defaults: { capacitance: 100e-6, rating: 16 },
    props: [
      { key: 'capacitance', label: 'Capacitance', type: 'range', min: 1e-9, max: 0.01, log: true, unit: 'F' },
      { key: 'rating', label: 'Voltage rating', type: 'range', min: 5, max: 50, step: 1, unit: 'V' },
    ],
    summary:
      'A capacitor stores energy as electric charge on two plates separated by an insulator. It charges up gradually through a resistor and can release that energy later.',
    analogy: 'A rubber membrane stretched across a pipe: water pushes it until the pressure balances.',
    formula: 'Q = C × V     Energy = ½ C V²     Time constant τ = R × C',
    tips: [
      'After one time constant (τ = R×C) a capacitor reaches ~63% of the supply voltage.',
      'Exceed its voltage rating and it pops!',
    ],
  },
  inductor: {
    kind: 'inductor',
    name: 'Inductor',
    category: 'Passive',
    placement: 'drag',
    defaults: { inductance: 1 },
    props: [{ key: 'inductance', label: 'Inductance', type: 'range', min: 0.001, max: 10, log: true, unit: 'H' }],
    summary:
      'An inductor is a coil of wire that stores energy in a magnetic field. It resists changes in current: current ramps up slowly and does not want to stop.',
    analogy: 'A heavy water wheel — hard to get spinning, hard to stop.',
    formula: 'V = L × dI/dt     Energy = ½ L I²     τ = L / R',
    tips: ['Open a switch on a current-carrying inductor and it fights back with a voltage spike.'],
  },
  lamp: {
    kind: 'lamp',
    name: 'Light Bulb',
    category: 'Passive',
    placement: 'drag',
    defaults: { ratedVoltage: 6 },
    props: [{ key: 'ratedVoltage', label: 'Rated voltage', type: 'range', min: 1.5, max: 24, step: 0.5, unit: 'V' }],
    summary:
      'An incandescent bulb is a thin filament that glows when current heats it. It is rated for a voltage; at that voltage it uses 0.5 W and shines at full brightness.',
    analogy: 'A water wheel that spins faster the more flow passes through.',
    formula: 'R = V²rated / P     Brightness ∝ power',
    tips: ['Too much voltage and the filament melts.'],
  },
  diode: {
    kind: 'diode',
    name: 'Diode',
    category: 'Semiconductors',
    placement: 'drag',
    defaults: {},
    props: [],
    summary:
      'A diode lets current flow in only one direction — from anode (triangle side) to cathode (bar side). Forward-biased it drops about 0.7 V; reversed it blocks.',
    analogy: 'A one-way check valve.',
    formula: 'I = Is × (e^(V / Vt) − 1)',
    tips: ['Use diodes to protect circuits from batteries inserted backwards.', 'Four diodes make a bridge rectifier that turns AC into DC.'],
  },
  led: {
    kind: 'led',
    name: 'LED',
    category: 'Semiconductors',
    placement: 'drag',
    defaults: { color: 'red' },
    props: [
      {
        key: 'color',
        label: 'Color',
        type: 'select',
        options: LED_COLORS.map((c) => ({ value: c.value, label: `${c.label} (${c.vf} V)` })),
      },
    ],
    summary:
      'A Light-Emitting Diode glows when current flows from anode to cathode. Each color needs a different forward voltage. LEDs need a resistor to limit current or they burn out.',
    analogy: 'A one-way valve that sparkles when water flows through it.',
    formula: 'R = (Vsupply − Vf) / I     (aim for 10–20 mA)',
    tips: ['More than ~30 mA will destroy a typical LED.', 'Blue and white LEDs need about 3 V to light at all.'],
  },
  npn: {
    kind: 'npn',
    name: 'NPN Transistor',
    category: 'Semiconductors',
    placement: 'click',
    defaults: { beta: 100, mirror: false },
    props: [
      { key: 'beta', label: 'Gain (β)', type: 'range', min: 10, max: 500, step: 1 },
      { key: 'mirror', label: 'Mirror', type: 'toggle' },
    ],
    summary:
      'A transistor is an electrically controlled valve. A small current into the Base lets a much bigger current flow from Collector to Emitter (arrow points out).',
    analogy: 'A small hand on a lever that controls a big floodgate.',
    formula: 'Ic ≈ β × Ib   (until it saturates)',
    tips: [
      'Base needs about 0.7 V above the emitter to turn on.',
      'Always use a base resistor to limit base current.',
      'Fully on = saturation (acts like a closed switch). Off = cutoff.',
    ],
  },
  pnp: {
    kind: 'pnp',
    name: 'PNP Transistor',
    category: 'Semiconductors',
    placement: 'click',
    defaults: { beta: 100, mirror: false },
    props: [
      { key: 'beta', label: 'Gain (β)', type: 'range', min: 10, max: 500, step: 1 },
      { key: 'mirror', label: 'Mirror', type: 'toggle' },
    ],
    summary:
      'The mirror image of an NPN. Pulling current out of the Base lets current flow from Emitter (arrow points in) to Collector. Usually placed on the + side of a load.',
    analogy: 'A floodgate that opens when you pull its lever down.',
    formula: 'Ic ≈ β × Ib',
    tips: ['Turn it on by pulling the base about 0.7 V below the emitter.'],
  },
}

export const PALETTE: { category: Category; kinds: PartKind[] }[] = [
  { category: 'Power', kinds: ['battery', 'ac', 'ground'] },
  { category: 'Wiring', kinds: ['wire', 'switch'] },
  { category: 'Passive', kinds: ['resistor', 'capacitor', 'inductor', 'lamp'] },
  { category: 'Semiconductors', kinds: ['diode', 'led', 'npn', 'pnp'] },
]

export const num = (v: PropValue | undefined, fallback: number) => {
  const n = typeof v === 'string' ? parseFloat(v) : typeof v === 'number' ? v : NaN
  return Number.isFinite(n) ? n : fallback
}
