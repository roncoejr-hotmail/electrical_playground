import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import type { PointerEvent as ReactPointerEvent } from 'react'
import { si } from '../format'
import { CATALOG } from '../sim/catalog'
import { isTransistor, normalizeWires, onSegmentInterior, terminals, transistorLocal } from '../sim/geometry'
import type { Part, PartKind, PartReading, Pt } from '../sim/types'
import { ptEq, ptKey } from '../sim/types'
import { G, voltColor } from './colors'
import { flowPaths, makePart } from './flow'
import { PartView } from './PartView'
import { partLabel } from './shapes'

export type Tool = 'select' | PartKind

export interface Burst {
  id: number
  x: number
  y: number
  t0: number
  color: string
}

interface Props {
  parts: Part[]
  readings: Map<string, PartReading>
  nodeVoltage: (p: Pt) => number | undefined
  vmax: number
  tool: Tool
  setTool: (t: Tool) => void
  selectedId: string | null
  onSelect: (id: string | null) => void
  phases: Map<string, number>
  bursts: Burst[]
  now: number
  fitKey: string
  commit: (parts: Part[]) => void
  live: (parts: Part[]) => void
  checkpoint: () => void
}

type Drag =
  | { type: 'place'; start: Pt; cur: Pt; keep: boolean }
  | { type: 'move'; id: string; start: Pt; orig: Part[]; moved: boolean }
  | { type: 'end'; id: string; which: 'a' | 'b'; orig: Part[] }
  | { type: 'pan'; sx: number; sy: number; vx: number; vy: number }

interface View {
  x: number
  y: number
  scale: number
}

const snap = (p: Pt): Pt => ({ x: Math.round(p.x / G), y: Math.round(p.y / G) })
const translate = (p: Part, d: Pt): Part => ({
  ...p,
  a: { x: p.a.x + d.x, y: p.a.y + d.y },
  b: { x: p.b.x + d.x, y: p.b.y + d.y },
})

function bounds(parts: Part[]) {
  let x0 = Infinity
  let y0 = Infinity
  let x1 = -Infinity
  let y1 = -Infinity
  for (const p of parts)
    for (const t of terminals(p)) {
      x0 = Math.min(x0, t.x)
      y0 = Math.min(y0, t.y)
      x1 = Math.max(x1, t.x)
      y1 = Math.max(y1, t.y)
    }
  return Number.isFinite(x0) ? { x0, y0, x1, y1 } : null
}

