import { ledColor } from '../sim/catalog'
import { SHORT_CIRCUIT_AMPS } from '../sim/engine'
import type { Part, PartReading } from '../sim/types'
import { BODY, G, heatColor, voltColor } from './colors'
import { BJT_PATHS, transistorTransform, twoTerminalFrame } from './shapes'

interface Props {
  part: Part
  reading?: PartReading
  vmax: number
  selected?: boolean
  ghost?: boolean
}

const BODY_HALF: Record<string, number> = {
  wire: 0,
  resistor: 20,
  capacitor: 5,
  inductor: 20,
  battery: 6,
  ac: 16,
  lamp: 14,
  switch: 16,
  diode: 9,
  led: 9,
}

const SEL = '#38e8ff'
const BROKEN = '#5b6070'

function Plus({ x, y, color }: { x: number; y: number; color: string }) {
  return <path d={`M${x - 4} ${y} h8 M${x} ${y - 4} v8`} stroke={color} strokeWidth={1.6} />
}

function Body({ part, r }: { part: Part; r?: PartReading }) {
  const { len } = twoTerminalFrame(part)
  const cx = len / 2
  const broken = !!part.broken
  const stroke = broken ? BROKEN : BODY
  const heat = r?.heat ?? 0
  switch (part.kind) {
    case 'resistor': {
      const pts = [`${cx - 20},0`]
      for (let i = 0; i < 6; i++) pts.push(`${cx - 20 + ((i + 0.5) * 40) / 6},${i % 2 ? 7 : -7}`)
      pts.push(`${cx + 20},0`)
      const color = broken ? BROKEN : heatColor(heat)
      return (
        <g>
          {heat > 0.25 && !broken && (
            <polyline points={pts.join(' ')} fill="none" stroke="#ff5a2a" strokeWidth={9} opacity={Math.min(0.8, heat)} filter="url(#halo)" />
          )}
          <polyline points={pts.join(' ')} fill="none" stroke={color} strokeWidth={2.6} strokeLinejoin="round" />
          {broken && <path d={`M${cx - 4} -10 l6 7 -5 4 7 9`} stroke="#ff6b4a" strokeWidth={1.5} fill="none" />}
        </g>
      )
    }
    case 'capacitor': {
      const charge = Math.min(1, Math.abs(r?.vab ?? 0) / 9)
      const posLeft = (r?.vab ?? 0) >= 0
      return (
        <g>
          {charge > 0.02 && !broken && (
            <rect x={cx - 5} y={-13} width={10} height={26} fill="#5fd4ff" opacity={charge * 0.45} filter="url(#halo)" />
          )}
          <line x1={cx - 5} y1={-14} x2={cx - 5} y2={14} stroke={stroke} strokeWidth={3} />
          <line x1={cx + 5} y1={-14} x2={cx + 5} y2={14} stroke={stroke} strokeWidth={3} />
          {charge > 0.05 && !broken && (
            <g opacity={0.4 + charge * 0.6}>
              <Plus x={posLeft ? cx - 12 : cx + 12} y={-16} color="#ffd166" />
              <path d={`M${(posLeft ? cx + 12 : cx - 12) - 4} -16 h8`} stroke="#7cc6ff" strokeWidth={1.6} />
            </g>
          )}
          {broken && <circle cx={cx} cy={0} r={10} fill="#2a2d36" stroke="#ff6b4a" strokeDasharray="3 3" />}
        </g>
      )
    }
    case 'inductor': {
      const glow = Math.min(1, Math.abs(r?.current ?? 0) / 0.05)
      const d = `M${cx - 20} 0 a5 5 0 0 1 10 0 a5 5 0 0 1 10 0 a5 5 0 0 1 10 0 a5 5 0 0 1 10 0`
      return (
        <g>
          {glow > 0.05 && <path d={d} fill="none" stroke="#9b7bff" strokeWidth={8} opacity={glow * 0.6} filter="url(#halo)" />}
          <path d={d} fill="none" stroke={stroke} strokeWidth={2.6} />
        </g>
      )
    }
    case 'battery': {
      const short = Math.abs(r?.current ?? 0) > SHORT_CIRCUIT_AMPS
      return (
        <g>
          <line x1={cx - 6} y1={-8} x2={cx - 6} y2={8} stroke={stroke} strokeWidth={5} />
          <line x1={cx + 6} y1={-16} x2={cx + 6} y2={16} stroke={stroke} strokeWidth={2.5} />
          <Plus x={cx + 15} y={-14} color="#ffd166" />
          <path d={`M${cx - 19} -14 h8`} stroke="#7cc6ff" strokeWidth={1.6} />
          {short && (
            <g filter="url(#glow)" className="sparks">
              {Array.from({ length: 6 }, (_, i) => {
                const ang = i * 2.39 + 0.4
                const l = 10 + ((i * 7) % 5) * 3
                return <line key={i} x1={cx} y1={0} x2={cx + Math.cos(ang) * l} y2={Math.sin(ang) * l} stroke="#fff3a0" strokeWidth={1.5} />
              })}
            </g>
          )}
        </g>
      )
    }
    case 'ac':
      return (
        <g>
          <circle cx={cx} cy={0} r={16} fill="#0b1224" stroke={stroke} strokeWidth={2.4} />
          <path d={`M${cx - 10} 0 q5 -13 10 0 t10 0`} fill="none" stroke="#5fd4ff" strokeWidth={2.2} />
        </g>
      )
    case 'lamp': {
      const b = broken ? 0 : Math.min(1.5, r?.brightness ?? 0)
      return (
        <g>
          {b > 0.02 && <circle cx={cx} cy={0} r={14 + 26 * Math.min(b, 1.2)} fill="#ffd34d" opacity={Math.min(0.75, b * 0.6)} filter="url(#halo)" />}
          <circle cx={cx} cy={0} r={14} fill={b > 0.02 ? `rgba(255, 226, 120, ${Math.min(0.9, b * 0.8)})` : '#0b1224'} stroke={stroke} strokeWidth={2.4} />
          <path
            d={broken ? `M${cx - 10} 0 q4 -8 7 -2 M${cx + 3} 2 q4 6 7 -2` : `M${cx - 10} 0 q5 -12 10 0 q5 12 10 0`}
            fill="none"
            stroke={b > 0.3 ? '#fffbe6' : stroke}
            strokeWidth={1.6}
          />
        </g>
      )
    }
    case 'switch': {
      const closed = !!part.props.closed
      return (
        <g>
          <circle cx={cx - 16} cy={0} r={3.2} fill={BODY} />
          <circle cx={cx + 16} cy={0} r={3.2} fill={BODY} />
          <line x1={cx - 16} y1={0} x2={closed ? cx + 16 : cx + 12} y2={closed ? 0 : -15} stroke={closed ? '#4dffa6' : '#ff8fa3'} strokeWidth={3.2} strokeLinecap="round" />
        </g>
      )
    }
    case 'diode':
    case 'led': {
      const isLed = part.kind === 'led'
      const color = isLed ? ledColor(part.props.color).hex : BODY
      const b = broken ? 0 : Math.min(1.5, r?.brightness ?? 0)
      return (
        <g>
          {isLed && b > 0.02 && <circle cx={cx} cy={0} r={10 + 22 * Math.min(b, 1.2)} fill={color} opacity={Math.min(0.85, b * 0.7)} filter="url(#halo)" />}
          <path
            d={`M${cx - 9} -9 L${cx - 9} 9 L${cx + 9} 0 Z`}
            fill={isLed ? (b > 0.02 ? color : `${color}33`) : '#0b1224'}
            fillOpacity={isLed ? Math.max(0.25, Math.min(1, b)) : 1}
            stroke={broken ? BROKEN : color}
            strokeWidth={2.2}
            strokeLinejoin="round"
          />
          <line x1={cx + 9} y1={-10} x2={cx + 9} y2={10} stroke={broken ? BROKEN : color} strokeWidth={2.6} />
          {isLed && (
            <g stroke={broken ? BROKEN : color} strokeWidth={1.4} fill="none" opacity={0.9}>
              <path d={`M${cx - 1} -12 l6 -8 M${cx + 5} -20 l-4 0 M${cx + 5} -20 l0 4`} />
              <path d={`M${cx + 5} -11 l6 -8 M${cx + 11} -19 l-4 0 M${cx + 11} -19 l0 4`} />
            </g>
          )}
          {broken && <path d={`M${cx - 6} -6 l12 12 M${cx + 6} -6 l-12 12`} stroke="#ff6b4a" strokeWidth={1.6} />}
        </g>
      )
    }
  }
  return null
}

