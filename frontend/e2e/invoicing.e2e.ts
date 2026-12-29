import { addBusiness, expect, figure, openLink, openTab, register, test } from './helpers'

test('issue an invoice with GST, receive part of it, reverse the payment, and credit part of it', async ({ page }) => {
  await register(page, 'Asha Rao')
  await addBusiness(page, { gstin: '27AAPFU0939F1ZV' })

  await openTab(page, 'Tax rates')
  await page.getByLabel('Name', { exact: true }).fill('GST 18%')
  await page.getByLabel('GST percentage').fill('18')
  await page.getByLabel('First day').fill('2020-01-01')
  await page.getByRole('button', { name: 'Add tax rate' }).click()
  await expect(page.getByRole('button', { name: 'Retire GST 18%' })).toBeVisible()

  await openTab(page, 'Contacts')
  await openLink(page, 'Add a contact')
  await page.getByLabel('Name', { exact: true }).fill('Ravi Stores')
  await page.getByLabel('State').selectOption({ label: 'Maharashtra' })
  await page.getByRole('button', { name: 'Add contact' }).click()
  await expect(page.getByRole('heading', { name: 'Ravi Stores' })).toBeVisible()

  await openTab(page, 'Invoices')
  await openLink(page, 'Create an invoice')
  await page.getByLabel('Customer', { exact: true }).selectOption({ label: 'Ravi Stores' })
  await page.getByLabel('Due date').fill(await page.getByLabel('Invoice date').inputValue())
  await page.getByLabel('Description').fill('Paper')
  await page.getByLabel('HSN/SAC').fill('4802')
  await page.getByLabel('Quantity').fill('10')
  await page.getByLabel('Unit price').fill('1250.50')
  await page.getByLabel('Tax rate').selectOption({ label: 'GST 18%' })
  await page.getByRole('button', { name: 'Save draft' }).click()

  // By hand: 10 × 1,250.50 = 12,505.00, and 9% of that is 1,125.45, twice.
  await expect(page.getByRole('heading', { name: 'Draft invoice' })).toBeVisible()
  await expect(page.getByText('₹14,755.90').first()).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: 'Issue invoice' }).click()

  const document = page.getByRole('article')
  await expect(document.getByRole('heading', { name: 'Tax invoice' })).toBeVisible()
  // Once for the line and once in the totals, for both CGST and SGST.
  await expect(document.getByText('₹1,125.45')).toHaveCount(4)
  await expect(document.getByText('₹14,755.90').first()).toBeVisible()
  await expect(page.getByRole('button', { name: 'Save draft' })).toHaveCount(0)

  await openLink(page, 'Record a payment')
  await page.getByLabel('Amount received').fill('5000')
  await page.getByRole('button', { name: 'Record payment' }).click()
  await expect(page.getByText('₹5,000.00 received · ₹9,755.90 still owed')).toBeVisible()

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Received from customers')).toContainText('₹5,000.00')
  await expect(figure(page, 'Customers owe you')).toContainText('₹9,755.90')

  await openTab(page, 'Payments')
  await page.getByRole('link', { name: /Ravi Stores/ }).click()
  await page.getByRole('button', { name: 'Reverse this payment' }).click()
  await page.getByLabel('Reason').fill('Cheque bounced')
  await page.getByRole('button', { name: 'Reverse payment' }).click()
  await expect(page.getByText('Cheque bounced')).toBeVisible()

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Received from customers')).toContainText('₹0.00')
  await expect(figure(page, 'Customers owe you')).toContainText('₹14,755.90')
  await expect(page.getByRole('region', { name: 'Corrections' })).toContainText('Cheque bounced')

  await openTab(page, 'Invoices')
  await page.getByRole('link', { name: /Ravi Stores/ }).click()
  await openLink(page, 'Issue a credit note')
  await page.getByLabel('₹ for line 1').fill('2505')
  await page.getByLabel('Reason').fill('2 boxes returned')
  await page.getByRole('button', { name: 'Check the amounts' }).click()
  // By hand: 9% of 2,505.00 is 225.45, twice, so 2,955.90. 14,755.90 − 2,955.90 = 11,800.00.
  await expect(page.getByText('After this, ₹11,800.00 is still owed.')).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: 'Issue credit note' }).click()
  await expect(page.getByText('₹2,955.90 credited · ₹11,800.00 still owed')).toBeVisible()
  await page.getByRole('link', { name: /2 boxes returned/ }).click()
  const creditNote = page.getByRole('article')
  await expect(creditNote.getByRole('heading', { name: 'Credit note' })).toBeVisible()
  await expect(creditNote.getByText('₹225.45')).toHaveCount(4)

  await openTab(page, 'Dashboard')
  await expect(figure(page, 'Received from customers')).toContainText('₹0.00')
  await expect(figure(page, 'Customers owe you')).toContainText('₹11,800.00')
})
