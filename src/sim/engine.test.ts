import { describe, expect, it } from 'vitest'
import { buildLesson, LESSONS } from '../lessons/lessons'
import { CATALOG } from './catalog'
import { Simulator } from './engine'
import { normalizeWires } from './geometry'
import type { Part, PartKind, PropValue } from './types'

let n = 0
const mk = (kind: PartKind, x1: number, y1: number, x2: number, y2: number, props: Record<string, PropValue> = {}, id?: string): Part => ({
  id: id ?? `${kind}${n++}`,
  kind,
  a: { x: x1, y: y1 },
  b: { x: x2, y: y2 },
  rot: 0,
  props: { ...CATALOG[kind].defaults, ...props },
})

/** Battery (a=-, b=+) on the left, `top` parts from (0,0) to (4,0) then wire back down. */
const loop = (volts: number, top: Part[]): Part[] => [
  mk('battery', 0, 4, 0, 0, { voltage: volts }, 'bat'),
  ...top,
  mk('wire', 8, 0, 8, 4),
  mk('wire', 8, 4, 0, 4),
]

const run = (parts: Part[], seconds: number, dt = 1e-3) => {
  const sim = new Simulator()
  sim.setCircuit(parts)
  const burned: string[] = []
  for (let t = 0; t < seconds; t += dt) burned.push(...sim.step(dt))
  return { sim, burned }
}

describe('Simulator', () => {
  it("obeys Ohm's law", () => {
    const { sim } = run(loop(9, [mk('resistor', 0, 0, 8, 0, { resistance: 1000 }, 'r')]), 0.01)
    expect(sim.readings.get('r')!.current).toBeCloseTo(9 / 1000.2, 5)
  })

  it('divides voltage between series resistors', () => {
    const parts = loop(9, [mk('resistor', 0, 0, 4, 0, { resistance: 2000 }, 'r1'), mk('resistor', 4, 0, 8, 0, { resistance: 1000 }, 'r2')])
    const { sim } = run(parts, 0.01)
    expect(Math.abs(sim.readings.get('r2')!.vab)).toBeCloseTo(3, 2)
  })

  it('drops ~0.7 V across a forward diode and blocks in reverse', () => {
    const fwd = run(loop(5, [mk('diode', 0, 0, 4, 0, {}, 'd'), mk('resistor', 4, 0, 8, 0, { resistance: 1000 })]), 0.01).sim
    const vd = fwd.readings.get('d')!.vab
    expect(vd).toBeGreaterThan(0.6)
    expect(vd).toBeLessThan(0.8)
    const rev = run(loop(5, [mk('diode', 4, 0, 0, 0, {}, 'd'), mk('resistor', 4, 0, 8, 0, { resistance: 1000 })]), 0.01).sim
    expect(Math.abs(rev.readings.get('d')!.current)).toBeLessThan(1e-9)
  })

  it('gives LEDs their color-specific forward voltage', () => {
    for (const [color, vf] of [
      ['red', 1.8],
      ['blue', 3.0],
    ] as const) {
      const { sim } = run(loop(9, [mk('resistor', 0, 0, 4, 0, { resistance: 470 }), mk('led', 4, 0, 8, 0, { color }, 'led')]), 0.01)
      const r = sim.readings.get('led')!
      expect(r.vab).toBeGreaterThan(vf - 0.15)
      expect(r.vab).toBeLessThan(vf + 0.15)
      expect(r.brightness).toBeGreaterThan(0.5)
    }
  })

  it('burns out an LED without a resistor', () => {
    const { burned } = run(loop(9, [mk('led', 0, 0, 8, 0, {}, 'led')]), 1)
    expect(burned).toContain('led')
  })

  it('charges a capacitor with time constant RC', () => {
    const parts = loop(10, [mk('resistor', 0, 0, 4, 0, { resistance: 1000 }), mk('capacitor', 4, 0, 8, 0, { capacitance: 1e-3, rating: 50 }, 'c')])
    const { sim } = run(parts, 1, 1e-3)
    expect(Math.abs(sim.readings.get('c')!.vab)).toBeGreaterThan(6.1)
    expect(Math.abs(sim.readings.get('c')!.vab)).toBeLessThan(6.5)
  })

  it('ramps inductor current with time constant L/R', () => {
    const parts = loop(10, [mk('resistor', 0, 0, 4, 0, { resistance: 100 }), mk('inductor', 4, 0, 8, 0, { inductance: 1 }, 'l')])
    const { sim } = run(parts, 0.01, 1e-4)
    expect(sim.readings.get('l')!.current).toBeGreaterThan(0.06)
    expect(sim.readings.get('l')!.current).toBeLessThan(0.065)
  })

  it('switches an LED with an NPN transistor', () => {
    const lesson = LESSONS.find((l) => l.id === 'transistor')!
    const parts = buildLesson(lesson)
    const off = run(parts, 0.05).sim
    expect(Math.abs(off.readings.get('led')!.current)).toBeLessThan(1e-6)
    const on = parts.map((p) => (p.id === 'sw' ? { ...p, props: { ...p.props, closed: true } } : p))
    const sim = run(on, 0.05).sim
    const ic = sim.readings.get('q1')!.current
    const ib = sim.readings.get('q1')!.currents[0]
    expect(ic).toBeGreaterThan(5e-3)
    expect(ib).toBeLessThan(1e-3)
    expect(sim.converged).toBe(true)
  })

  it('makes the blinker oscillate', () => {
    const lesson = LESSONS.find((l) => l.id === 'blinker')!
    const sim = new Simulator()
    sim.setCircuit(buildLesson(lesson))
    let flips = 0
    let last = ''
    const burned: string[] = []
    for (let i = 0; i < 8000; i++) {
      burned.push(...sim.step(5e-4))
      const a = sim.readings.get('led1')!.current
      const b = sim.readings.get('led2')!.current
      const state = a > 5e-3 && b < 1e-3 ? 'A' : b > 5e-3 && a < 1e-3 ? 'B' : last
      if (state !== last && last) flips++
      last = state
    }
    expect(burned).toEqual([])
    expect(flips).toBeGreaterThanOrEqual(4)
  })

  it('lights a bulb from an AC source through a diode only half the time', () => {
    const parts: Part[] = [
      mk('ac', 0, 4, 0, 0, { amplitude: 9, frequency: 1 }),
      mk('diode', 0, 0, 4, 0, {}, 'd'),
      mk('lamp', 4, 0, 8, 0, {}, 'lamp'),
      mk('wire', 8, 0, 8, 4),
      mk('wire', 8, 4, 0, 4),
    ]
    const sim = new Simulator()
    sim.setCircuit(parts)
    let on = 0
    let total = 0
    for (let i = 0; i < 2000; i++) {
      sim.step(1e-3)
      total++
      if (sim.readings.get('lamp')!.current > 1e-3) on++
    }
    expect(on / total).toBeGreaterThan(0.35)
    expect(on / total).toBeLessThan(0.5)
  })
})

