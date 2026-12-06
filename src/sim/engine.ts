import { LAMP_POWER, LED_MAX_CURRENT, ledColor, num } from './catalog'
import { terminals } from './geometry'
import { solveLinear } from './linalg'
import type { Part, PartReading, Pt } from './types'
import { ptKey } from './types'

const VT = 0.025852
const GMIN = 1e-12
const WIRE_R = 1e-3
const SWITCH_ON_R = 0.01
const OPEN_G = 1e-10
const SOURCE_R = 0.2
const DIODE_IS = 1e-14
const BJT_IS = 1e-14
const BETA_R = 1
const THERMAL_TAU = 0.25
const MAX_SUBSTEP_DEPTH = 2
const VNTOL = 1e-6
const RELTOL = 1e-4
const SUBSTEPS = 4
export const SHORT_CIRCUIT_AMPS = 3

interface DevState {
  vprev: number
  iprev: number
  vd: number
  vbe: number
  vbc: number
  heat: number
}

const freshState = (): DevState => ({ vprev: 0, iprev: 0, vd: 0, vbe: 0, vbc: 0, heat: 0 })

/** exp(x) with a linear continuation beyond x = 80 to avoid overflow; returns [value, derivative]. */
function safeExp(x: number): [number, number] {
  if (x > 80) {
    const e = Math.exp(80)
    return [e * (1 + x - 80), e]
  }
  const e = Math.exp(x)
  return [e, e]
}

/** SPICE-style junction voltage limiting for Newton-Raphson stability. */
function pnjlim(vnew: number, vold: number, vt: number, vcrit: number): number {
  if (vnew > vcrit && Math.abs(vnew - vold) > 2 * vt) {
    if (vold > 0) {
      const arg = 1 + (vnew - vold) / vt
      return arg > 0 ? vold + vt * Math.log(arg) : vcrit
    }
    return vt * Math.log(vnew / vt)
  }
  return vnew
}

interface DiodeParams {
  is: number
  nvt: number
}

function diodeParams(p: Part): DiodeParams {
  if (p.kind === 'led') {
    const n = 2
    const vf = ledColor(p.props.color).vf
    return { is: 0.01 / Math.exp(vf / (n * VT)), nvt: n * VT }
  }
  return { is: DIODE_IS, nvt: VT }
}

export class Simulator {
  time = 0
  converged = true
  readings = new Map<string, PartReading>()
  private parts: Part[] = []
  private nodeOf = new Map<string, number>()
  private partNodes = new Map<string, number[]>()
  private n = 0
  private v = new Float64Array(1)
  private state = new Map<string, DevState>()
  private ties: number[] = []
  private broken = new Set<string>()
  private limited = false
  private A = new Float64Array(0)
  private z = new Float64Array(0)

