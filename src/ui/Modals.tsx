import type { ReactNode } from 'react'
import type { Lesson } from '../lessons/lessons'
import { CATALOG, PALETTE } from '../sim/catalog'
import { PartIcon } from './PartIcon'

function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div className="modal-backdrop" onPointerDown={onClose}>
      <div className="modal" onPointerDown={(e) => e.stopPropagation()}>
        <div className="modal-head">
          <h2>{title}</h2>
          <button className="icon-btn" onClick={onClose} title="Close">
            ✕
          </button>
        </div>
        <div className="modal-body">{children}</div>
      </div>
    </div>
  )
}

export function LessonPicker({
  lessons,
  progress,
  current,
  onPick,
  onSandbox,
  onClose,
}: {
  lessons: Lesson[]
  progress: Record<string, string[]>
  current: number | null
  onPick: (i: number) => void
  onSandbox: () => void
  onClose: () => void
}) {
  return (
    <Modal title="Lessons" onClose={onClose}>
      <div className="lesson-grid">
        {lessons.map((l, i) => {
          const done = (progress[l.id] ?? []).length
          const complete = done >= l.goals.length
          return (
            <button key={l.id} className={`lesson-tile ${current === i ? 'current' : ''} ${complete ? 'complete' : ''}`} onClick={() => onPick(i)}>
              <div className="tile-num">{complete ? '✓' : i + 1}</div>
              <div className="tile-title">{l.title}</div>
              <div className="tile-tag">{l.tagline}</div>
              <div className="tile-stars">
                {l.goals.map((g, k) => (
                  <span key={g.id} className={k < done ? 'on' : ''}>
                    ★
                  </span>
                ))}
              </div>
            </button>
          )
        })}
        <button className="lesson-tile sandbox" onClick={onSandbox}>
          <div className="tile-num">∞</div>
          <div className="tile-title">Free Sandbox</div>
          <div className="tile-tag">Build anything you like. Saved automatically.</div>
        </button>
      </div>
    </Modal>
  )
}

export function PartsGuide({ onClose }: { onClose: () => void }) {
  return (
    <Modal title="Parts Guide" onClose={onClose}>
      {PALETTE.map((g) => (
        <section key={g.category} className="guide-section">
          <h3>{g.category}</h3>
          <div className="guide-grid">
            {g.kinds.map((k) => {
              const info = CATALOG[k]
              return (
                <article key={k} className="guide-card">
                  <div className="guide-head">
                    <PartIcon kind={k} size={64} />
                    <h4>{info.name}</h4>
                  </div>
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
                </article>
              )
            })}
          </div>
        </section>
      ))}
    </Modal>
  )
}
