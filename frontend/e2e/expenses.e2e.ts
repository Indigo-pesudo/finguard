import { addBusiness, expect, figure, openLink, openTab, register, test } from './helpers'

test('record an expense, pay it, correct the payment, and import more from a file', async ({ page }) => {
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

  // Import a vendor and two expenses. One of them looks like the rent above.
  const csv = (text: string) => ({ name: 'my.csv', mimeType: 'text/csv', buffer: Buffer.from(text) })
  await openTab(page, 'Contacts')
  await openLink(page, 'Import contacts')
  const template = page.waitForEvent('download')
  await page.getByRole('link', { name: 'template' }).click()
  expect((await template).suggestedFilename()).toBe('contacts-template.csv')
  await page.getByLabel('CSV file').setInputFiles(csv('Name,Type,State\n"काग़ज़, Pune",Vendor,Atlantis\n'))
  await expect(page.getByText('State: Write the name of a state')).toBeVisible()
  const problems = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Download the problems' }).click()
  expect((await problems).suggestedFilename()).toBe('problems.csv')
  await page.getByLabel('CSV file').setInputFiles(csv('Name,Type,State\n"काग़ज़, Pune",Vendor,Maharashtra\n'))
  await page.getByRole('button', { name: 'Import 1 contact' }).click()
  await expect(page.getByText('Added 1 contact.')).toBeVisible()

  const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' })
  await openTab(page, 'Expenses')
  await openLink(page, 'Import expenses')
  await page
    .getByLabel('CSV file')
    .setInputFiles(
      csv(
        'Expense date,Category,Description,Amount,Vendor,Paid on,Paid by\n' +
          `${today},Rent,Shop rent,12000.75,,,\n${today},Office supplies,Paper,99.25,"काग़ज़, Pune",${today},UPI\n`,
      ),
    )
  await expect(page.getByText('1 ready · 1 possible duplicate · 0 wrong')).toBeVisible()
  await page.getByRole('button', { name: 'Import 1 expense' }).click()
  await expect(page.getByText('Added 1 expense, and left out 1 possible duplicate.')).toBeVisible()
  await openTab(page, 'Dashboard')
  await expect(spending.getByRole('row', { name: 'Office supplies' })).toContainText('₹99.25')
  await expect(spending.getByRole('row', { name: 'Rent' })).toContainText('₹12,000.75')
})
