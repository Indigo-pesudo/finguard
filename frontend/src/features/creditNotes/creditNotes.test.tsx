import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test, vi } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const SHOP = '/organizations/shop'
const ok = (body: unknown) => ({ status: 200, body })
const refused = (errors: Record<string, string>) => ({
  status: 400,
  body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors },
})
const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'REGULAR', version: 0, role: 'OWNER' }
const party = { name: 'Asha at the time', address: '1 Old Road', stateCode: '27', gstin: '27AAPFU0939F1ZV' }
const customer = { name: 'Ravi Stores', address: null, stateCode: '29', gstin: null }
const line = {
  lineNumber: 1,
  description: 'Chairs',
  hsnSac: '9401',
  taxRateName: 'GST 18%',
  taxTreatment: 'TAXABLE',
  amount: '100.00',
  taxes: [
    { taxType: 'CGST', percentage: '9', amount: '9.00' },
    { taxType: 'SGST', percentage: '9', amount: '9.00' },
  ],
  total: '118.00',
}
const rice = {
  lineNumber: 3,
  description: 'Rice',
  hsnSac: null,
  taxRateName: 'Exempt',
  taxTreatment: 'EXEMPT',
  amount: '40.25',
  taxes: [],
  total: '40.25',
}
const amounts = {
  lines: [line, rice],
  taxableTotal: '100.00',
  exemptTotal: '40.25',
  taxTotals: [
    { taxType: 'CGST', amount: '9.00' },
    { taxType: 'SGST', amount: '9.00' },
  ],
  roundOffAmount: '-0.25',
  total: '158.00',
}
const note = {
  id: 'cn',
  creditNoteNumber: 'CN/26-27/0001',
  creditDate: '2026-12-28',
  reason: '2 chairs returned',
  invoiceId: 'one',
  invoiceNumber: 'INV/26-27/0001',
  invoiceDate: '2026-12-01',
  sellerGstStatus: 'REGULAR',
  seller: party,
  customer,
  amounts,
  issuedAt: '2026-12-28T10:00:00Z',
  voided: null as { voidedAt: string; reason: string } | null,
}
const invoice = {
  id: 'one',
  status: 'ISSUED',
  customerId: 'ravi',
  customerName: 'Ravi Stores',
  invoiceDate: '2026-12-01',
  dueDate: '2027-01-26',
  placeOfSupply: '27',
  supplyType: 'INTRA_STATE',
  lines: [],
  grossTotal: '500.00',
  discountTotal: '0.00',
  taxableTotal: '500.00',
  exemptTotal: '0.00',
  taxTotals: [],
  roundOffAmount: '0.00',
  total: '500.00',
  voided: null,
  balance: { received: '100.00', credited: '158.00', outstanding: '242.00', status: 'PARTLY_PAID', overdue: false },
  version: 1,
  issued: {
    invoiceNumber: 'INV/26-27/0001',
    documentType: 'TAX_INVOICE',
    issuedAt: '2026-12-01T10:00:00Z',
    sellerGstStatus: 'REGULAR',
    seller: party,
    customer,
  },
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers['GET /states'] = ok([{ code: '27', name: 'Maharashtra' }])
  answers[`GET ${SHOP}/invoices/one`] = ok(invoice)
  answers[`GET ${SHOP}/payments?page=0&invoiceId=one`] = ok({ payments: [], hasMore: false })
  answers[`GET ${SHOP}/invoices/one/credit-notes`] = ok([note])
  answers[`GET ${SHOP}/invoices/one/creditable`] = ok({ outstanding: '242.00', everything: amounts })
  answers[`GET ${SHOP}/credit-notes/cn`] = ok(note)
  vi.spyOn(window, 'confirm').mockReturnValue(true)
})

