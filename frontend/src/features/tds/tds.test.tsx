import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const SHOP = '/organizations/shop'
const ok = (body: unknown) => ({ status: 200, body })
const refused = (errors: Record<string, string>) => ({
  status: 400,
  body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors },
})
const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'REGULAR', version: 0, role: 'OWNER' }
const party = { name: 'Asha Traders', address: '1 Test Road', stateCode: '27', gstin: null }
const summary = {
  id: 'one',
  status: 'ISSUED',
  invoiceNumber: 'INV/26-27/0001',
  customerName: 'Ravi Stores',
  invoiceDate: '2026-12-01',
  dueDate: '2026-12-20',
  totalBeforeTax: '100000.00',
  total: '118000.00',
  balance: {
    received: '100000.00',
    deducted: '500.00',
    credited: '0.00',
    outstanding: '17500.00',
    status: 'PARTLY_PAID',
    overdue: false,
  },
}
const invoice = {
  ...summary,
  customerId: 'ravi',
  placeOfSupply: '27',
  supplyType: 'INTRA_STATE',
  lines: [],
  grossTotal: '100000.00',
  discountTotal: '0.00',
  taxableTotal: '100000.00',
  exemptTotal: '0.00',
  taxTotals: [],
  roundOffAmount: '0.00',
  issued: {
    invoiceNumber: 'INV/26-27/0001',
    documentType: 'TAX_INVOICE',
    issuedAt: '2026-12-01T10:00:00Z',
    sellerGstStatus: 'REGULAR',
    seller: party,
    customer: party,
  },
  voided: null,
  version: 1,
}
const alone = {
  id: 'alone',
  deductedOn: '2026-12-10',
  amount: '300.00',
  invoiceId: 'one',
  invoiceNumber: 'INV/26-27/0001',
  customerId: 'ravi',
  customerName: 'Ravi Stores',
  paymentId: null,
  reversal: null,
}
const withPayment = { ...alone, id: 'with', amount: '200.00', paymentId: 'paid' }
const payment = { id: 'paid', customerId: 'ravi', customerName: 'Ravi Stores', invoices: [], reversal: null }

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers['GET /states'] = ok([{ code: '27', name: 'Maharashtra' }])
  answers[`GET ${SHOP}/invoices/one`] = ok(invoice)
  answers[`GET ${SHOP}/payments?page=0&invoiceId=one`] = ok({ payments: [], hasMore: false })
  answers[`GET ${SHOP}/invoices/one/credit-notes`] = ok([])
  answers[`GET ${SHOP}/invoices/one/tds-deductions`] = ok([alone, withPayment])
})

test('records TDS alone, and sends the same key again after a lost connection', async () => {
  const { router } = renderAt('/businesses/shop/invoices/one')
  expect(await screen.findByText(/₹1,00,000.00 received · ₹500.00 TDS · ₹17,500.00 still owed/)).toBeInTheDocument()
  fireEvent.click(await screen.findByRole('link', { name: 'record TDS alone' }))
  const amount = await screen.findByLabelText('TDS deducted in ₹')
  type('TDS deducted in ₹', '1500')
  expect(amount).toHaveAccessibleDescription('1.5% of ₹1,00,000.00, the amount before GST.')
  type('TDS deducted in ₹', 'abc')
  expect(amount).toHaveAccessibleDescription('Tax that the customer kept back.')
  type('Date', '2026-12-11')
  answers[`POST ${SHOP}/invoices/one/tds-deductions`] = refused({ amount: 'Enter an amount with up to 2 decimals.' })
  click('Record TDS')
  await waitFor(() => expect(amount).toHaveAccessibleDescription('Enter an amount with up to 2 decimals.'))

  delete answers[`POST ${SHOP}/invoices/one/tds-deductions`]
  type('TDS deducted in ₹', '2000')
  click('Record TDS')
  expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the server.')
  answers[`POST ${SHOP}/invoices/one/tds-deductions`] = { status: 201, body: alone }
  click('Record TDS')
  await waitFor(() => expect(router.state.location.pathname).toBe('/businesses/shop/invoices/one'))
  const sent = changes()
  expect(sent).toHaveLength(3)
  expect(sent[0]?.key).toMatch(/^[0-9a-f-]{36}$/)
  expect(new Set(sent.map((request) => request.key)).size).toBe(1)
  expect(sent[2]?.body).toEqual({ amount: '2000', deductedOn: '2026-12-11' })
})

test('sends TDS with a payment of one invoice', async () => {
  answers[`POST ${SHOP}/payments`] = refused({ 'allocations[0].tds': 'Only ₹1,500.00 is still owed.' })
  renderAt('/businesses/shop/payments/new?invoice=one')
  await screen.findByLabelText('Amount received in ₹')
  type('Amount received in ₹', '16000')
  type('TDS deducted in ₹ (optional)', '2000')
  click('Record payment')
  await waitFor(() =>
    expect(screen.getByLabelText('TDS deducted in ₹ (optional)')).toHaveAccessibleDescription(
      'Only ₹1,500.00 is still owed.',
    ),
  )
  expect(screen.getByLabelText('Amount received in ₹')).toBeValid()
  expect(changes()[0]?.body).toMatchObject({
    amount: '16000',
    allocations: [{ invoiceId: 'one', amount: '16000', tds: '2000' }],
  })
})

