import { test as base, expect, type Locator, type Page } from '@playwright/test'

export { expect }

/** Also fails if the page has a script error or needs something that Nginx does not allow. */
export const test = base.extend<{ noBrokenPages: void }>({
  noBrokenPages: [
    async ({ context }, use) => {
      const problems: string[] = []
      context.on('weberror', (error) => problems.push(error.error().message))
      context.on('console', (message) => {
        if (message.text().includes('Content Security Policy')) problems.push(message.text())
      })
      await use()
      expect(problems).toEqual([])
    },
    { auto: true },
  ],
})

/** Each test makes its own accounts, so tests never depend on each other or on an empty database. */
export async function register(page: Page, name: string) {
  const email = `${crypto.randomUUID()}@example.com`
  await page.goto('/register')
  await page.getByLabel('Your name').fill(name)
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill('correct horse battery')
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: `Welcome, ${name}` })).toBeVisible()
  return email
}

/** Ends on the dashboard of the new business and returns its address. */
export async function addBusiness(page: Page, { gstin }: { gstin?: string } = {}) {
  await openLink(page, 'Add a business')
  await page.getByLabel('Legal name').fill('Asha Traders')
  await page.getByLabel('Address').fill('1 Test Road, Pune')
  await page.getByLabel('State').selectOption({ label: 'Maharashtra' })
  if (gstin) {
    await page.getByLabel('GST status').selectOption('REGULAR')
    await page.getByLabel('GSTIN').fill(gstin)
  }
  await page.getByRole('button', { name: 'Add business' }).click()
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
  return new URL(page.url()).pathname
}

/**
 * Follows a link whose text is also the heading of its page. Waiting for the heading matters: until it
 * appears, the old page is still there and could receive the next step.
 */
export async function openLink(from: Page | Locator, name: string) {
  await from.getByRole('link', { name, exact: true }).click()
  const page = 'page' in from ? from.page() : from
  await expect(page.getByRole('heading', { name, exact: true, level: 1 })).toBeVisible()
}

export const openTab = (page: Page, name: string) => openLink(page.getByRole('navigation'), name)

/** The box of one figure on the dashboard, including its note. */
export const figure = (page: Page, label: string) => page.getByText(label, { exact: true }).locator('..')