test('checks the amounts, then issues exactly those, once', async () => {
  const { router } = renderAt('/businesses/shop/invoices/one')
  expect(await screen.findByText(/₹158.00 credited · ₹242.00 still owed/)).toBeInTheDocument()
  fireEvent.click(await screen.findByRole('link', { name: 'Issue a credit note' }))
  expect(await screen.findByText('₹100.00 left, GST 18% is added')).toBeInTheDocument()

  // The error belongs to the only line that was sent, which is the third one of the invoice.
  answers[`POST ${SHOP}/invoices/one/credit-notes/preview`] = refused({ 'lines[0].amount': 'Only ₹40.25 is left.' })
  type('₹ for line 3', '41')
  click('Check the amounts')
  await waitFor(() => expect(screen.getByLabelText('₹ for line 3')).toHaveAccessibleDescription('Only ₹40.25 is left.'))
  expect(screen.getByLabelText('₹ for line 1')).toBeValid()

  answers[`POST ${SHOP}/invoices/one/credit-notes/preview`] = ok({ amounts, outstandingAfter: '84.00' })
  click('Credit everything left')
  type('Date', '2026-12-28')
  type('Reason', '2 chairs returned')
  click('Check the amounts')
  expect(await screen.findByText(/₹84.00 is still owed/)).toBeInTheDocument()
  // Changing anything means checking again.
  type('Reason', '2 chairs returned.')
  expect(screen.queryByRole('button', { name: 'Issue credit note' })).not.toBeInTheDocument()
  click('Check the amounts')
  fireEvent.click(await screen.findByRole('button', { name: 'Issue credit note' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the server.')

  answers[`POST ${SHOP}/invoices/one/credit-notes`] = { status: 201, body: note }
  click('Issue credit note')
  await waitFor(() => expect(router.state.location.pathname).toBe('/businesses/shop/invoices/one'))
  const sent = changes().filter((request) => request.path.endsWith('/credit-notes'))
  expect(sent).toHaveLength(2)
  expect(sent[0]?.key).toMatch(/^[0-9a-f-]{36}$/)
  expect(sent[1]?.key).toBe(sent[0]?.key)
  expect(sent[1]?.body).toEqual({
    creditDate: '2026-12-28',
    reason: '2 chairs returned.',
    lines: [
      { lineNumber: 1, amount: '100.00' },
      { lineNumber: 3, amount: '40.25' },
    ],
    total: '158.00',
  })
})

test('shows the document, and an Owner voids it with a reason', async () => {
  renderAt('/businesses/shop/credit-notes/cn')
  await heading('Credit note')
  const page = within(screen.getByRole('article'))
  expect(page.getByText('INV/26-27/0001 of 1 Dec 2026')).toBeInTheDocument()
  expect(page.getByText('GSTIN 27AAPFU0939F1ZV')).toBeInTheDocument()
  expect(await page.findByText('Maharashtra (27)')).toBeInTheDocument()
  expect(page.getByText('Exempt')).toBeInTheDocument()
  expect(page.getByText('-₹0.25')).toBeInTheDocument()
  expect(page.getByText('Total credit').nextSibling).toHaveTextContent('₹158.00')

  answers[`POST ${SHOP}/credit-notes/cn/void`] = () => {
    const voided = { ...note, voided: { voidedAt: '2026-12-28T11:00:00Z', reason: 'Wrong line' } }
    answers[`GET ${SHOP}/credit-notes/cn`] = ok(voided)
    return ok(voided)
  }
  click('Void this credit note')
  type('Reason', 'Wrong line')
  click('Void CN/26-27/0001')
  expect(await screen.findByText(/Reason: Wrong line/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Void/ })).not.toBeInTheDocument()
  expect(changes()[0]?.body).toEqual({ reason: 'Wrong line' })
})

test('an Accountant cannot void, and a Viewer cannot issue', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'ACCOUNTANT' })
  const { router, queryClient } = renderAt('/businesses/shop/credit-notes/cn')
  await heading('Credit note')
  expect(screen.queryByRole('button', { name: /Void/ })).not.toBeInTheDocument()

  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  await queryClient.invalidateQueries()
  await router.navigate('/businesses/shop/invoices/one')
  expect(await screen.findByRole('link', { name: /CN\/26-27\/0001/ })).toBeInTheDocument()
  expect(screen.queryByRole('link', { name: 'Issue a credit note' })).not.toBeInTheDocument()
  await router.navigate('/businesses/shop/invoices/one/credit')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
})

test('says when nothing is owed any more', async () => {
  answers[`GET ${SHOP}/invoices/one/creditable`] = ok({ outstanding: '0.00', everything: amounts })
  renderAt('/businesses/shop/invoices/one/credit')
  expect(await screen.findByText(/Nothing is owed on this invoice any more/)).toBeInTheDocument()
})