test('sends TDS for the right invoice of a split payment', async () => {
  answers[`GET ${SHOP}/contacts?search=&archived=false&page=0&type=CUSTOMER`] = ok({
    contacts: [{ id: 'ravi', name: 'Ravi Stores', stateCode: '27' }],
    hasMore: false,
  })
  answers[`GET ${SHOP}/invoices?page=0&status=OUTSTANDING&customerId=ravi`] = ok({
    invoices: [{ ...summary, id: 'two', invoiceNumber: 'INV/26-27/0002' }, summary],
    hasMore: false,
  })
  answers[`POST ${SHOP}/payments`] = refused({ 'allocations[0].tds': 'Too much.' })
  renderAt('/businesses/shop/payments/new')
  await screen.findByRole('option', { name: 'Ravi Stores' })
  type('Customer', 'ravi')
  await screen.findByText('INV/26-27/0001')
  type('₹ for INV/26-27/0001', '100')
  type('TDS on INV/26-27/0001 (optional)', '2')
  type('Amount received in ₹', '100')
  click('Record payment')
  await waitFor(() =>
    expect(screen.getByLabelText('TDS on INV/26-27/0001 (optional)')).toHaveAccessibleDescription('Too much.'),
  )
  expect(screen.getByLabelText('TDS on INV/26-27/0002 (optional)')).toBeValid()

  // TDS without an amount is sent too, so the backend can say what is missing.
  type('TDS on INV/26-27/0002 (optional)', '5')
  click('Record payment')
  await waitFor(() => expect(changes()).toHaveLength(2))
  expect(changes()[1]?.body).toMatchObject({
    allocations: [
      { invoiceId: 'two', amount: '', tds: '5' },
      { invoiceId: 'one', amount: '100', tds: '2' },
    ],
  })
})

test('an Owner reverses only TDS that was recorded alone', async () => {
  answers[`POST ${SHOP}/tds-deductions/alone/reverse`] = () => {
    const reversed = { ...alone, reversal: { reversedAt: '2026-12-28T10:00:00Z', reason: 'Typo' } }
    answers[`GET ${SHOP}/invoices/one/tds-deductions`] = ok([reversed, withPayment])
    return ok(reversed)
  }
  renderAt('/businesses/shop/invoices/one')
  expect(await screen.findByRole('link', { name: 'With a payment' })).toHaveAttribute(
    'href',
    '/businesses/shop/payments/paid',
  )
  const buttons = screen.getAllByRole('button', { name: /Reverse TDS/ })
  expect(buttons).toHaveLength(1)
  click('Reverse TDS of ₹300.00')
  type('Reason', 'Typo')
  click('Reverse TDS')
  expect(await screen.findByText(/Reversed · 10 Dec 2026 · Typo/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Reverse TDS/ })).not.toBeInTheDocument()
  expect(changes()[0]?.body).toEqual({ reason: 'Typo' })
})

test('an Accountant cannot reverse, and a Viewer cannot record', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'ACCOUNTANT' })
  const { router, queryClient } = renderAt('/businesses/shop/invoices/one')
  expect(await screen.findByRole('link', { name: 'record TDS alone' })).toBeInTheDocument()
  await screen.findByText('₹300.00')
  expect(screen.queryByRole('button', { name: /Reverse/ })).not.toBeInTheDocument()

  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  await queryClient.invalidateQueries()
  await waitFor(() => expect(screen.queryByRole('link', { name: 'record TDS alone' })).not.toBeInTheDocument())
  expect(screen.getByText('₹300.00')).toBeInTheDocument()
  await router.navigate('/businesses/shop/invoices/one/tds')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
})

test('a payment shows its TDS', async () => {
  answers[`GET ${SHOP}/payments/paid`] = ok({
    ...payment,
    amount: '16000.00',
    paidOn: '2026-12-10',
    method: 'UPI',
    reference: null,
    invoices: [{ invoiceId: 'one', invoiceNumber: 'INV/26-27/0001', amount: '16000.00', tds: '2000.00' }],
  })
  renderAt('/businesses/shop/payments/paid')
  await heading('Payment of ₹16,000.00')
  expect(screen.getByRole('link', { name: /INV/ })).toHaveTextContent('₹16,000.00 and ₹2,000.00 TDS')
})

test('shows a financial year with totals per customer', async () => {
  const reversed = { ...alone, amount: '99.00', reversal: { reversedAt: '2026-12-28T10:00:00Z', reason: 'Typo' } }
  // Whatever year it is when the test runs.
  for (let year = 2020; year < 2099; year++) {
    answers[`GET ${SHOP}/tds-deductions?financialYear=${year}&page=0`] = ok({
      from: `${year}-04-01`,
      to: `${year + 1}-03-31`,
      total: '500.00',
      customers: [{ customerId: 'ravi', customerName: 'Ravi Stores', total: '500.00' }],
      deductions: [reversed, withPayment],
      hasMore: false,
    })
  }
  renderAt('/businesses/shop/payments/tds')
  await heading('Tax deducted by customers (TDS)')
  const table = within(await screen.findByRole('table'))
  expect(table.getByRole('row', { name: 'Ravi Stores ₹500.00' })).toBeInTheDocument()
  expect(table.getByRole('row', { name: 'Total ₹500.00' })).toBeInTheDocument()
  expect(screen.getByText('₹99.00')).toHaveClass('line-through')

  const lastYear = within(screen.getByLabelText('Financial year')).getAllByRole<HTMLOptionElement>('option')[1]
  expect(lastYear?.textContent).toMatch(/^\d{4}-\d{2}$/)
  answers[`GET ${SHOP}/tds-deductions?financialYear=${lastYear?.value}&page=0`] = ok({
    from: '',
    to: '',
    total: '0.00',
    customers: [],
    deductions: [],
    hasMore: false,
  })
  type('Financial year', lastYear?.value ?? '')
  expect(await screen.findByText('No TDS recorded for this year.')).toBeInTheDocument()
})
