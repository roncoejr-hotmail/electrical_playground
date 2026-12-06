import { useState } from 'react'
import type { ReactNode } from 'react'
import { parseSI, si } from '../format'
import { CATALOG, LAMP_POWER, LED_MAX_CURRENT, ledColor, num } from '../sim/catalog'
import type { PropSpec } from '../sim/catalog'
import { SHORT_CIRCUIT_AMPS } from '../sim/engine'
import type { Part, PartReading, PropValue } from '../sim/types'
import { PartIcon } from './PartIcon'
import { Scope } from './Scope'
import type { Sample } from './Scope'

interface Props {
  part: Part | undefined
  reading: PartReading | undefined
  samples: Sample[]
  onProp: (key: string, value: PropValue) => void
  onRotate: () => void
  onFlip: () => void
  onDelete: () => void
  onRepair: () => void
}

function Row({ label, value, accent }: { label: string; value: ReactNode; accent?: string }) {
  return (
    <div className="row">
      <span className="row-label">{label}</span>
      <span className="row-value" style={accent ? { color: accent } : undefined}>
        {value}
      </span>
    </div>
  )
}

function Meter({ label, value, max, color, danger }: { label: string; value: number; max: number; color: string; danger?: number }) {
  const pct = Math.max(0, Math.min(1, value / max))
  return (
    <div className="meter">
      <div className="meter-label">{label}</div>
      <div className="meter-track">
        {danger !== undefined && <div className="meter-danger" style={{ left: `${(danger / max) * 100}%` }} />}
        <div className="meter-fill" style={{ width: `${pct * 100}%`, background: color, boxShadow: `0 0 12px ${color}` }} />
      </div>
    </div>
  )
}

function PropControl({ spec, value, onChange }: { spec: PropSpec; value: PropValue | undefined; onChange: (v: PropValue) => void }) {
  const [text, setText] = useState<string | null>(null)
  if (spec.type === 'toggle') {
    return (
      <label className="prop toggle">
        <span>{spec.label}</span>
        <button className={`switch-btn ${value ? 'on' : ''}`} onClick={() => onChange(!value)}>
          <span />
        </button>
      </label>
    )
  }
  if (spec.type === 'select') {
    return (
      <label className="prop">
        <span>{spec.label}</span>
        <select value={String(value)} onChange={(e) => onChange(spec.key === 'color' ? e.target.value : parseFloat(e.target.value))}>
          {spec.options!.map((o) => (
            <option key={o.value} value={o.value}>
              {o.label}
            </option>
          ))}
        </select>
      </label>
    )
  }
  const v = num(value, spec.min ?? 0)
  const min = spec.min ?? 0
  const max = spec.max ?? 100
  const toSlider = (x: number) => (spec.log ? Math.log10(x) : x)
  const fromSlider = (s: number) => {
    if (!spec.log) return s
    const raw = 10 ** s
    const mag = 10 ** Math.floor(Math.log10(raw))
    return Math.round((raw / mag) * 100) / 100 * mag
  }
  return (
    <div className="prop">
      <div className="prop-head">
        <span>{spec.label}</span>
        <input
          className="prop-text"
          value={text ?? si(v, spec.unit ?? '')}
          onFocus={(e) => {
            setText(si(v, '').trim())
            requestAnimationFrame(() => e.target.select())
          }}
          onChange={(e) => setText(e.target.value)}
          onBlur={() => {
            const parsed = text !== null ? parseSI(text) : null
            if (parsed !== null) onChange(Math.min(max, Math.max(min, parsed)))
            setText(null)
          }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') (e.target as HTMLInputElement).blur()
            if (e.key === 'Escape') setText(null)
          }}
        />
      </div>
      <input
        type="range"
        min={toSlider(min)}
        max={toSlider(max)}
        step={spec.log ? 0.005 : (spec.step ?? 0.1)}
        value={toSlider(v)}
        onChange={(e) => onChange(fromSlider(parseFloat(e.target.value)))}
      />
    </div>
  )
}

