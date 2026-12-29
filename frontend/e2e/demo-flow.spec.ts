import { test, expect } from '@playwright/test'

test('crop locally, keep metadata, enter outpainting without calling a model', async ({ page }) => {
  let uploads = 0
  let modelCalls = 0
  let payload = ''
  const pic = { id: '97', userId: '7', name: '冬日', tags: ['星云'], picWidth: 800, picHeight: 400,
    picSize: '30000', picColor: '#224466', picFormat: 'jpg', url: '/gallery-examples/original.png', reviewStatus: 1 }
  await page.route(url => url.pathname.startsWith('/api/'), async r => {
    const path = new URL(r.request().url()).pathname
    let data: unknown = {}
    if (path.endsWith('/user/get/login')) data = { id: '7', userRole: 'admin', userName: 'QA' }
    if (path.endsWith('/space/mine')) data = []
    if (path.endsWith('/picture/tag_category')) data = { categoryList: [], tagList: [] }
    if (path.endsWith('/picture/upload')) {
      uploads++
      payload = r.request().postDataBuffer()?.toString() || ''
      data = pic
    }
    if (path.endsWith('/picture/get/vo')) data = pic
    if (path.includes('/picture/ai/')) modelCalls++
    if (path.endsWith('/picture/list/page/vo')) data = { records: [], total: 0 }
    if (path.endsWith('/picture/search/color')) {
      expect(r.request().postDataJSON().picColor).toBe('#224466')
      data = [pic]
    }
    await r.fulfill({ json: { code: 0, data } })
  })
  await page.goto('/upload?batch=1')
  await expect(page.getByRole('tab', { name: '批量采集' })).toHaveAttribute('aria-selected', 'true')
  await page.getByRole('tab', { name: '本地上传' }).click()
  await page.locator('input[type=file]').setInputFiles('public/gallery-examples/original.png')
  await page.getByRole('button', { name: '裁剪图片' }).click()
  const area = page.locator('.crop-surface img')
  await expect(area).toBeVisible()
  await page.getByRole('button', { name: '重置选区' }).click()
  const bounds = (await area.boundingBox())!
  await page.mouse.move(bounds.x + bounds.width * .1, bounds.y + bounds.height * .1)
  await page.mouse.down()
  await page.mouse.move(bounds.x + bounds.width * .8, bounds.y + bounds.height * .8)
  await page.mouse.up()
  await page.getByRole('button', { name: '保存裁剪' }).click()
  await expect(page.getByRole('button', { name: '恢复原图' })).toBeVisible()
  expect(uploads).toBe(0)
  await page.locator('.ant-select-multiple').click()
  await page.locator('.ant-select-item-option-content').filter({ hasText: /^星云$/ }).first().click()
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: '上传后进入 AI 扩图' }).click()
  await expect(page.getByRole('dialog')).toContainText('开始扩图')
  expect(uploads).toBe(1)
  expect(payload).toContain('crop.jpg')
  expect(payload).toContain('星云')
  expect(modelCalls).toBe(0)
  await page.getByRole('dialog').getByRole('button', { name: /取\s*消/ }).click()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByText('2.00 : 1')).toBeVisible()
  await page.getByText('找同色图片').click()
  await expect(page.getByText(/按颜色接近程度排序/)).toContainText('#224466')
  await expect(page.getByAltText('冬日')).toBeVisible()
})

test('quick tags combine with categories and can be removed', async ({ page }) => {
  let last: {tags?: string[], category?: string} = {}
  await page.route(url => url.pathname.startsWith('/api/'), async r => {
    if (r.request().url().includes('/picture/list/')) last = r.request().postDataJSON()
    await r.fulfill({ json: { code: 0, data: { records: [], total: 0 } } })
  })
  await page.goto('/')
  await page.getByRole('button', { name: '星空', exact: true }).click()
  await page.getByRole('button', { name: '# 星云', exact: true }).click()
  await expect.poll(() => last.tags).toEqual(['星云'])
  expect(last.category).toBe('星空')
  await page.getByRole('button', { name: '清除标签' }).click()
  await expect.poll(() => last.tags).toEqual([])
})

test('team space shows quota and opens the correct member list', async ({ page }) => {
  const team = { id: '888', spaceName: '摄影小组', spaceType: 1, spaceLevel: 0, role: 'admin',
    totalCount: '25', maxCount: '100', totalSize: '524288', maxSize: '1048576' }
  await page.route(url => url.pathname.startsWith('/api/'), async r => {
    const url = new URL(r.request().url())
    let data: unknown = {}
    if (url.pathname.endsWith('/user/get/login')) data = { id: '7', userRole: 'user', userName: 'QA' }
    if (url.pathname.endsWith('/space/get/vo')) data = { space: team, role: 'admin' }
    if (url.pathname.endsWith('/space/mine')) data = [team]
    if (url.pathname.endsWith('/space/list/level')) data = []
    if (url.pathname.endsWith('/space/members')) {
      expect(url.searchParams.get('id')).toBe('888')
      data = [{ id: '1', userId: '7', userName: '小组创建者', spaceRole: 'admin' }]
    }
    if (url.pathname.endsWith('/list/page/vo')) data = { records: [], total: 0 }
    await r.fulfill({ json: { code: 0, data } })
  })
  await page.goto('/space/888')
  await expect(page.locator('.space-usage')).toContainText('25%')
  await expect(page.locator('.space-usage')).toContainText('50%')
  await page.getByRole('button', { name: '团队成员' }).click()
  await expect(page.getByRole('dialog')).toContainText('摄影小组')
  await expect(page.getByRole('dialog')).toContainText('小组创建者')
})
