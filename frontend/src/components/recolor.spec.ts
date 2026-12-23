import { expect, it } from 'vitest'
import { recolor } from './recolor'

const input = new Uint8ClampedArray([
  255,0,0,255, 254,0,0,100, 255,0,0,255,
  255,0,0,0,   0,0,0,255,   255,0,0,255,
])

it('only changes the selected component and preserves the original', () => {
  const {output, count} = recolor(input, 0, '#0055ff', 0, true, 3)
  expect(count).toBe(1)
  expect(output.slice(0,4)).toEqual(new Uint8ClampedArray([0,85,255,255]))
  expect(output.slice(4)).toEqual(input.slice(4))
  expect(input[0]).toBe(255)
})

it('supports tolerance, alpha and disconnected matches', () => {
  const {output, count} = recolor(input, 0, '#0022ff', 1, true, 3)
  expect(count).toBe(4)
  expect(output[7]).toBe(100)
  expect(output.slice(12,16)).toEqual(input.slice(12,16))
  expect(recolor(input, 0, '#0000ff', 0, false, 3).count).toBe(3)
})