function Readings({ part, r }: { part: Part; r: PartReading }) {
  const V = Math.abs(r.vab)
  const I = Math.abs(r.current)
  switch (part.kind) {
    case 'battery':
    case 'ac': {
      const short = I > SHORT_CIRCUIT_AMPS
      return (
        <>
          {short && <div className="warning">Short circuit! Huge current is draining the battery.</div>}
          <Row label="Terminal voltage" value={si(-r.vab, 'V')} />
          <Row label="Current delivered" value={si(r.current, 'A')} />
          <Row label="Power delivered" value={si(-r.power, 'W')} />
        </>
      )
    }
    case 'resistor': {
      const R = num(part.props.resistance, 1000)
      const rating = num(part.props.rating, 0.25)
      return (
        <>
          <div className="equation">
            <span className="eq-v">{si(V, 'V')}</span> = <span className="eq-i">{si(I, 'A')}</span> × <span className="eq-r">{si(R, 'Ω')}</span>
            <div className="eq-caption">V = I × R</div>
          </div>
          <Row label="Power (heat)" value={`${si(r.power, 'W')} of ${si(rating, 'W')}`} />
          <Meter label="Temperature" value={r.heat} max={1} color={r.heat > 0.5 ? '#ff5a2a' : '#ffb03b'} danger={0.5} />
        </>
      )
    }
    case 'lamp': {
      const vr = num(part.props.ratedVoltage, 6)
      return (
        <>
          <Row label="Voltage" value={si(V, 'V')} />
          <Row label="Current" value={si(I, 'A')} />
          <Row label="Filament resistance" value={si((vr * vr) / LAMP_POWER, 'Ω')} />
          <Meter label={`Brightness ${Math.round(r.brightness * 100)}%`} value={r.brightness} max={3} color="#ffd34d" danger={1} />
        </>
      )
    }
    case 'capacitor': {
      const C = num(part.props.capacitance, 1e-4)
      const rating = num(part.props.rating, 16)
      return (
        <>
          <Row label="Voltage" value={si(V, 'V')} />
          {/* A burnt capacitor is an open circuit: its terminal voltage isn't stored charge. */}
          {!part.broken && <Row label="Charge  Q = C·V" value={si(C * V, 'C')} />}
          {!part.broken && <Row label="Energy  ½CV²" value={si(0.5 * C * V * V, 'J')} />}
          <Row label={Math.abs(r.current) < 1e-9 ? 'Current' : r.current * r.vab > 0 ? 'Charging' : 'Discharging'} value={si(I, 'A')} />
          <Meter label={`Voltage vs ${rating} V rating`} value={V} max={rating * 1.25} color="#5fd4ff" danger={rating} />
        </>
      )
    }
    case 'inductor': {
      const L = num(part.props.inductance, 1)
      return (
        <>
          <Row label="Current" value={si(I, 'A')} />
          <Row label="Voltage" value={si(V, 'V')} />
          <Row label="Energy  ½LI²" value={si(0.5 * L * I * I, 'J')} />
        </>
      )
    }
    case 'switch':
      return (
        <>
          <Row label="State" value={part.props.closed ? 'Closed' : 'Open'} accent={part.props.closed ? '#4dffa6' : '#ff8fa3'} />
          <Row label="Current" value={si(I, 'A')} />
          <Row label="Voltage across" value={si(V, 'V')} />
        </>
      )
    case 'diode':
    case 'led': {
      const state = r.current > 1e-4 ? 'Conducting (forward)' : r.vab < -0.1 ? 'Blocking (reverse)' : 'Off'
      return (
        <>
          <Row label="State" value={state} accent={r.current > 1e-4 ? '#4dffa6' : '#ff8fa3'} />
          <Row label="Voltage drop" value={si(r.vab, 'V')} />
          <Row label="Current" value={si(r.current, 'A')} />
          {part.kind === 'led' && (
            <>
              <Row label="Forward voltage" value={si(ledColor(part.props.color).vf, 'V')} />
              <Meter label={`Current (max ${si(LED_MAX_CURRENT, 'A')})`} value={Math.max(0, r.current)} max={0.05} color={ledColor(part.props.color).hex} danger={LED_MAX_CURRENT} />
            </>
          )}
        </>
      )
    }
    case 'npn':
    case 'pnp': {
      const ib = Math.abs(r.currents[0])
      const ic = Math.abs(r.currents[1])
      const pol = part.kind === 'npn' ? 1 : -1
      const vbe = pol * (r.terminalV[0] - r.terminalV[2])
      const vce = pol * (r.terminalV[1] - r.terminalV[2])
      const region = vbe < 0.5 || ib < 1e-7 ? 'Cutoff (off)' : vce < 0.3 ? 'Saturation (fully on)' : 'Active (amplifying)'
      return (
        <>
          <Row label="Region" value={region} accent={region.startsWith('Cutoff') ? '#ff8fa3' : '#4dffa6'} />
          <Row label="Base current Ib" value={si(ib, 'A')} />
          <Row label="Collector current Ic" value={si(ic, 'A')} />
          <Row label="Gain Ic ÷ Ib" value={ib > 1e-9 ? `${(ic / ib).toFixed(1)}×` : '—'} />
          <Row label={part.kind === 'npn' ? 'Vbe' : 'Veb'} value={si(vbe, 'V')} />
          <Row label={part.kind === 'npn' ? 'Vce' : 'Vec'} value={si(vce, 'V')} />
          <Meter label="Temperature" value={r.heat} max={1} color="#ff8a3b" />
        </>
      )
    }
    case 'wire':
      return (
        <>
          <Row label="Voltage" value={si(r.terminalV[0], 'V')} />
          <Row label="Current" value={si(I, 'A')} />
        </>
      )
    case 'ground':
      return <Row label="Voltage" value="0 V (reference)" />
  }
}