export function Board(props: Props) {
  const { parts, readings, nodeVoltage, vmax, tool, selectedId, phases, bursts, now } = props
  const wrapRef = useRef<HTMLDivElement>(null)
  const svgRef = useRef<SVGSVGElement>(null)
  const [size, setSize] = useState({ w: 800, h: 600 })
  const [view, setView] = useState<View>({ x: 0, y: 0, scale: 1.4 })
  const [drag, setDragState] = useState<Drag | null>(null)
  const [hover, setHover] = useState<{ cx: number; cy: number; pt: Pt; partId: string | null } | null>(null)
  const partsRef = useRef(parts)
  const dragRef = useRef<Drag | null>(null)
  useLayoutEffect(() => {
    partsRef.current = parts
  })
  const setDrag = (d: Drag | null) => {
    dragRef.current = d
    setDragState(d)
  }

  useLayoutEffect(() => {
    const el = wrapRef.current
    if (!el) return
    const ro = new ResizeObserver(() => setSize({ w: el.clientWidth, h: el.clientHeight }))
    ro.observe(el)
    setSize({ w: el.clientWidth, h: el.clientHeight })
    return () => ro.disconnect()
  }, [])

  const fit = useCallback(() => {
    const el = wrapRef.current
    if (!el) return
    const w = el.clientWidth
    const h = el.clientHeight
    const b = bounds(partsRef.current)
    if (!b) {
      setView({ x: -w / 2 / 1.4 + 15 * G, y: -h / 2 / 1.4 + 10 * G, scale: 1.4 })
      return
    }
    const bw = (b.x1 - b.x0 + 6) * G
    const bh = (b.y1 - b.y0 + 6) * G
    // Leave room for the lesson card in the top-left corner.
    const scale = Math.min(2.2, Math.max(0.5, Math.min((w - 380) / bw, (h - 60) / bh)))
    const cx = ((b.x0 + b.x1) / 2) * G
    const cy = ((b.y0 + b.y1) / 2) * G
    setView({ x: cx - (w + 360) / 2 / scale, y: cy - h / 2 / scale, scale })
  }, [])

  useEffect(() => {
    fit()
  }, [props.fitKey, fit])

  useEffect(() => {
    const el = svgRef.current
    if (!el) return
    const onWheel = (e: WheelEvent) => {
      e.preventDefault()
      const rect = el.getBoundingClientRect()
      const mx = e.clientX - rect.left
      const my = e.clientY - rect.top
      setView((v) => {
        const scale = Math.min(4, Math.max(0.3, v.scale * Math.exp(-e.deltaY * 0.0015)))
        const wx = v.x + mx / v.scale
        const wy = v.y + my / v.scale
        return { scale, x: wx - mx / scale, y: wy - my / scale }
      })
    }
    el.addEventListener('wheel', onWheel, { passive: false })
    return () => el.removeEventListener('wheel', onWheel)
  }, [])

  const toWorld = (e: { clientX: number; clientY: number }): Pt => {
    const rect = svgRef.current!.getBoundingClientRect()
    return { x: view.x + (e.clientX - rect.left) / view.scale, y: view.y + (e.clientY - rect.top) / view.scale }
  }

  const onPointerDown = (e: ReactPointerEvent<SVGSVGElement>) => {
    if (e.button === 2) return
    const world = toWorld(e)
    const target = e.target as Element
    const handle = tool === 'select' ? target.closest('[data-handle]')?.getAttribute('data-handle') : null
    const partId = target.closest('[data-part-id]')?.getAttribute('data-part-id') ?? null
    svgRef.current!.setPointerCapture(e.pointerId)
    if (e.button === 1 || (tool === 'select' && !handle && !partId)) {
      if (tool === 'select' && e.button === 0) props.onSelect(null)
      setDrag({ type: 'pan', sx: e.clientX, sy: e.clientY, vx: view.x, vy: view.y })
      return
    }
    if (handle) {
      const [id, which] = handle.split('|')
      props.checkpoint()
      setDrag({ type: 'end', id, which: which as 'a' | 'b', orig: parts })
      return
    }
    if (tool !== 'select') {
      const s = snap(world)
      setDrag({ type: 'place', start: s, cur: s, keep: e.shiftKey })
      return
    }
    if (partId) {
      props.onSelect(partId)
      setDrag({ type: 'move', id: partId, start: snap(world), orig: parts, moved: false })
    }
  }

  const onPointerMove = (e: ReactPointerEvent<SVGSVGElement>) => {
    const world = toWorld(e)
    const rect = svgRef.current!.getBoundingClientRect()
    const partId = (e.target as Element).closest('[data-part-id]')?.getAttribute('data-part-id') ?? null
    setHover({ cx: e.clientX - rect.left, cy: e.clientY - rect.top, pt: snap(world), partId })
    const d = dragRef.current
    if (!d) return
    if (d.type === 'pan') {
      setView((v) => ({ ...v, x: d.vx - (e.clientX - d.sx) / v.scale, y: d.vy - (e.clientY - d.sy) / v.scale }))
    } else if (d.type === 'place') {
      const cur = snap(world)
      if (!ptEq(cur, d.cur)) setDrag({ ...d, cur })
    } else if (d.type === 'move') {
      const s = snap(world)
      const delta = { x: s.x - d.start.x, y: s.y - d.start.y }
      if (delta.x === 0 && delta.y === 0 && !d.moved) return
      if (!d.moved) {
        props.checkpoint()
        setDrag({ ...d, moved: true })
      }
      props.live(d.orig.map((p) => (p.id === d.id ? translate(p, delta) : p)))
    } else if (d.type === 'end') {
      const s = snap(world)
      props.live(d.orig.map((p) => (p.id === d.id ? { ...p, [d.which]: s } : p)))
    }
  }

  const onPointerUp = (e: ReactPointerEvent<SVGSVGElement>) => {
    const d = dragRef.current
    setDrag(null)
    if (!d) return
    if (d.type === 'place' && tool !== 'select') {
      const info = CATALOG[tool]
      let part: Part | null = null
      if (info.placement === 'click') part = makePart(tool, d.start, d.start)
      else if (!ptEq(d.start, d.cur)) part = makePart(tool, d.start, d.cur)
      else if (tool !== 'wire') part = makePart(tool, d.start, { x: d.start.x + 4, y: d.start.y })
      if (part) {
        const placed = part
        let next = normalizeWires([...partsRef.current, placed])
        if (placed.kind !== 'wire' && !isTransistor(placed)) {
          // A part dropped onto a wire is inserted in series: drop the wire pieces under it, but only when they
          // chain from one pin to the other (i.e. would short it); otherwise they still connect other parts.
          const on = (q: Pt) => ptEq(q, placed.a) || ptEq(q, placed.b) || onSegmentInterior(q, placed.a, placed.b)
          const under = next.filter((q) => q.kind === 'wire' && on(q.a) && on(q.b))
          const reached = new Set([ptKey(placed.a)])
          for (let grew = true; grew; ) {
            grew = false
            for (const q of under) {
              if (reached.has(ptKey(q.a)) !== reached.has(ptKey(q.b))) {
                reached.add(ptKey(q.a))
                reached.add(ptKey(q.b))
                grew = true
              }
            }
          }
          if (reached.has(ptKey(placed.b))) next = next.filter((q) => !under.includes(q))
        }
        props.commit(next)
        if (tool !== 'wire') props.onSelect(part.id)
      }
      if (tool !== 'wire' && !d.keep && !e.shiftKey) props.setTool('select')
    } else if (d.type === 'move') {
      if (d.moved) props.live(normalizeWires(partsRef.current))
      else {
        const p = partsRef.current.find((q) => q.id === d.id)
        if (p?.kind === 'switch') {
          props.commit(partsRef.current.map((q) => (q.id === p.id ? { ...q, props: { ...q.props, closed: !q.props.closed } } : q)))
        }
      }
    } else if (d.type === 'end') {
      const p = partsRef.current.find((q) => q.id === d.id)
      if (p && ptEq(p.a, p.b)) props.live(d.orig)
      else props.live(normalizeWires(partsRef.current))
    }
  }

  // Terminal usage counts for junction dots and dangling-pin markers.
  const pinCount = new Map<string, { pt: Pt; n: number }>()
  for (const p of parts)
    for (const t of terminals(p)) {
      const k = ptKey(t)
      const e = pinCount.get(k)
      if (e) e.n++
      else pinCount.set(k, { pt: t, n: 1 })
    }

  const ghost: Part | null =
    drag?.type === 'place' && tool !== 'select'
      ? CATALOG[tool].placement === 'click'
        ? makePart(tool, drag.start, drag.start)
        : ptEq(drag.start, drag.cur)
          ? null
          : makePart(tool, drag.start, drag.cur)
      : tool !== 'select' && CATALOG[tool].placement === 'click' && hover && !drag
        ? makePart(tool, hover.pt, hover.pt)
        : null

  const selected = parts.find((p) => p.id === selectedId)
  const vbW = size.w / view.scale
  const vbH = size.h / view.scale
  const ordered = [...parts.filter((p) => p.kind === 'wire'), ...parts.filter((p) => p.kind !== 'wire')]

  let tooltip: { title: string; lines: string[] } | null = null
  if (hover && !drag) {
    const hp = hover.partId ? parts.find((p) => p.id === hover.partId) : undefined
    const hr = hp ? readings.get(hp.id) : undefined
    const pin = pinCount.get(ptKey(hover.pt))
    if (pin || hp?.kind === 'wire') {
      tooltip = { title: 'Node', lines: [si(nodeVoltage(pin ? hover.pt : hp!.a) ?? 0, 'V')] }
    } else if (hp && hr) {
      const lines =
        hp.kind === 'ground'
          ? ['0 V reference']
          : isTransistor(hp)
            ? [`Ib ${si(Math.abs(hr.currents[0]), 'A')}`, `Ic ${si(Math.abs(hr.currents[1]), 'A')}`]
            : [`${si(Math.abs(hr.vab), 'V')} across`, `${si(Math.abs(hr.current), 'A')} through`]
      if (hp.broken) lines.unshift('BURNT OUT')
      tooltip = { title: CATALOG[hp.kind].name, lines }
    }
  }

  return (
    <div className="board" ref={wrapRef} data-tool={tool}>
      <svg
        ref={svgRef}
        width={size.w}
        height={size.h}
        viewBox={`${view.x} ${view.y} ${vbW} ${vbH}`}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerLeave={() => setHover(null)}
        onContextMenu={(e) => e.preventDefault()}
      >
        <defs>
          <pattern id="grid-minor" width={G} height={G} patternUnits="userSpaceOnUse">
            <circle cx={0} cy={0} r={1.1} fill="#2a3a5c" />
          </pattern>
          <pattern id="grid-major" width={G * 5} height={G * 5} patternUnits="userSpaceOnUse">
            <path d={`M${G * 5} 0 H0 V${G * 5}`} fill="none" stroke="#16223d" strokeWidth={1} />
          </pattern>
          <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
            <feGaussianBlur stdDeviation="2.2" result="b" />
            <feMerge>
              <feMergeNode in="b" />
              <feMergeNode in="SourceGraphic" />
            </feMerge>
          </filter>
          <filter id="halo" x="-100%" y="-100%" width="300%" height="300%">
            <feGaussianBlur stdDeviation="8" />
          </filter>
        </defs>
        <rect x={view.x} y={view.y} width={vbW} height={vbH} fill="url(#grid-major)" />
        <rect x={view.x} y={view.y} width={vbW} height={vbH} fill="url(#grid-minor)" />

        <g>
          {ordered.map((p) => (
            <PartView key={p.id} part={p} reading={readings.get(p.id)} vmax={vmax} selected={p.id === selectedId} />
          ))}
        </g>

        <g filter="url(#glow)" pointerEvents="none">
          {parts.flatMap((p) =>
            flowPaths(p, readings.get(p.id))
              .filter((f) => Math.abs(f.i) > 1e-7)
              .map((f) => (
                <path
                  key={f.key}
                  d={f.d}
                  transform={f.transform}
                  fill="none"
                  stroke="#fff5b0"
                  strokeWidth={4}
                  strokeLinecap="round"
                  strokeDasharray="0.01 18"
                  strokeDashoffset={-(phases.get(f.key) ?? 0)}
                  opacity={Math.min(1, 0.45 + Math.log10(1 + Math.abs(f.i) / 1e-4) / 3)}
                />
              )),
          )}
        </g>

        <g pointerEvents="none">
          {[...pinCount.values()].map(({ pt, n }) =>
            n >= 3 ? (
              <circle key={ptKey(pt)} cx={pt.x * G} cy={pt.y * G} r={4.5} fill={voltColor(nodeVoltage(pt), vmax)} stroke="#0b1224" strokeWidth={1.2} />
            ) : n === 1 ? (
              <circle key={ptKey(pt)} cx={pt.x * G} cy={pt.y * G} r={4} fill="#0b1224" stroke="#ff6b8a" strokeWidth={1.8} />
            ) : null,
          )}
        </g>

        <g pointerEvents="none" className="labels">
          {parts.map((p) => {
            const label = partLabel(p)
            if (!label) return null
            let x: number
            let y: number
            if (isTransistor(p)) {
              const c = transistorLocal(p, 1.5, 0)
              x = c.x * G
              y = c.y * G - 32
            } else {
              const dx = p.b.x - p.a.x
              const dy = p.b.y - p.a.y
              const len = Math.hypot(dx, dy) || 1
              let nx = -dy / len
              let ny = dx / len
              if (nx - ny < 0) {
                nx = -nx
                ny = -ny
              }
              const off = p.kind === 'ac' || p.kind === 'lamp' ? 30 : 22
              x = ((p.a.x + p.b.x) / 2) * G + nx * off
              y = ((p.a.y + p.b.y) / 2) * G + ny * off + 4
              if (Math.abs(nx) > 0.5) x += 8
            }
            return (
              <text key={p.id} x={x} y={y} textAnchor={isTransistor(p) || Math.abs(p.b.x - p.a.x) > 0 ? 'middle' : 'start'} className="part-label">
                {label}
              </text>
            )
          })}
        </g>

        {selected && !isTransistor(selected) && selected.kind !== 'ground' && (
          <g>
            {(['a', 'b'] as const).map((w) => (
              <circle key={w} data-handle={`${selected.id}|${w}`} cx={selected[w].x * G} cy={selected[w].y * G} r={7} className="handle" />
            ))}
          </g>
        )}

        {ghost && (
          <g pointerEvents="none">
            <PartView part={ghost} vmax={vmax} ghost />
          </g>
        )}

        {tool !== 'select' && hover && !drag && (
          <circle cx={hover.pt.x * G} cy={hover.pt.y * G} r={5} fill="none" stroke="#38e8ff" strokeWidth={1.5} pointerEvents="none" />
        )}

        <g pointerEvents="none">
          {bursts.map((b) => {
            const t = (now - b.t0) / 1000
            if (t > 1.4) return null
            return (
              <g key={b.id} transform={`translate(${b.x * G} ${b.y * G})`}>
                <circle r={8 + t * 70} fill="none" stroke={b.color} strokeWidth={4 * (1 - t / 1.4)} opacity={1 - t / 1.4} filter="url(#glow)" />
                {Array.from({ length: 10 }, (_, i) => {
                  const ang = (i / 10) * Math.PI * 2 + b.id
                  const r0 = 6 + t * 50
                  const r1 = r0 + 10
                  return (
                    <line
                      key={i}
                      x1={Math.cos(ang) * r0}
                      y1={Math.sin(ang) * r0}
                      x2={Math.cos(ang) * r1}
                      y2={Math.sin(ang) * r1}
                      stroke="#fff3a0"
                      strokeWidth={2}
                      opacity={Math.max(0, 1 - t)}
                    />
                  )
                })}
                {[0, 1, 2].map((i) => (
                  <circle key={`s${i}`} cx={(i - 1) * 8} cy={-t * 60 - i * 6} r={6 + t * 14} fill="#7d8597" opacity={Math.max(0, 0.45 * (1 - t / 1.4))} filter="url(#halo)" />
                ))}
              </g>
            )
          })}
        </g>
      </svg>
      {tooltip && hover && (
        <div className="tooltip" style={{ left: hover.cx + 16, top: hover.cy + 16 }}>
          <div className="tooltip-title">{tooltip.title}</div>
          {tooltip.lines.map((l) => (
            <div key={l}>{l}</div>
          ))}
        </div>
      )}
      <div className="zoom-controls">
        <button onClick={() => setView((v) => zoomAt(v, 1.25, size))} title="Zoom in">
          +
        </button>
        <button onClick={() => setView((v) => zoomAt(v, 0.8, size))} title="Zoom out">
          −
        </button>
        <button onClick={fit} title="Fit circuit to view">
          ⤢
        </button>
      </div>
    </div>
  )
}

function zoomAt(v: View, factor: number, size: { w: number; h: number }): View {
  const scale = Math.min(4, Math.max(0.3, v.scale * factor))
  const cx = v.x + size.w / 2 / v.scale
  const cy = v.y + size.h / 2 / v.scale
  return { scale, x: cx - size.w / 2 / scale, y: cy - size.h / 2 / scale }
}
