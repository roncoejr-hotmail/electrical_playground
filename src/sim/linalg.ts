/** Solve A x = b in place using Gaussian elimination with partial pivoting. A is row-major n×n. */
export function solveLinear(A: Float64Array, b: Float64Array, n: number): Float64Array {
  for (let col = 0; col < n; col++) {
    let pivot = col
    let best = Math.abs(A[col * n + col])
    for (let r = col + 1; r < n; r++) {
      const v = Math.abs(A[r * n + col])
      if (v > best) {
        best = v
        pivot = r
      }
    }
    if (best < 1e-300) continue
    if (pivot !== col) {
      for (let c = 0; c < n; c++) {
        const t = A[col * n + c]
        A[col * n + c] = A[pivot * n + c]
        A[pivot * n + c] = t
      }
      const t = b[col]
      b[col] = b[pivot]
      b[pivot] = t
    }
    const d = A[col * n + col]
    for (let r = col + 1; r < n; r++) {
      const f = A[r * n + col] / d
      if (f === 0) continue
      for (let c = col; c < n; c++) A[r * n + c] -= f * A[col * n + c]
      b[r] -= f * b[col]
    }
  }
  const x = new Float64Array(n)
  for (let r = n - 1; r >= 0; r--) {
    let s = b[r]
    for (let c = r + 1; c < n; c++) s -= A[r * n + c] * x[c]
    const d = A[r * n + r]
    x[r] = Math.abs(d) < 1e-300 ? 0 : s / d
  }
  return x
}