describe('normalizeWires', () => {
  it('splits a wire where a pin lands on it', () => {
    const parts = normalizeWires([mk('wire', 0, 0, 10, 0), mk('resistor', 4, 0, 4, 4)])
    expect(parts.filter((p) => p.kind === 'wire')).toHaveLength(2)
  })

  it('builds every lesson circuit without errors', () => {
    for (const lesson of LESSONS) {
      const { sim } = run(buildLesson(lesson), 0.05)
      expect(sim.converged).toBe(true)
    }
  })

  it('keeps the blinker intact at the workbench timestep', () => {
    expect(run(buildLesson(LESSONS.find((l) => l.id === 'blinker')!), 2, 5e-4).burned).toEqual([])
  })

  it('converges while a capacitor charges next to an open-switch branch', () => {
    const lesson = LESSONS.find((l) => l.id === 'capacitor')!
    const parts = buildLesson(lesson).map((p) => (p.id === 'swc' ? { ...p, props: { ...p.props, closed: true } } : p))
    const sim = new Simulator()
    sim.setCircuit(parts)
    let failed = 0
    for (let i = 0; i < 2000; i++) {
      sim.step(5e-4)
      if (!sim.converged) failed++
    }
    expect(failed).toBeLessThan(100)
    expect(Math.abs(sim.readings.get('cap')!.vab)).toBeGreaterThan(5)
  })

  it('keeps a fast blinker intact when Newton fails mid-transition', () => {
    for (const capacitance of [0.47e-6, 1e-6]) {
      const parts = buildLesson(LESSONS.find((l) => l.id === 'blinker')!).map((p) =>
        p.kind === 'capacitor' ? { ...p, props: { ...p.props, capacitance } } : p,
      )
      expect(run(parts, 2, 5e-4).burned).toEqual([])
    }
  })

  it('pins a newly grounded node to 0 V', () => {
    const parts = loop(9, [mk('resistor', 0, 0, 4, 0, { resistance: 1000 }, 'r1'), mk('resistor', 4, 0, 8, 0, { resistance: 1000 }, 'r2')])
    const { sim } = run(parts, 0.01)
    sim.setCircuit([...parts, mk('ground', 4, 0, 4, 0)])
    expect(sim.nodeVoltage({ x: 4, y: 0 })).toBe(0)
    sim.step(1e-3)
    expect(sim.readings.get('r2')!.terminalV[0]).toBe(0)
  })

  it('discharges a capacitor when it is repaired', () => {
    const cap = mk('capacitor', 0, 0, 8, 0, { capacitance: 1e-6, rating: 16 }, 'c')
    const parts = loop(24, [cap])
    const { sim, burned } = run(parts, 0.01)
    expect(burned).toContain('c')
    const repaired = [{ ...cap, broken: false }, mk('wire', 8, 0, 8, 4), mk('wire', 8, 4, 0, 4), mk('resistor', 0, 4, 0, 0, { resistance: 1000 })]
    sim.setCircuit(repaired)
    const after: string[] = []
    for (let i = 0; i < 10; i++) after.push(...sim.step(1e-3))
    expect(after).toEqual([])
  })
})

describe('lesson goals and parsing', () => {
  it('does not pass the parallel lesson by over-driving the series bulbs', async () => {
    const { parseSI } = await import('../format')
    expect(parseSI('4,7k')).toBeNull()
    expect(parseSI('4.7kΩ')).toBe(4700)
    const lesson = LESSONS.find((l) => l.id === 'parallel')!
    const parts = buildLesson(lesson).map((p) => (p.id === 'bat' ? { ...p, props: { ...p.props, voltage: 12 } } : p))
    const { sim } = run(parts, 0.05)
    const goal = lesson.goals.find((g) => g.id === 'parallel')!
    const ctx = {
      parts,
      readings: sim.readings,
      selectedId: null,
      burned: new Set<string>(),
      mem: {},
      part: (id: string) => parts.find((p) => p.id === id),
      r: (id: string) => sim.readings.get(id),
      ofKind: (kind: PartKind) => parts.filter((p) => p.kind === kind && sim.readings.has(p.id)).map((p) => ({ part: p, r: sim.readings.get(p.id)! })),
    }
    expect(goal.check(ctx as never)).toBe(false)
  })
})

