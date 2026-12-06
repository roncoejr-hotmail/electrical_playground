import { CATALOG } from '../sim/catalog'
import type { Part, PartKind } from '../sim/types'
import { PartView } from '../editor/PartView'

const ICON_PARTS: Partial<Record<PartKind, Pick<Part, 'a' | 'b'>>> = {
  npn: { a: { x: 0, y: 2 }, b: { x: 0, y: 2 } },
  pnp: { a: { x: 0, y: 2 }, b: { x: 0, y: 2 } },
  ground: { a: { x: 2, y: 1 }, b: { x: 2, y: 1 } },
}

/** Small static rendering of a part's schematic symbol. */
export function PartIcon({ kind, size = 44 }: { kind: PartKind; size?: number }) {
  const geo = ICON_PARTS[kind] ?? { a: { x: 0, y: 2 }, b: { x: 4, y: 2 } }
  const part: Part = { id: `icon-${kind}`, kind, ...geo, rot: 0, props: { ...CATALOG[kind].defaults } }
  if (kind === 'led') part.props.color = 'green'
  const fake = kind === 'led' || kind === 'lamp' ? { currents: [0.015, -0.015], terminalV: [1, 1], vab: 2, current: 0.015, power: 0.3, heat: 0, brightness: 0.8 } : undefined
  return (
    <svg width={size} height={size * 0.75} viewBox="-6 6 92 70" className="part-icon">
      <defs>
        <filter id="halo" x="-100%" y="-100%" width="300%" height="300%">
          <feGaussianBlur stdDeviation="6" />
        </filter>
      </defs>
      <PartView part={part} reading={fake} vmax={1} />
    </svg>
  )
}
