import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Board } from './editor/Board'
import { flowCurrents } from './editor/flow'
import type { Burst, Tool } from './editor/Board'
import { flowSpeed } from './editor/colors'
import { buildLesson, LESSONS } from './lessons/lessons'
import type { GoalCtx } from './lessons/lessons'
import { CATALOG, ledColor } from './sim/catalog'
import { SHORT_CIRCUIT_AMPS, Simulator } from './sim/engine'
import { isTransistor, normalizeWires, transistorLocal } from './sim/geometry'
import type { Part, PartKind, PartReading, PropValue, Pt } from './sim/types'
import { useCircuit } from './state/useCircuit'
import { Inspector } from './ui/Inspector'
import { LessonPanel } from './ui/LessonPanel'
import { LessonPicker, PartsGuide } from './ui/Modals'
import { Palette } from './ui/Palette'
import type { Sample } from './ui/Scope'

const DT = 5e-4
const KEYS = { sandbox: 'ep.sandbox.v1', progress: 'ep.progress.v1', mode: 'ep.mode.v1' }
const SPEEDS = [0.1, 0.25, 1, 3]

interface Snapshot {
  readings: Map<string, PartReading>
  nodeVoltage: (p: Pt) => number | undefined
  time: number
  converged: boolean
  phases: Map<string, number>
  bursts: Burst[]
  samples: Sample[]
  now: number
}

const EMPTY_SNAPSHOT: Snapshot = {
  readings: new Map(),
  nodeVoltage: () => undefined,
  time: 0,
  converged: true,
  phases: new Map(),
  bursts: [],
  samples: [],
  now: 0,
}

type Mode = { type: 'lesson'; index: number } | { type: 'sandbox' }

function loadJSON<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}
const saveJSON = (key: string, value: unknown) => {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch {
    // Storage may be unavailable (private mode); progress just won't persist.
  }
}

function initialMode(): Mode {
  const m = loadJSON<Mode>(KEYS.mode, { type: 'lesson', index: 0 })
  if (m.type === 'lesson' && !(m.index >= 0 && m.index < LESSONS.length)) return { type: 'lesson', index: 0 }
  return m
}

const partsFor = (m: Mode): Part[] => (m.type === 'lesson' ? buildLesson(LESSONS[m.index]) : loadJSON<Part[]>(KEYS.sandbox, []))

function partCenter(p: Part) {
  if (isTransistor(p)) return transistorLocal(p, 1.5, 0)
  return { x: (p.a.x + p.b.x) / 2, y: (p.a.y + p.b.y) / 2 }
}

function rotatePart(p: Part): Part {
  if (isTransistor(p)) return { ...p, rot: (p.rot + 1) % 4 }
  if (p.kind === 'ground') return p
  const mx = (p.a.x + p.b.x) / 2
  const my = (p.a.y + p.b.y) / 2
  const rot = (q: { x: number; y: number }) => ({ x: Math.round(mx - (q.y - my)), y: Math.round(my + (q.x - mx)) })
  return { ...p, a: rot(p.a), b: rot(p.b) }
}

const TOOL_HINTS: Partial<Record<Tool, string>> = {
  select: 'Click a part to inspect it · click switches to flip them · drag empty space to pan',
  wire: 'Drag from pin to pin to draw wires · Esc when done',
}

