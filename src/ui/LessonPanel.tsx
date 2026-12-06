import { useState } from 'react'
import type { Lesson } from '../lessons/lessons'

interface Props {
  lesson: Lesson
  index: number
  total: number
  done: Set<string>
  onNext: () => void
  onRestart: () => void
  onPick: () => void
}

export function LessonPanel({ lesson, index, total, done, onNext, onRestart, onPick }: Props) {
  const [collapsed, setCollapsed] = useState(false)
  const firstOpen = lesson.goals.findIndex((g) => !done.has(g.id))
  const complete = firstOpen === -1
  return (
    <div className={`lesson-card ${collapsed ? 'collapsed' : ''}`}>
      <div className="lesson-top">
        <button className="lesson-step" onClick={onPick} title="All lessons">
          Lesson {index + 1}/{total}
        </button>
        <button className="icon-btn" onClick={() => setCollapsed(!collapsed)} title={collapsed ? 'Expand' : 'Collapse'}>
          {collapsed ? '▾' : '▴'}
        </button>
      </div>
      <h2>{lesson.title}</h2>
      <div className="lesson-tagline">{lesson.tagline}</div>
      {!collapsed && (
        <>
          {lesson.intro.map((p) => (
            <p key={p}>{p}</p>
          ))}
          <ol className="goals">
            {lesson.goals.map((g, i) => {
              const state = done.has(g.id) ? 'done' : i === firstOpen ? 'current' : 'todo'
              return (
                <li key={g.id} className={state}>
                  <span className="goal-mark">{state === 'done' ? '✓' : i + 1}</span>
                  <span>{g.text}</span>
                </li>
              )
            })}
          </ol>
          {complete && (
            <div className="takeaway">
              <div className="takeaway-title">Lesson complete!</div>
              {lesson.takeaway}
            </div>
          )}
          <div className="lesson-actions">
            <button className="btn" onClick={onRestart}>
              Restart lesson
            </button>
            {index < total - 1 && (
              <button className={`btn ${complete ? 'primary pulse' : ''}`} onClick={onNext}>
                Next lesson →
              </button>
            )}
          </div>
        </>
      )}
    </div>
  )
}