  setCircuit(parts: Part[]) {
    const oldV = this.v
    const oldNodeOf = this.nodeOf
    const wasBroken = this.broken
    this.parts = parts
    this.nodeOf = new Map()
    this.partNodes = new Map()
    this.broken = new Set(parts.filter((p) => p.broken).map((p) => p.id))

    for (const p of parts) if (p.kind === 'ground') this.nodeOf.set(ptKey(p.a), 0)
    let next = 1
    for (const p of parts) {
      const nodes = terminals(p).map((t) => {
        const k = ptKey(t)
        let idx = this.nodeOf.get(k)
        if (idx === undefined) {
          idx = next++
          this.nodeOf.set(k, idx)
        }
        return idx
      })
      this.partNodes.set(p.id, nodes)
    }
    this.n = next

    // Each island not connected to ground gets its own reference node.
    const parent = Array.from({ length: next }, (_, i) => i)
    const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])))
    for (const p of parts) {
      const nodes = this.partNodes.get(p.id)!
      for (let i = 1; i < nodes.length; i++) parent[find(nodes[i])] = find(nodes[0])
    }
    const preferred = new Map<number, number>()
    for (const p of parts) {
      if (p.kind === 'battery' || p.kind === 'ac') {
        const neg = this.partNodes.get(p.id)![0]
        if (!preferred.has(find(neg))) preferred.set(find(neg), neg)
      }
    }
    const groundRoot = find(0)
    const seen = new Set<number>([groundRoot])
    this.ties = []
    for (let i = 1; i < next; i++) {
      const r = find(i)
      if (seen.has(r)) continue
      seen.add(r)
      this.ties.push(preferred.get(r) ?? i)
    }

    this.v = new Float64Array(next)
    for (const [k, idx] of this.nodeOf) {
      const old = oldNodeOf.get(k)
      if (idx !== 0 && old !== undefined && old < oldV.length) this.v[idx] = oldV[old]
    }

    const ids = new Set(parts.map((p) => p.id))
    for (const id of [...this.state.keys()]) if (!ids.has(id)) this.state.delete(id)
    for (const p of parts) {
      const st = this.state.get(p.id)
      if (!st || (!p.broken && (wasBroken.has(p.id) || st.heat >= 1))) this.state.set(p.id, freshState())
    }

    const m = Math.max(next - 1, 0)
    this.A = new Float64Array(m * m)
    this.z = new Float64Array(m)
    this.computeReadings(0)
  }

  reset() {
    this.time = 0
    this.v.fill(0)
    for (const p of this.parts) {
      const heat = this.state.get(p.id)?.heat ?? 0
      this.state.set(p.id, { ...freshState(), heat })
    }
    this.computeReadings(0)
  }

  nodeVoltage(p: Pt): number | undefined {
    const idx = this.nodeOf.get(ptKey(p))
    return idx === undefined ? undefined : this.v[idx]
  }

  /** Advance the simulation by dt seconds. Returns ids of parts that burned out during this step. */
  step(dt: number): string[] {
    return this.advance(dt, 0)
  }

  private advance(dt: number, depth: number): string[] {
    const m = this.n - 1
    if (m <= 0) {
      this.time += dt
      return []
    }
    const nonlinear = this.parts.some(
      (p) => !this.broken.has(p.id) && (p.kind === 'diode' || p.kind === 'led' || p.kind === 'npn' || p.kind === 'pnp'),
    )
    const maxIter = nonlinear ? 25 : 1
    const vStart = this.v.slice()
    let best = vStart
    let bestDelta = Infinity
    this.converged = false
    for (let iter = 0; iter < maxIter; iter++) {
      this.A.fill(0)
      this.z.fill(0)
      this.limited = false
      for (const p of this.parts) this.stamp(p, dt)
      for (let i = 0; i < m; i++) this.A[i * m + i] += GMIN
      for (const t of this.ties) this.A[(t - 1) * m + (t - 1)] += 1
      const x = solveLinear(this.A, this.z, m)
      // SPICE-style tolerance: nearly floating nodes (open switches, GMIN) carry roundoff far above any fixed absolute bound.
      let settled = true
      let delta = 0
      for (let i = 0; i < m; i++) {
        const d = Math.abs(x[i] - this.v[i + 1])
        if (d > VNTOL + RELTOL * Math.max(Math.abs(x[i]), Math.abs(this.v[i + 1]))) settled = false
        if (d > delta) delta = d
        this.v[i + 1] = x[i]
      }
      if (iter > 0 && delta < bestDelta && Number.isFinite(delta)) {
        bestDelta = delta
        best = this.v.slice()
      }
      if (!nonlinear || (iter > 0 && settled && !this.limited)) {
        this.converged = true
        break
      }
    }
    if (!this.converged && depth < MAX_SUBSTEP_DEPTH) {
      // Retry with smaller timesteps rather than trusting (and heating parts with) a failed solve.
      this.v.set(vStart)
      const burned: string[] = []
      for (let k = 0; k < SUBSTEPS; k++) burned.push(...this.advance(dt / SUBSTEPS, depth + 1))
      return burned
    }
    // Out of retries: keep the most settled iterate, not whatever the last (possibly diverged) one was,
    // so a wild guess never lands in capacitor/inductor history as a real voltage.
    if (!this.converged) this.v.set(best)
    for (let i = 1; i < this.n; i++) if (!Number.isFinite(this.v[i])) this.v[i] = 0

    this.time += dt
    for (const p of this.parts) {
      const st = this.state.get(p.id)!
      const [na, nb] = this.partNodes.get(p.id)!
      if (p.kind === 'capacitor' && !this.broken.has(p.id)) {
        const vnew = this.v[na] - this.v[nb]
        st.iprev = (num(p.props.capacitance, 1e-4) / dt) * (vnew - st.vprev)
        st.vprev = vnew
      }
      if (p.kind === 'inductor') {
        const L = num(p.props.inductance, 1)
        st.iprev = this.broken.has(p.id) ? 0 : st.iprev + (dt / L) * (this.v[na] - this.v[nb])
      }
    }
    // Don't accumulate heat from an unconverged solution.
    return this.computeReadings(this.converged ? dt : 0)
  }

  private stampG(a: number, b: number, g: number) {
    const m = this.n - 1
    if (a > 0) this.A[(a - 1) * m + (a - 1)] += g
    if (b > 0) this.A[(b - 1) * m + (b - 1)] += g
    if (a > 0 && b > 0) {
      this.A[(a - 1) * m + (b - 1)] -= g
      this.A[(b - 1) * m + (a - 1)] -= g
    }
  }

  /** Constant current `i` flowing through the device from a to b. */
  private stampI(a: number, b: number, i: number) {
    if (a > 0) this.z[a - 1] -= i
    if (b > 0) this.z[b - 1] += i
  }

  /** Linearized nonlinear device: I[k] = current into terminal k, J[k][j] = dI[k]/dV[j]. */
  private stampNL(nodes: number[], I: number[], J: number[][]) {
    const m = this.n - 1
    for (let k = 0; k < nodes.length; k++) {
      const nk = nodes[k]
      if (nk === 0) continue
      let rhs = -I[k]
      for (let j = 0; j < nodes.length; j++) {
        const nj = nodes[j]
        rhs += J[k][j] * this.v[nj]
        if (nj > 0) this.A[(nk - 1) * m + (nj - 1)] += J[k][j]
      }
      this.z[nk - 1] += rhs
    }
  }

  private sourceVoltage(p: Part, t: number): number {
    if (p.kind === 'battery') return num(p.props.voltage, 9)
    const amp = num(p.props.amplitude, 9)
    const f = num(p.props.frequency, 1)
    return amp * Math.sin(2 * Math.PI * f * t)
  }

  private stamp(p: Part, dt: number) {
    const nodes = this.partNodes.get(p.id)!
    const [a, b] = nodes
    const st = this.state.get(p.id)!
    if (this.broken.has(p.id)) {
      if (nodes.length === 2) this.stampG(a, b, OPEN_G)
      return
    }
    switch (p.kind) {
      case 'ground':
        return
      case 'wire':
        this.stampG(a, b, 1 / WIRE_R)
        return
      case 'resistor':
        this.stampG(a, b, 1 / Math.max(num(p.props.resistance, 1000), 1e-6))
        return
      case 'lamp': {
        const vr = num(p.props.ratedVoltage, 6)
        this.stampG(a, b, LAMP_POWER / (vr * vr))
        return
      }
      case 'switch':
        this.stampG(a, b, p.props.closed ? 1 / SWITCH_ON_R : OPEN_G)
        return
      case 'battery':
      case 'ac': {
        const g = 1 / SOURCE_R
        const V = this.sourceVoltage(p, this.time + dt)
        this.stampG(a, b, g)
        this.stampI(a, b, V * g)
        return
      }
      case 'capacitor': {
        const C = num(p.props.capacitance, 1e-4)
        const g = dt > 0 ? C / dt : OPEN_G
        this.stampG(a, b, g)
        this.stampI(a, b, -g * st.vprev)
        return
      }
      case 'inductor': {
        const L = num(p.props.inductance, 1)
        this.stampG(a, b, dt / L)
        this.stampI(a, b, st.iprev)
        return
      }
      case 'diode':
      case 'led': {
        const { is, nvt } = diodeParams(p)
        const vraw = this.v[a] - this.v[b]
        const vcrit = nvt * Math.log(nvt / (Math.SQRT2 * is))
        const vd = pnjlim(vraw, st.vd, nvt, vcrit)
        if (vd !== vraw) this.limited = true
        st.vd = vd
        const [e, de] = safeExp(vd / nvt)
        const id = is * (e - 1)
        const g = (is * de) / nvt + GMIN
        const ilin = id + g * (vraw - vd) + GMIN * vd
        this.stampNL([a, b], [ilin, -ilin], [
          [g, -g],
          [-g, g],
        ])
        return
      }
      case 'npn':
      case 'pnp': {
        const [nb_, nc, ne] = nodes
        const pol = p.kind === 'npn' ? 1 : -1
        const betaF = num(p.props.beta, 100)
        const vbeRaw = pol * (this.v[nb_] - this.v[ne])
        const vbcRaw = pol * (this.v[nb_] - this.v[nc])
        const vcrit = VT * Math.log(VT / (Math.SQRT2 * BJT_IS))
        const vbe = pnjlim(vbeRaw, st.vbe, VT, vcrit)
        const vbc = pnjlim(vbcRaw, st.vbc, VT, vcrit)
        if (vbe !== vbeRaw || vbc !== vbcRaw) this.limited = true
        st.vbe = vbe
        st.vbc = vbc
        const [eF, deF] = safeExp(vbe / VT)
        const [eR, deR] = safeExp(vbc / VT)
        const gF = (BJT_IS * deF) / VT + GMIN
        const gR = (BJT_IS * deR) / VT + GMIN
        const iF = BJT_IS * (eF - 1) + gF * (vbeRaw - vbe)
        const iR = BJT_IS * (eR - 1) + gR * (vbcRaw - vbc)
        const ic = iF - iR * (1 + 1 / BETA_R)
        const ib = iF / betaF + iR / BETA_R
        const dIc = [gF, -gR * (1 + 1 / BETA_R)]
        const dIb = [gF / betaF, gR / BETA_R]
        const dIe = [-(dIc[0] + dIb[0]), -(dIc[1] + dIb[1])]
        const row = (d: number[]) => [d[0] + d[1], -d[1], -d[0]]
        this.stampNL(
          [nb_, nc, ne],
          [pol * ib, pol * ic, -pol * (ib + ic)],
          [row(dIb), row(dIc), row(dIe)],
        )
        return
      }
    }
  }

  private terminalCurrents(p: Part): number[] {
    const nodes = this.partNodes.get(p.id)!
    const [a, b] = nodes
    const st = this.state.get(p.id)!
    const vab = this.v[a] - this.v[b]
    if (this.broken.has(p.id)) return nodes.map(() => 0)
    const two = (i: number) => [i, -i]
    switch (p.kind) {
      case 'ground':
        return [0]
      case 'wire':
        return two(vab / WIRE_R)
      case 'resistor':
        return two(vab / Math.max(num(p.props.resistance, 1000), 1e-6))
      case 'lamp': {
        const vr = num(p.props.ratedVoltage, 6)
        return two((vab * LAMP_POWER) / (vr * vr))
      }
      case 'switch':
        return two(p.props.closed ? vab / SWITCH_ON_R : vab * OPEN_G)
      case 'battery':
      case 'ac':
        return two((vab + this.sourceVoltage(p, this.time)) / SOURCE_R)
      case 'capacitor':
      case 'inductor':
        return two(st.iprev)
      case 'diode':
      case 'led': {
        const { is, nvt } = diodeParams(p)
        return two(is * (safeExp(vab / nvt)[0] - 1))
      }
      case 'npn':
      case 'pnp': {
        const [nb_, nc, ne] = nodes
        const pol = p.kind === 'npn' ? 1 : -1
        const betaF = num(p.props.beta, 100)
        const iF = BJT_IS * (safeExp((pol * (this.v[nb_] - this.v[ne])) / VT)[0] - 1)
        const iR = BJT_IS * (safeExp((pol * (this.v[nb_] - this.v[nc])) / VT)[0] - 1)
        const ic = iF - iR * (1 + 1 / BETA_R)
        const ib = iF / betaF + iR / BETA_R
        return [pol * ib, pol * ic, -pol * (ib + ic)]
      }
    }
  }

  private computeReadings(dt: number): string[] {
    const burned: string[] = []
    const readings = new Map<string, PartReading>()
    for (const p of this.parts) {
      const nodes = this.partNodes.get(p.id)!
      const st = this.state.get(p.id)!
      const tv = nodes.map((n) => this.v[n])
      const currents = this.terminalCurrents(p)
      let power = 0
      for (let k = 0; k < nodes.length; k++) power += tv[k] * currents[k]
      const isBjt = p.kind === 'npn' || p.kind === 'pnp'
      const vab = isBjt ? tv[1] - tv[2] : nodes.length > 1 ? tv[0] - tv[1] : 0
      const current = isBjt ? currents[1] : currents[0]
      let stress = 0
      let brightness = 0
      switch (p.kind) {
        case 'resistor':
          stress = power / (2 * num(p.props.rating, 0.25))
          break
        case 'lamp':
          brightness = Math.max(power, 0) / LAMP_POWER
          stress = power / (3 * LAMP_POWER)
          break
        case 'led':
          brightness = Math.max(current, 0) / 0.02
          stress = current / (LED_MAX_CURRENT * 1.33)
          break
        case 'diode':
          stress = Math.abs(current) / 1
          break
        case 'capacitor':
          stress = Math.abs(vab) / (1.2 * num(p.props.rating, 16))
          break
        case 'npn':
        case 'pnp':
          stress = power / 1
          break
      }
      if (dt > 0 && !this.broken.has(p.id)) {
        st.heat += (stress - st.heat) * Math.min(1, dt / THERMAL_TAU)
        if (st.heat < 0) st.heat = 0
        if (st.heat >= 1 && p.kind !== 'capacitor') {
          burned.push(p.id)
          this.broken.add(p.id)
        }
        if (p.kind === 'capacitor' && stress >= 1) {
          burned.push(p.id)
          this.broken.add(p.id)
        }
      }
      readings.set(p.id, { currents, terminalV: tv, vab, current, power, heat: st.heat, brightness })
    }
    this.readings = readings
    return burned
  }
}
