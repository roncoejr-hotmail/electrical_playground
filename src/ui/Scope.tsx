import { useEffect, useRef } from 'react'
import { si } from '../format'

export interface Sample {
  t: number
  v: number
  i: number
}

interface Props {
  samples: Sample[]
  vLabel: string
  iLabel: string
}

/** Mini oscilloscope with auto-scaled voltage and current traces. */
export function Scope({ samples, vLabel, iLabel }: Props) {
  const ref = useRef<HTMLCanvasElement>(null)
  const vmax = Math.max(1e-9, ...samples.map((s) => Math.abs(s.v)))
  const imax = Math.max(1e-12, ...samples.map((s) => Math.abs(s.i)))
  useEffect(() => {
    const c = ref.current
    if (!c) return
    const dpr = window.devicePixelRatio || 1
    const w = c.clientWidth
    const h = c.clientHeight
    c.width = w * dpr
    c.height = h * dpr
    const ctx = c.getContext('2d')!
    ctx.scale(dpr, dpr)
    ctx.clearRect(0, 0, w, h)
    ctx.strokeStyle = '#1b2a48'
    ctx.lineWidth = 1
    for (let i = 1; i < 8; i++) {
      ctx.beginPath()
      ctx.moveTo((w * i) / 8, 0)
      ctx.lineTo((w * i) / 8, h)
      ctx.stroke()
    }
    for (let i = 1; i < 4; i++) {
      ctx.beginPath()
      ctx.moveTo(0, (h * i) / 4)
      ctx.lineTo(w, (h * i) / 4)
      ctx.stroke()
    }
    if (samples.length < 2) return
    const t0 = samples[0].t
    const span = Math.max(samples[samples.length - 1].t - t0, 1e-6)
    const trace = (key: 'v' | 'i', max: number, color: string) => {
      ctx.strokeStyle = color
      ctx.lineWidth = 2
      ctx.shadowColor = color
      ctx.shadowBlur = 6
      ctx.beginPath()
      samples.forEach((s, k) => {
        const x = ((s.t - t0) / span) * w
        const y = h / 2 - (s[key] / max) * (h / 2 - 6)
        if (k === 0) ctx.moveTo(x, y)
        else ctx.lineTo(x, y)
      })
      ctx.stroke()
      ctx.shadowBlur = 0
    }
    trace('v', vmax, '#38e8ff')
    trace('i', imax, '#ffd166')
  }, [samples, vmax, imax])
  return (
    <div className="scope">
      <canvas ref={ref} />
      <div className="scope-legend">
        <span style={{ color: '#38e8ff' }}>
          {vLabel} ±{si(vmax, 'V')}
        </span>
        <span style={{ color: '#ffd166' }}>
          {iLabel} ±{si(imax, 'A')}
        </span>
      </div>
    </div>
  )
}
