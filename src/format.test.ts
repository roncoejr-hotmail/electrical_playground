import { describe, expect, it } from 'vitest'
import { parseSI, si } from './format'

describe('parseSI', () => {
  it.each([
    ['4.7k', 4700],
    ['100u', 1e-4],
    ['2.2 µF', 2.2e-6],
    ['1e3', 1000],
    ['1e+3', 1000],
    ['1E-3', 1e-3],
    ['10M', 1e7],
  ])('parses %s', (text, value) => {
    expect(parseSI(text)).toBeCloseTo(value, 12)
  })

  it('round-trips formatted values', () => {
    expect(parseSI(si(4700, ''))).toBe(4700)
  })
})
