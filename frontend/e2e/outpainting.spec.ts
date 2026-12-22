import { test, expect } from '@playwright/test'

test('owner previews AI outpainting before replacing the original', async ({ page }) => {
  let uploads = 0
  const png = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII='
  let outpaintRequest: { id?: string; scale?: number; prompt?: string } | undefined
  const picture = {
    id: '1', userId: '7', name: '风景', url: '/api/media/test.png',
    tags: [], picWidth: 4, picHeight: 3, picSize: '100', picFormat: 'png', reviewStatus: 1,
  }
  await page.route((url) => url.pathname.startsWith('/api/'), async (route) => {
    const url = route.request().url()
    if (url.includes('/user/get/login')) {
      await route.fulfill({ json: { code: 0, data: { id: '7', userRole: 'user', userName: '作者' } } })
    } else if (url.includes('/picture/ai/outpaint/task')) {
      outpaintRequest = route.request().postDataJSON()
      await route.fulfill({ json: { code: 0, data: {
        taskId: 'task-1', status: 'SUCCEEDED', preview: png,
      } } })
    } else if (url.includes('/picture/upload')) {
      uploads++
      expect(route.request().postData()).toContain('filename="expanded.png"')
      await route.fulfill({ json: { code: 0, data: picture } })
    } else if (url.includes('/media/')) {
      await route.fulfill({ contentType: 'image/png', body: Buffer.from(png, 'base64') })
    } else if (url.includes('/picture/get/vo')) {
      await route.fulfill({ json: { code: 0, data: picture } })
    } else {
      await route.fulfill({ json: { code: 0, data: null } })
    }
  })

  await page.goto('/picture/1')
  await page.getByRole('button', { name: 'AI 扩图' }).click()
  await page.getByPlaceholder('例如：向画面四周延伸同样的风景').fill('延伸山脉')
  await page.getByRole('dialog').getByRole('button', { name: '开始扩图' }).click()
  await expect(page.getByAltText('生成结果')).toBeVisible()
  expect(outpaintRequest).toEqual({ id: '1', scale: 1.5, prompt: '延伸山脉', preview: true })
  expect(uploads).toBe(0)
  await page.getByRole('dialog').getByRole('button', { name: '应用结果' }).click()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(uploads).toBe(1)
})