export function PartView({ part, reading, vmax, selected, ghost }: Props) {
  const tv = reading?.terminalV
  if (part.kind === 'npn' || part.kind === 'pnp') {
    const broken = !!part.broken
    const stroke = broken ? BROKEN : BODY
    const isNpn = part.kind === 'npn'
    const heat = reading?.heat ?? 0
    return (
      <g data-part-id={ghost ? undefined : part.id} opacity={ghost ? 0.55 : 1} className="part">
        <g transform={transistorTransform(part)}>
          {selected && <circle cx={30} cy={0} r={30} fill={SEL} opacity={0.18} filter="url(#halo)" />}
          <circle cx={30} cy={0} r={34} fill="transparent" />
          {heat > 0.25 && !broken && <circle cx={30} cy={0} r={24} fill="#ff5a2a" opacity={Math.min(0.7, heat)} filter="url(#halo)" />}
          <circle cx={30} cy={0} r={23} fill="#0b1224" stroke={selected ? SEL : stroke} strokeWidth={2} opacity={0.95} />
          <path d={BJT_PATHS.base} stroke={voltColor(tv?.[0], vmax)} strokeWidth={3} fill="none" />
          <path d={BJT_PATHS.collector} stroke={voltColor(tv?.[1], vmax)} strokeWidth={3} fill="none" strokeLinejoin="round" />
          <path d={BJT_PATHS.emitter} stroke={voltColor(tv?.[2], vmax)} strokeWidth={3} fill="none" strokeLinejoin="round" />
          <line x1={24} y1={-13} x2={24} y2={13} stroke={stroke} strokeWidth={3.5} />
          {isNpn ? (
            <path d="M38 16.5 L29.9 14.8 L34.1 9.2 Z" fill={stroke} stroke={stroke} strokeWidth={1.5} strokeLinejoin="round" />
          ) : (
            <path d="M27 8.25 L36.1 10.7 L31.9 16.3 Z" fill={stroke} stroke={stroke} strokeWidth={1.5} strokeLinejoin="round" />
          )}
          {broken && <path d="M22 -10 l14 20 M36 -10 l-14 20" stroke="#ff6b4a" strokeWidth={1.8} />}
        </g>
      </g>
    )
  }

  if (part.kind === 'ground') {
    const x = part.a.x * G
    const y = part.a.y * G
    return (
      <g data-part-id={ghost ? undefined : part.id} opacity={ghost ? 0.55 : 1} className="part">
        {selected && <circle cx={x} cy={y + 12} r={18} fill={SEL} opacity={0.2} filter="url(#halo)" />}
        <rect x={x - 14} y={y - 4} width={28} height={30} fill="transparent" />
        <path d={`M${x} ${y} v10 M${x - 12} ${y + 10} h24 M${x - 7} ${y + 15} h14 M${x - 3} ${y + 20} h6`} stroke={selected ? SEL : voltColor(0, vmax)} strokeWidth={2.4} />
      </g>
    )
  }

  const { len, transform } = twoTerminalFrame(part)
  const half = Math.min(BODY_HALF[part.kind] ?? 0, len / 2)
  const ca = voltColor(tv?.[0], vmax)
  const cb = voltColor(tv?.[1], vmax)
  return (
    <g data-part-id={ghost ? undefined : part.id} opacity={ghost ? 0.55 : 1} className="part">
      <g transform={transform}>
        {selected && <line x1={0} y1={0} x2={len} y2={0} stroke={SEL} strokeWidth={part.kind === 'wire' ? 12 : 30} strokeLinecap="round" opacity={0.22} filter="url(#halo)" />}
        <line x1={0} y1={0} x2={len} y2={0} stroke="transparent" strokeWidth={part.kind === 'wire' ? 12 : 30} strokeLinecap="round" />
        {part.kind === 'wire' ? (
          <line x1={0} y1={0} x2={len} y2={0} stroke={tv ? voltColor((tv[0] + tv[1]) / 2, vmax) : ca} strokeWidth={3.5} strokeLinecap="round" />
        ) : (
          <>
            <line x1={0} y1={0} x2={len / 2 - half} y2={0} stroke={ca} strokeWidth={3.5} strokeLinecap="round" />
            <line x1={len / 2 + half} y1={0} x2={len} y2={0} stroke={cb} strokeWidth={3.5} strokeLinecap="round" />
            <Body part={part} r={reading} />
          </>
        )}
      </g>
    </g>
  )
}
