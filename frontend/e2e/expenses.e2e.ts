import { addBusiness, expect, figure, openLink, openTab, register, test } from './helpers'

test('record an expense, pay it, and correct the payment', async ({ page }) => {
  await register(page, 'Asha Rao')
  await addBusiness(page)

  await openTab(page, 'Expenses')
  await openLink(page, 'Record an expense')
  await page.getByLabel('What was it for?').fill('Shop rent')
  await page.getByLabel('Category').selectOption({ label: 'Rent' })
  await page.getByLabel('Amount in ₹').fill('12000.75')
  await page.getByRole('button', { name: 'Record expense' }).click()
  await expect(page.getByRole('heading', { name: 'Shop rent' })).toBeVisible()

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Paid for expenses')).toContainText('₹0.00')
  await expect(figure(page, 'You still have to pay')).toContainText('₹12,000.75')
  const spending = page.getByRole('region', { name: 'Spending by category' })
  await expect(spending.getByRole('row', { name: 'Rent' })).toContainText('₹12,000.75')

  await openTab(page, 'Expenses')
  await page.getByRole('link', { name: /Shop rent/ }).click()
  await page.getByRole('button', { name: 'Mark as paid' }).click()
  await page.getByRole('button', { name: 'Record payment' }).click()
  await expect(page.getByRole('button', { name: 'Reopen this expense' })).toBeVisible()

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Paid for expenses')).toContainText('₹12,000.75')
  await expect(figure(page, 'Difference')).toContainText('-₹12,000.75')
  await expect(figure(page, 'You still have to pay')).toContainText('₹0.00')

  await openTab(page, 'Expenses')
  await page.getByRole('link', { name: /Shop rent/ }).click()
  await page.getByRole('button', { name: 'Reopen this expense' }).click()
  await page.getByLabel('Reason').fill('Transfer failed')
  await page.getByRole('button', { name: 'Reopen expense' }).click()
  await expect(page.getByRole('button', { name: 'Mark as paid' })).toBeVisible()

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Paid for expenses')).toContainText('₹0.00')
  await expect(figure(page, 'You still have to pay')).toContainText('₹12,000.75')
  await expect(page.getByRole('region', { name: 'Corrections' })).toContainText('Transfer failed')
})