export function Inspector({ part, reading, samples, onProp, onRotate, onFlip, onDelete, onRepair }: Props) {
  if (!part) {
    return (
      <aside className="inspector">
        <h2>How to play</h2>
        <ul className="howto">
          <li>
            <b>Place:</b> pick a part on the left, then drag on the board from one pin to the other.
          </li>
          <li>
            <b>Wire:</b> choose Wire (W) and drag between pins. Dropping a pin onto a wire connects it.
          </li>
          <li>
            <b>Edit:</b> click a part to select it and tweak it here. Drag the round handles to stretch it.
          </li>
          <li>
            <b>Switches:</b> click to flip them.
          </li>
          <li>
            <b>Read:</b> hover any wire or part for live voltage &amp; current.
          </li>
          <li>
            <b>Keys:</b> R rotate · F flip · Del delete · Space pause · Ctrl+Z undo · Shift keeps placing.
          </li>
          <li>
            <b>Navigate:</b> drag empty space to pan, scroll to zoom.
          </li>
        </ul>
        <div className="legend">
          <div className="legend-bar" />
          <div className="legend-labels">
            <span>− V</span>
            <span>0 V</span>
            <span>+ V</span>
          </div>
          <p>Wire colors show voltage. Moving sparks show current.</p>
        </div>
      </aside>
    )
  }
  const info = CATALOG[part.kind]
  const isBjt = part.kind === 'npn' || part.kind === 'pnp'
  const twoTerminal = !isBjt && part.kind !== 'ground'
  return (
    <aside className="inspector">
      <div className="insp-head">
        <PartIcon kind={part.kind} size={56} />
        <div>
          <h2>{info.name}</h2>
          {part.broken && <div className="broken-tag">Burnt out</div>}
        </div>
      </div>
      {part.broken && (
        <button className="btn primary wide" onClick={onRepair}>
          Repair
        </button>
      )}
      {info.props.length > 0 && (
        <section>
          {info.props.map((spec) => (
            <PropControl key={`${part.id}:${spec.key}`} spec={spec} value={part.props[spec.key]} onChange={(v) => onProp(spec.key, v)} />
          ))}
        </section>
      )}
      {reading && (
        <section className="readings">
          <h3>Live readings</h3>
          <Readings part={part} r={reading} />
        </section>
      )}
      {part.kind !== 'ground' && (
        <Scope samples={samples} vLabel={isBjt ? 'Vce' : 'Voltage'} iLabel={isBjt ? 'Ic' : 'Current'} />
      )}
      <div className="actions">
        <button className="btn" onClick={onRotate} title="Rotate (R)">
          Rotate
        </button>
        {twoTerminal && (
          <button className="btn" onClick={onFlip} title="Flip direction (F)">
            Flip
          </button>
        )}
        {isBjt && (
          <button className="btn" onClick={() => onProp('mirror', !part.props.mirror)}>
            Mirror
          </button>
        )}
        <button className="btn danger" onClick={onDelete} title="Delete (Del)">
          Delete
        </button>
      </div>
      <section className="learn">
        <h3>Learn</h3>
        <p>{info.summary}</p>
        <p className="analogy">
          <b>Think of it like:</b> {info.analogy}
        </p>
        {info.formula && <div className="formula">{info.formula}</div>}
        <ul>
          {info.tips.map((t) => (
            <li key={t}>{t}</li>
          ))}
        </ul>
      </section>
    </aside>
  )
}
