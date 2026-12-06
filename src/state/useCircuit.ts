import { useCallback, useReducer } from 'react'
import type { Part } from '../sim/types'

interface CircuitState {
  parts: Part[]
  past: Part[][]
  future: Part[][]
}

type Action =
  | { type: 'set'; parts: Part[]; record: boolean }
  | { type: 'checkpoint' }
  | { type: 'undo' }
  | { type: 'redo' }
  | { type: 'load'; parts: Part[] }

const LIMIT = 100

function reducer(s: CircuitState, action: Action): CircuitState {
  switch (action.type) {
    case 'set':
      if (action.parts === s.parts) return s
      return action.record
        ? { parts: action.parts, past: [...s.past, s.parts].slice(-LIMIT), future: [] }
        : { ...s, parts: action.parts }
    case 'checkpoint':
      return { ...s, past: [...s.past, s.parts].slice(-LIMIT), future: [] }
    case 'undo': {
      if (s.past.length === 0) return s
      return { parts: s.past[s.past.length - 1], past: s.past.slice(0, -1), future: [s.parts, ...s.future] }
    }
    case 'redo': {
      if (s.future.length === 0) return s
      return { parts: s.future[0], past: [...s.past, s.parts], future: s.future.slice(1) }
    }
    case 'load':
      return { parts: action.parts, past: [], future: [] }
  }
}

export function useCircuit(initial: Part[]) {
  const [state, dispatch] = useReducer(reducer, { parts: initial, past: [], future: [] })
  /** Replace parts, recording an undo step. */
  const commit = useCallback((parts: Part[]) => dispatch({ type: 'set', parts, record: true }), [])
  /** Replace parts without recording (used during drags, after a checkpoint). */
  const live = useCallback((parts: Part[]) => dispatch({ type: 'set', parts, record: false }), [])
  const checkpoint = useCallback(() => dispatch({ type: 'checkpoint' }), [])
  const undo = useCallback(() => dispatch({ type: 'undo' }), [])
  const redo = useCallback(() => dispatch({ type: 'redo' }), [])
  const load = useCallback((parts: Part[]) => dispatch({ type: 'load', parts }), [])
  return {
    parts: state.parts,
    canUndo: state.past.length > 0,
    canRedo: state.future.length > 0,
    commit,
    live,
    checkpoint,
    undo,
    redo,
    load,
  }
}
