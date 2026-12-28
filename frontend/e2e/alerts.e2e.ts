import { addBusiness, expect, openLink, openTab, register, test } from './helpers'

test('find a duplicate expense, change the limits, and dismiss the alert', async ({ page }) => {
  await register(page, 'Asha Rao')
  await addBusiness(page)

  await openTab(page, 'Contacts')
  await openLink(page, 'Add a contact')
  await page.getByLabel('Name').fill('Paper Mart')
  await page.getByLabel('Vendor').check()
  await page.getByLabel('State').selectOption({ label: 'Maharashtra' })
  await page.getByRole('button', { name: 'Add contact' }).click()
  await expect(page.getByRole('heading', { name: 'Paper Mart' })).toBeVisible()

  for (const description of ['Paper', 'Paper again']) {
    await openTab(page, 'Expenses')
    await openLink(page, 'Record an expense')
    await page.getByLabel('What was it for?').fill(description)
    await page.getByLabel('Category').selectOption({ label: 'Office supplies' })
    await page.getByLabel('Vendor (optional)').selectOption({ label: 'Paper Mart' })
    await page.getByLabel('Amount in ₹').fill('700')
    await page.getByRole('button', { name: 'Record expense' }).click()
    await expect(page.getByRole('heading', { name: description, exact: true })).toBeVisible()
  }

  await openTab(page, 'Alerts')
  await page.getByRole('button', { name: 'Check now' }).click()
  const alert = page.getByRole('listitem').filter({ hasText: 'Possible duplicate' })
  await expect(alert).toContainText('both ₹700 to Paper Mart')

  await openTab(page, 'Dashboard')
  await page.getByRole('link', { name: '1 open alert' }).click()
  await alert.getByRole('link', { name: 'Open the second expense' }).click()
  await expect(page.getByRole('heading', { name: 'Paper again' })).toBeVisible()

  await openTab(page, 'Alerts')
  await openLink(page, 'Alert limits')
  await page.getByLabel('Most days between them').fill('32')
  await page.getByRole('button', { name: 'Save limits' }).click()
  await expect(page.getByText('Enter a whole number from 0 to 31.')).toBeVisible()
  await page.getByLabel('Most days between them').fill('0')
  await page.getByRole('button', { name: 'Save limits' }).click()
  await expect(page.getByText('Saved.')).toBeVisible()

  // Both expenses are from today, so the alert is still there.
  await openTab(page, 'Alerts')
  page.once('dialog', (dialog) => dialog.accept())
  await alert.getByRole('button', { name: 'Dismiss' }).click()
  await expect(page.getByText('No open alerts.')).toBeVisible()
  await openTab(page, 'Activity')
  await expect(page.getByText('Dismissed an alert')).toBeVisible()
  await expect(page.getByText('Changed the alert limits')).toBeVisible()
})
