import { type Page } from '@playwright/test'
import { addBusiness, expect, openTab, register, test } from './helpers'

/** Sends a change past the screens, as someone with developer tools could. */
const tryToAddContact = (page: Page, business: string) =>
  page.evaluate(async (path) => {
    const token = document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? ''
    const response = await fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
      body: JSON.stringify({ name: 'Test Contact', customer: true, vendor: false, stateCode: '27', gstin: null, address: null }),
    })
    // The code matters: a missing CSRF token would also give 403.
    return `${response.status} ${(await response.json()).code ?? ''}`.trim()
  }, `/api/v1/organizations/${business.split('/')[2]}/contacts`)

test('a Viewer can only look, and an outsider sees nothing', async ({ page, browser }) => {
  const viewer = await (await browser.newContext()).newPage()
  const outsider = await (await browser.newContext()).newPage()
  const viewerEmail = await register(viewer, 'Ravi Kumar')
  await register(outsider, 'Meera Shah')

  await register(page, 'Asha Rao')
  const business = await addBusiness(page)
  expect(await tryToAddContact(page, business)).toBe('201')
  await openTab(page, 'Members')
  await page.getByLabel('Email').fill(viewerEmail)
  await page.getByRole('button', { name: 'Add member' }).click()
  await expect(page.getByText(viewerEmail)).toBeVisible()

  await viewer.goto('/')
  await viewer.getByRole('link', { name: /Asha Traders/ }).click()
  await expect(viewer.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
  await openTab(viewer, 'Contacts')
  await expect(viewer.getByText('Test Contact')).toBeVisible()
  await expect(viewer.getByRole('link', { name: 'Add a contact' })).toHaveCount(0)
  await openTab(viewer, 'Invoices')
  await expect(viewer.getByRole('link', { name: 'Create an invoice' })).toHaveCount(0)
  expect(await tryToAddContact(viewer, business)).toBe('403 FORBIDDEN')

  await outsider.goto(`${business}/contacts`)
  await expect(outsider.getByRole('alert')).toBeVisible()
  await expect(outsider.getByText('Asha Traders')).toHaveCount(0)
  await expect(outsider.getByText('Test Contact')).toHaveCount(0)
  expect(await tryToAddContact(outsider, business)).toBe('404 NOT_FOUND')
})

test('an invented network address does not avoid the login limit', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByRole('button', { name: 'Log in' })).toBeVisible()
  const email = `${crypto.randomUUID()}@example.com`
  const statuses = await page.evaluate(async (email) => {
    const token = document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? ''
    const results: number[] = []
    for (let attempt = 1; attempt <= 6; attempt++) {
      const response = await fetch('/api/v1/auth/login', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-XSRF-TOKEN': token,
          'X-Forwarded-For': `203.0.113.${attempt}`,
        },
        body: JSON.stringify({ email, password: 'wrong' }),
      })
      results.push(response.status)
    }
    return results
  }, email)
  expect(statuses).toEqual([401, 401, 401, 401, 401, 429])
})
