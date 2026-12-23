// Match against the original RGB, never a previous preview. Preserve alpha.
export function recolor(
  pixels: Uint8ClampedArray, offset: number, color: string, tolerance: number, connected: boolean,
  width: number,
) {
  const output = pixels.slice()
  const target = [1, 3, 5].map(i => parseInt(color.slice(i, i + 2), 16))
  let count = 0
  const visit = (i: number) => {
    if (!pixels[i + 3]) return false
    for (let c = 0; c < 3; c++) {
      if (Math.abs(pixels[i + c]! - pixels[offset + c]!) > tolerance) return false
    }
    for (let c = 0; c < 3; c++) output[i + c] = target[c]!
    count++
    return true
  }
  if (connected) {
    const seen = new Uint8Array(pixels.length / 4)
    const queue = new Uint32Array(seen.length)
    let end = 0
    function add(n: number) {
      if (n < 0 || n >= seen.length || seen[n]) return
      seen[n] = 1
      if (visit(n * 4)) queue[end++] = n
    }
    add(offset / 4)
    for (let i = 0; i < end; i++) {
      const n = queue[i]!
      if (n % width) add(n - 1)
      if ((n + 1) % width) add(n + 1)
      add(n - width)
      add(n + width)
    }
  } else {
    for (let i = 0; i < pixels.length; i += 4) visit(i)
  }
  return { output, count }
}
