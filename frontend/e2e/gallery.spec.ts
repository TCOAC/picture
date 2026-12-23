import { test, expect } from '@playwright/test'

test('public gallery opens and exposes its search and upload entry points', async ({ page }) => {
  await page.route((url) => url.pathname.startsWith('/api/'), async (route) => {
    if (route.request().url().includes('/user/get/login')) {
      await route.fulfill({ json: { code: 40100, message: '未登录' } })
    } else if (route.request().url().includes('/picture/tag_category')) {
      await route.fulfill({ json: { code: 0, data: { categoryList: [], tagList: [] } } })
    } else {
      await route.fulfill({ json: { code: 0, data: { records: [], total: '0', current: '1' } } })
    }
  })
  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('让好图片，找到它的位置。')
  await expect(page.getByRole('heading', { name: '精选图库' })).toBeVisible()
  await expect(page.getByRole('textbox', { name: '搜索名称或简介，发现更多灵感' })).toBeVisible()
  await expect(page.getByText('请先登录')).toHaveCount(0)
})

test('login and registration routes remain available', async ({ page }) => {
  await page.goto('/user/login')
  await expect(page.getByRole('heading', { name: '云图库 - 用户登录' })).toBeVisible()
  await page.getByRole('link', { name: '去注册' }).click()
  await expect(page.getByRole('heading', { name: /注册/ })).toBeVisible()
})

test('a late search response cannot replace newer results', async ({ page }) => {
  let release!: () => void
  const delayed = new Promise<void>((resolve) => { release = resolve })
  await page.route((url) => url.pathname.startsWith('/api/'), async (route) => {
    if (!route.request().url().includes('/picture/list/')) {
      await route.fulfill({ json: { code: 0, data: {} } })
      return
    }
    const name = route.request().postDataJSON().searchText || 'initial'
    if (name === 'older') await delayed
    const records = [{ id: '42', name, url: '/demo.png', tags: [] }]
    await route.fulfill({ json: { code: 0, data: { records, total: 1 } } })
  })
  await page.goto('/')
  const image = page.locator('.picture-card img').first()
  await expect(image).toHaveAttribute('alt', 'initial')
  const input = page.getByPlaceholder('搜索名称或简介，发现更多灵感')
  const first = page.waitForRequest((r) => r.postData()?.includes('older') === true)
  await input.fill('older')
  await input.press('Enter')
  await first
  await input.fill('newer')
  await input.press('Enter')
  await expect(image).toHaveAttribute('alt', 'newer')
  const late = page.waitForResponse((r) => r.request().postData()?.includes('older') === true)
  release()
  await (await late).finished()
  await page.waitForLoadState('networkidle')
  await expect(image).toHaveAttribute('alt', 'newer')
})
