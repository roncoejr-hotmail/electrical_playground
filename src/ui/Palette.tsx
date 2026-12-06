import { memo } from 'react'
import type { Tool } from '../editor/Board'
import { CATALOG, PALETTE } from '../sim/catalog'
import { PartIcon } from './PartIcon'

interface Props {
  tool: Tool
  setTool: (t: Tool) => void
}

export const Palette = memo(function Palette({ tool, setTool }: Props) {
  return (
    <aside className="palette">
      <button className={`tool select-tool ${tool === 'select' ? 'active' : ''}`} onClick={() => setTool('select')} title="Select, move and click parts (Esc)">
        <svg width={22} height={22} viewBox="0 0 24 24">
          <path d="M5 3 L19 12 L12 13.5 L9 20 Z" fill="currentColor" />
        </svg>
        <span>Select / Move</span>
      </button>
      {PALETTE.map((group) => (
        <div key={group.category} className="palette-group">
          <div className="palette-title">{group.category}</div>
          <div className="palette-grid">
            {group.kinds.map((k) => (
              <button
                key={k}
                className={`tool ${tool === k ? 'active' : ''}`}
                onClick={() => setTool(tool === k ? 'select' : k)}
                title={`${CATALOG[k].name}${CATALOG[k].hotkey ? ` (${CATALOG[k].hotkey.toUpperCase()})` : ''} — ${
                  CATALOG[k].placement === 'drag' ? 'drag on the board to place' : 'click on the board to place'
                }`}
              >
                <PartIcon kind={k} />
                <span>{CATALOG[k].name}</span>
              </button>
            ))}
          </div>
        </div>
      ))}
    </aside>
  )
})