export default function App() {
  const [mode, setMode] = useState<Mode>(initialMode)
  const circuit = useCircuit(partsFor(mode))
  const { parts } = circuit
  const [tool, setTool] = useState<Tool>('select')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [running, setRunning] = useState(true)
  const [speed, setSpeed] = useState(1)
  const [progress, setProgress] = useState<Record<string, string[]>>(() => loadJSON(KEYS.progress, {}))
  const [modal, setModal] = useState<'lessons' | 'guide' | null>(null)
  const [fitKey, setFitKey] = useState('init')
  const [snap, setSnap] = useState<Snapshot>(EMPTY_SNAPSHOT)

  const simRef = useRef(new Simulator())
  const phasesRef = useRef(new Map<string, number>())
  const samplesRef = useRef<Sample[]>([])
  // Per-step moving average of unconverged steps (~100-step window). Averaging per frame would overweight the
  // few expensive failed steps that fill a frame's time budget during a transition.
  const struggleRef = useRef(0)
  const burstsRef = useRef<Burst[]>([])
  const burnedEverRef = useRef(new Set<string>())
  const memRef = useRef<Record<string, unknown>>({})
  const pendingReset = useRef(true)
  const lastPropEdit = useRef<{ id: string; key: string; timer: number } | null>(null)

  const latest = useRef({ parts, selectedId, running, speed, mode, progress, live: circuit.live })
  useLayoutEffect(() => {
    latest.current = { parts, selectedId, running, speed, mode, progress, live: circuit.live }
  })

  useEffect(() => {
    simRef.current.setCircuit(parts)
    if (pendingReset.current) {
      simRef.current.reset()
      pendingReset.current = false
    }
  }, [parts])

  useEffect(() => {
    if (mode.type === 'sandbox') saveJSON(KEYS.sandbox, parts)
  }, [parts, mode])

  useEffect(() => {
    samplesRef.current = []
  }, [selectedId])

  useEffect(() => {
    let raf = 0
    let last = performance.now()
    let frameNo = 0
    const tick = (now: number) => {
      const dtReal = Math.min(0.1, (now - last) / 1000)
      last = now
      frameNo++
      const sim = simRef.current
      const L = latest.current
      if (L.running) {
        const steps = Math.max(1, Math.min(800, Math.round((dtReal * L.speed) / DT)))
        // Sample the scope fast enough to resolve the fastest AC source (~40 samples per cycle).
        let fmax = 0
        for (const p of L.parts) if (p.kind === 'ac') fmax = Math.max(fmax, Number(p.props.frequency) || 0)
        const perFrame = Math.max(1, Math.min(steps, Math.ceil(steps * DT * fmax * 40)))
        const every = Math.max(1, Math.floor(steps / perFrame))
        const burned: string[] = []
        // Cap work per frame so hard nonlinear transitions slow the simulation instead of freezing the UI.
        // On slow-rendering machines frames are long anyway, so give the solver a larger share of each one.
        const deadline = performance.now() + Math.min(25, Math.max(12, dtReal * 1000 * 0.4))
        let sampled = false
        for (let i = 0; i < steps && performance.now() < deadline; i++) {
          burned.push(...sim.step(DT))
          struggleRef.current += ((sim.converged ? 0 : 1) - struggleRef.current) * 0.01
          const r = L.selectedId && (i + 1) % every === 0 ? sim.readings.get(L.selectedId) : undefined
          if (r) {
            samplesRef.current.push({ t: sim.time, v: r.vab, i: r.current })
            sampled = true
          }
        }
        // The deadline can cut the loop before the first scheduled sample; never leave the scope blank.
        const last = !sampled && L.selectedId ? sim.readings.get(L.selectedId) : undefined
        if (last) samplesRef.current.push({ t: sim.time, v: last.vab, i: last.current })
        if (samplesRef.current.length > 400) samplesRef.current.splice(0, samplesRef.current.length - 400)
        if (burned.length > 0) {
          const ids = new Set(burned)
          for (const p of L.parts) {
            if (!ids.has(p.id)) continue
            const c = partCenter(p)
            burnedEverRef.current.add(p.id)
            burstsRef.current.push({ id: Math.random() * 1000, x: c.x, y: c.y, t0: now, color: p.kind === 'led' ? ledColor(p.props.color).hex : '#ff7a3b' })
          }
          L.live(L.parts.map((p) => (ids.has(p.id) ? { ...p, broken: true } : p)))
        }
        for (const p of L.parts) {
          for (const f of flowCurrents(p, sim.readings.get(p.id))) {
            phasesRef.current.set(f.key, ((phasesRef.current.get(f.key) ?? 0) + flowSpeed(f.i) * dtReal) % 18000)
          }
        }
      }
      burstsRef.current = burstsRef.current.filter((b) => now - b.t0 < 1500)

      if (L.mode.type === 'lesson' && frameNo % 4 === 0) {
        const lesson = LESSONS[L.mode.index]
        const done = new Set(L.progress[lesson.id] ?? [])
        const byId = new Map(L.parts.map((p) => [p.id, p]))
        const ctx: GoalCtx = {
          parts: L.parts,
          part: (id) => byId.get(id),
          r: (id) => sim.readings.get(id),
          ofKind: (kind: PartKind) =>
            L.parts.filter((p) => p.kind === kind && sim.readings.has(p.id)).map((p) => ({ part: p, r: sim.readings.get(p.id)! })),
          selectedId: L.selectedId,
          burned: burnedEverRef.current,
          mem: memRef.current,
        }
        let changed = false
        for (const g of lesson.goals) {
          if (done.has(g.id)) continue
          if (!g.check(ctx)) break
          done.add(g.id)
          changed = true
        }
        if (changed) {
          const next = { ...L.progress, [lesson.id]: [...done] }
          latest.current.progress = next
          setProgress(next)
          saveJSON(KEYS.progress, next)
        }
      }
      setSnap({
        readings: sim.readings,
        nodeVoltage: (p) => sim.nodeVoltage(p),
        time: sim.time,
        converged: struggleRef.current < 0.25,
        phases: new Map(phasesRef.current),
        bursts: burstsRef.current.slice(),
        samples: samplesRef.current.slice(),
        now,
      })
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [])

  const loadMode = useCallback(
    (m: Mode) => {
      pendingReset.current = true
      circuit.load(partsFor(m))
      setMode(m)
      saveJSON(KEYS.mode, m)
      setSelectedId(null)
      setTool('select')
      memRef.current = {}
      burnedEverRef.current = new Set()
      phasesRef.current = new Map()
      setFitKey(`${m.type}-${m.type === 'lesson' ? m.index : ''}-${Date.now()}`)
      setRunning(true)
      setModal(null)
    },
    [circuit],
  )

  const restartLesson = () => {
    if (mode.type !== 'lesson') return
    const next = { ...progress, [LESSONS[mode.index].id]: [] }
    setProgress(next)
    saveJSON(KEYS.progress, next)
    loadMode(mode)
  }

  const selected = parts.find((p) => p.id === selectedId)

  const updateSelected = (fn: (p: Part) => Part, normalize = false) => {
    if (!selected) return
    const next = parts.map((p) => (p.id === selected.id ? fn(p) : p))
    circuit.commit(normalize ? normalizeWires(next) : next)
  }

  const onProp = (key: string, value: PropValue) => {
    if (!selected) return
    const prev = lastPropEdit.current
    const coalesce = prev && prev.id === selected.id && prev.key === key
    if (prev) window.clearTimeout(prev.timer)
    lastPropEdit.current = { id: selected.id, key, timer: window.setTimeout(() => (lastPropEdit.current = null), 800) }
    const next = parts.map((p) => (p.id === selected.id ? { ...p, props: { ...p.props, [key]: value } } : p))
    if (coalesce) circuit.live(next)
    else circuit.commit(key === 'mirror' ? normalizeWires(next) : next)
  }
  const onRotate = () => updateSelected(rotatePart, true)
  const onFlip = () => updateSelected((p) => ({ ...p, a: p.b, b: p.a }))
  const onRepair = () => updateSelected((p) => ({ ...p, broken: false }))
  const onDelete = () => {
    if (!selected) return
    circuit.commit(parts.filter((p) => p.id !== selected.id))
    setSelectedId(null)
  }

  const handlers = useRef({ onRotate, onFlip, onDelete })
  useLayoutEffect(() => {
    handlers.current = { onRotate, onFlip, onDelete }
  })
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const t = e.target as HTMLElement
      if (t.tagName === 'INPUT' || t.tagName === 'SELECT' || t.tagName === 'TEXTAREA') return
      const k = e.key.toLowerCase()
      if ((e.ctrlKey || e.metaKey) && k === 'z') {
        e.preventDefault()
        if (e.shiftKey) circuit.redo()
        else circuit.undo()
      } else if ((e.ctrlKey || e.metaKey) && k === 'y') {
        e.preventDefault()
        circuit.redo()
      } else if (e.ctrlKey || e.metaKey || e.altKey) {
        return
      } else if (k === 'delete' || k === 'backspace') {
        handlers.current.onDelete()
      } else if (k === 'r') {
        handlers.current.onRotate()
      } else if (k === 'f') {
        handlers.current.onFlip()
      } else if (k === 'escape') {
        setTool('select')
        setSelectedId(null)
        setModal(null)
      } else if (k === ' ') {
        e.preventDefault()
        setRunning((r) => !r)
      } else if (k === 'w') {
        setTool('wire')
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [circuit])

  let vmax = 1
  let shorted = false
  for (const p of parts) {
    const r = snap.readings.get(p.id)
    if (!r) continue
    for (const v of r.terminalV) vmax = Math.max(vmax, Math.abs(v))
    if ((p.kind === 'battery' || p.kind === 'ac') && Math.abs(r.current) > SHORT_CIRCUIT_AMPS) shorted = true
  }

  const lesson = mode.type === 'lesson' ? LESSONS[mode.index] : null
  const hint =
    TOOL_HINTS[tool] ??
    (tool !== 'select' && CATALOG[tool].placement === 'click'
      ? `Click on the board to place a ${CATALOG[tool].name} · Shift-click to place several`
      : `Drag from pin to pin to place a ${CATALOG[tool as PartKind].name} (or just click) · Shift keeps the tool`)

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <svg width={30} height={30} viewBox="0 0 32 32">
            <defs>
              <linearGradient id="bolt" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stopColor="#38e8ff" />
                <stop offset="1" stopColor="#ffd166" />
              </linearGradient>
            </defs>
            <path d="M18 2 L6 18 H15 L13 30 L26 12 H17 Z" fill="url(#bolt)" />
          </svg>
          <div>
            <div className="brand-name">Electrical Playground</div>
            <div className="brand-sub">{lesson ? lesson.title : 'Free Sandbox'}</div>
          </div>
        </div>
        <nav className="nav">
          <button className={`btn ${modal === 'lessons' ? 'active' : ''}`} onClick={() => setModal('lessons')}>
            Lessons
          </button>
          <button className={`btn ${mode.type === 'sandbox' ? 'active' : ''}`} onClick={() => loadMode({ type: 'sandbox' })}>
            Sandbox
          </button>
          <button className={`btn ${modal === 'guide' ? 'active' : ''}`} onClick={() => setModal('guide')}>
            Parts Guide
          </button>
        </nav>
        <div className="controls">
          <button className={`btn play ${running ? 'running' : ''}`} onClick={() => setRunning(!running)} title="Play / pause (Space)">
            {running ? '❚❚ Pause' : '▶ Play'}
          </button>
          <div className="speed" title="Simulation speed">
            {SPEEDS.map((s) => (
              <button key={s} className={speed === s ? 'active' : ''} onClick={() => setSpeed(s)}>
                {s}×
              </button>
            ))}
          </div>
          <button className="btn" onClick={() => {
            simRef.current.reset()
            samplesRef.current = []
          }} title="Reset time and discharge capacitors">
            ↺ Reset
          </button>
          <button className="btn" disabled={!circuit.canUndo} onClick={circuit.undo} title="Undo (Ctrl+Z)">
            Undo
          </button>
          <button className="btn" disabled={!circuit.canRedo} onClick={circuit.redo} title="Redo (Ctrl+Shift+Z)">
            Redo
          </button>
          {mode.type === 'sandbox' && (
            <button className="btn danger" onClick={() => circuit.commit([])} disabled={parts.length === 0}>
              Clear
            </button>
          )}
        </div>
      </header>
      <Palette tool={tool} setTool={setTool} />
      <main className="stage">
        <Board
          parts={parts}
          readings={snap.readings}
          nodeVoltage={snap.nodeVoltage}
          vmax={vmax}
          tool={tool}
          setTool={setTool}
          selectedId={selectedId}
          onSelect={setSelectedId}
          phases={snap.phases}
          bursts={snap.bursts}
          now={snap.now}
          fitKey={fitKey}
          commit={circuit.commit}
          live={circuit.live}
          checkpoint={circuit.checkpoint}
        />
        {lesson && mode.type === 'lesson' && (
          <LessonPanel
            key={lesson.id}
            lesson={lesson}
            index={mode.index}
            total={LESSONS.length}
            done={new Set(progress[lesson.id] ?? [])}
            onNext={() => loadMode({ type: 'lesson', index: mode.index + 1 })}
            onRestart={restartLesson}
            onPick={() => setModal('lessons')}
          />
        )}
        {mode.type === 'sandbox' && parts.length === 0 && (
          <div className="empty-hint">
            <h2>Your workbench is empty</h2>
            <p>Pick a Battery on the left and drag on the board to place it. Then add a resistor, an LED, and wires to close the loop.</p>
          </div>
        )}
        {shorted && <div className="banner danger">⚡ Short circuit! A source is connected with almost no resistance.</div>}
        <footer className="statusbar">
          <span>{hint}</span>
          <span className="status-right">
            {!snap.converged && <span className="warn">Solver struggling…</span>}
            <span className={`dot ${running ? 'on' : ''}`} />
            t = {snap.time.toFixed(2)} s
          </span>
        </footer>
      </main>
      <Inspector
        part={selected}
        reading={selected ? snap.readings.get(selected.id) : undefined}
        samples={snap.samples}
        onProp={onProp}
        onRotate={onRotate}
        onFlip={onFlip}
        onDelete={onDelete}
        onRepair={onRepair}
      />
      {modal === 'lessons' && (
        <LessonPicker
          lessons={LESSONS}
          progress={progress}
          current={mode.type === 'lesson' ? mode.index : null}
          onPick={(i) => loadMode({ type: 'lesson', index: i })}
          onSandbox={() => loadMode({ type: 'sandbox' })}
          onClose={() => setModal(null)}
        />
      )}
      {modal === 'guide' && <PartsGuide onClose={() => setModal(null)} />}
    </div>
  )
}
