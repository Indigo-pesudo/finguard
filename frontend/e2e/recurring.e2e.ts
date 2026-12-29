import { addBusiness, expect, openLink, openTab, register, test } from './helpers'

/** Monthly due dates after today within 91 days. The day of the month matters: 28 February is early for the 31st. */
function plannedBills(today: string) {
  const [year = 0, month = 0, day = 0] = today.split('-').map(Number)
  const last = Date.UTC(year, month - 1, day + 90)
  return [1, 2, 3].filter((ahead) => {
    const lastOfMonth = new Date(Date.UTC(year, month + ahead, 0)).getUTCDate()
    return Date.UTC(year, month - 1 + ahead, Math.min(day, lastOfMonth)) <= last
  }).length
}

test('plan a recurring expense, confirm its paid bill, and see the cash forecast', async ({ page }) => {
  await register(page, 'Asha Rao')
  await addBusiness(page)

  await openTab(page, 'Expenses')
  await openLink(page, 'Record an expense')
  await page.getByLabel('What was it for?').fill('Rent paid')
  await page.getByLabel('Category').selectOption({ label: 'Rent' })
  await page.getByLabel('Amount in ₹').fill('25000')
  const today = await page.getByLabel('Expense date').inputValue()
  await page.getByLabel('Already paid').check()
  await page.getByRole('button', { name: 'Record expense' }).click()
  await expect(page.getByRole('heading', { name: 'Rent paid' })).toBeVisible()

  await openTab(page, 'Expenses')
  await openLink(page, 'Recurring expenses')
  await openLink(page, 'Add a recurring expense')
  await page.getByLabel('What is it for?').fill('Shop rent')
  await page.getByLabel('Category').selectOption({ label: 'Rent' })
  await page.getByLabel('Expected amount in ₹').fill('25000')
  await page.getByLabel('Next due date').fill(today)
  await page.getByRole('button', { name: 'Add recurring expense' }).click()
  await expect(page.getByRole('heading', { name: 'Shop rent' })).toBeVisible()

  // Linking the paid expense moves the next due date to another month.
  const nextDue = page.getByText('Next due', { exact: true }).locator('..')
  const before = await nextDue.innerText()
  await page.getByRole('button', { name: /^Add: Rent paid/ }).click()
  await expect(page.getByRole('button', { name: /^Remove: Rent paid/ })).toBeVisible()
  await expect(nextDue).not.toHaveText(before.replace('\n', ''))
  await page.getByRole('link', { name: 'Rent paid' }).click()
  await expect(page.getByRole('link', { name: 'Shop rent' })).toBeVisible()

  await openTab(page, 'Forecast')
  await expect(page.getByText('No cash balance was entered')).toBeVisible()
  await openLink(page, 'Cash balance')
  await page.getByLabel('Balance in ₹').fill('150000.50')
  await page.getByRole('button', { name: 'Save balance' }).click()
  await expect(page.getByRole('listitem').filter({ hasText: 'counts now' })).toContainText('₹1,50,000.50')

  // The rent paid today is already in a balance at the end of today. Only the next ones are planned.
  await openTab(page, 'Forecast')
  await expect(page.getByText('Cash now').locator('..')).toContainText('₹1,50,000.50')
  await expect(page.getByRole('cell', { name: '₹25,000.00' })).toHaveCount(plannedBills(today))
  await expect(page.getByText('Other spending is not estimated yet')).toBeVisible()

  await openTab(page, 'Activity')
  await expect(page.getByText('Changed what an expense belongs to')).toBeVisible()
  await expect(page.getByText('Entered a cash balance')).toBeVisible()
})
