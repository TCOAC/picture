import { describe, expect, it, vi } from 'vitest'
import { media, size, type Picture } from '../gallery'

vi.mock('@/request', () => ({ default: { defaults: { baseURL: 'http://127.0.0.1:5173' } } }))

describe('gallery media links', () => {
  const picture = { url: '/api/media/sample.png?v=2' } as Picture

  it('resolves local thumbnails through the frontend proxy without changing the original', () => {
    expect(media(picture, true)).toBe('http://127.0.0.1:5173/api/media/sample.png?v=2&thumbnail=true')
    expect(media(picture)).toBe('http://127.0.0.1:5173/api/media/sample.png?v=2')
  })

  it('encodes share codes and keeps the download flag separate', () => {
    const url = new URL(media(picture, false, 'a+b/c=', true))
    expect(url.searchParams.get('code')).toBe('a+b/c=')
    expect(url.searchParams.get('download')).toBe('true')
    expect(url.searchParams.has('thumbnail')).toBe(false)
  })

  it('leaves external image addresses unchanged when a local thumbnail is requested', () => {
    const url = 'https://images.example.com/photo.png?v=2'
    expect(media({ ...picture, url }, true)).toBe(url)
  })
})

it('formats storage totals provided as numbers or decimal strings', () => {
  expect(size(1024)).toBe('1.0 KB')
  expect(size('1048576')).toBe('1.0 MB')
})
