import { fireEvent, screen, waitFor } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const shop = {
  id: 'shop',
  legalName: 'Asha Traders',
  address: '1 Test Road',
  stateCode: '27',
  gstStatus: 'UNREGISTERED',
  gstin: null,
  invoicePrefix: 'INV',
  roundOffEnabled: false,
  version: 0,
  role: 'OWNER',
}
const owed = (id: string, number: string, outstanding: string) => ({
  id,
  status: 'ISSUED',
  invoiceNumber: number,
  customerName: 'Ravi Stores',
  invoiceDate: '2026-12-01',
  dueDate: '2026-12-20',
  total: '1000.00',
  balance: { received: '400.00', outstanding, status: 'PARTLY_PAID', overdue: true },
})
const party = { name: 'Asha Traders', address: '1 Test Road', stateCode: '27', gstin: null }
const invoice = {
  ...owed('one', 'INV/26-27/0001', '600.00'),
  customerId: 'ravi',
  placeOfSupply: '27',
  supplyType: null,
  lines: [],
  grossTotal: '1000.00',
  discountTotal: '0.00',
  taxableTotal: '0.00',
  exemptTotal: '0.00',
  taxTotals: [],
  roundOffAmount: '0.00',
  issued: {
    invoiceNumber: 'INV/26-27/0001',
    documentType: 'INVOICE',
    issuedAt: '2026-12-01T10:00:00Z',
    sellerGstStatus: 'UNREGISTERED',
    seller: party,
    customer: { ...party, name: 'Ravi Stores' },
  },
  voided: null,
  version: 1,
}
const payment = {
  id: 'paid',
  customerId: 'ravi',
  customerName: 'Ravi Stores',
  paidOn: '2026-12-10',
  amount: '450.00',
  method: 'UPI',
  reference: 'R-1',
  invoices: [
    { invoiceId: 'one', invoiceNumber: 'INV/26-27/0001', amount: '400.00', tds: null },
    { invoiceId: 'two', invoiceNumber: 'INV/26-27/0002', amount: '50.00', tds: '5.00' },
  ],
  reversal: null,
}
const ok = (body: unknown) => ({ status: 200, body })
const refused = (errors: Record<string, string>) => ({
  status: 400,
  body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors },
})
const SHOP = '/organizations/shop'

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers['GET /states'] = ok([{ code: '27', name: 'Maharashtra' }])
  answers[`GET ${SHOP}/contacts?search=&archived=false&page=0&type=CUSTOMER`] = ok({
    contacts: [{ id: 'ravi', name: 'Ravi Stores', stateCode: '27' }],
    hasMore: false,
  })
  answers[`GET ${SHOP}/invoices?page=0&status=OUTSTANDING&customerId=ravi`] = ok({
    invoices: [owed('two', 'INV/26-27/0002', '50.00'), owed('one', 'INV/26-27/0001', '600.00')],
    hasMore: false,
  })
  answers[`GET ${SHOP}/invoices/one`] = ok(invoice)
  answers[`GET ${SHOP}/payments?page=0`] = ok({ payments: [payment], hasMore: false })
  answers[`GET ${SHOP}/payments?page=0&invoiceId=one`] = ok({ payments: [payment], hasMore: false })
  answers[`GET ${SHOP}/payments/paid`] = ok(payment)
})

test('an invoice shows its balance and only its own part of a payment', async () => {
  renderAt('/businesses/shop/invoices/one')
  expect(await screen.findByText('Partly paid, overdue')).toBeInTheDocument()
  expect(screen.getByText(/₹400.00 received/)).toHaveTextContent('₹600.00 still owed')
  expect(screen.getByText(/If the customer deducted tax \(TDS\), record it below/)).toBeInTheDocument()
  expect(await screen.findByRole('link', { name: /10 Dec 2026/ })).toHaveTextContent('₹400.00')
})

test('pays one invoice, and sends the same key again after a lost connection', async () => {
  const { router } = renderAt('/businesses/shop/invoices/one')
  fireEvent.click(await screen.findByRole('link', { name: 'Record a payment' }))
  expect(await screen.findByLabelText('Amount received in ₹')).toHaveValue('600.00')
  type('Amount received in ₹', '100')
  type('Payment date', '2026-12-27')
  type('Method', 'CASH')
  // No answer from the backend: it may or may not have recorded the payment.
  click('Record payment')
  expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the server.')

  answers[`POST ${SHOP}/payments`] = refused({ 'allocations[0].amount': 'Only ₹50.00 is still owed.' })
  click('Record payment')
  expect(await screen.findByText('Only ₹50.00 is still owed.')).toBeInTheDocument()

  answers[`POST ${SHOP}/payments`] = { status: 201, body: payment }
  click('Record payment')
  await waitFor(() => expect(router.state.location.pathname).toBe('/businesses/shop/invoices/one'))
  const sent = changes()
  expect(sent).toHaveLength(3)
  expect(sent[0]?.key).toMatch(/^[0-9a-f-]{36}$/)
  expect(new Set(sent.map((request) => request.key)).size).toBe(1)
  expect(sent[2]?.body).toEqual({
    customerId: 'ravi',
    paidOn: '2026-12-27',
    amount: '100',
    method: 'CASH',
    reference: null,
    allocations: [{ invoiceId: 'one', amount: '100', tds: null }],
  })
})

test('splits a payment, and shows an error beside the right invoice', async () => {
  answers[`POST ${SHOP}/payments`] = refused({ 'allocations[0].amount': 'Too much.' })
  renderAt('/businesses/shop/payments/new')
  await screen.findByRole('option', { name: 'Ravi Stores' })
  type('Customer', 'ravi')
  await screen.findByText('INV/26-27/0002')
  type('₹ for INV/26-27/0001', '700')
  type('Amount received in ₹', '700')
  click('Record payment')
  await waitFor(() => expect(screen.getByLabelText('₹ for INV/26-27/0001')).toHaveAccessibleDescription('Too much.'))
  expect(screen.getByLabelText('₹ for INV/26-27/0002')).toBeValid()

  answers[`POST ${SHOP}/payments`] = { status: 201, body: payment }
  click('Pay all of INV/26-27/0002')
  type('₹ for INV/26-27/0001', '400')
  type('Amount received in ₹', '450')
  click('Record payment')
  await heading('Payment of ₹450.00')
  expect(changes()[1]?.body).toMatchObject({
    amount: '450',
    allocations: [
      { invoiceId: 'two', amount: '50.00' },
      { invoiceId: 'one', amount: '400' },
    ],
  })
})

test('an Owner reverses a payment with a reason', async () => {
  answers[`POST ${SHOP}/payments/paid/reverse`] = () => {
    const reversed = { ...payment, reversal: { reversedAt: '2026-12-27T10:00:00Z', reason: 'Cheque bounced' } }
    answers[`GET ${SHOP}/payments/paid`] = ok(reversed)
    return ok(reversed)
  }
  renderAt('/businesses/shop/payments')
  fireEvent.click(await screen.findByRole('link', { name: /Ravi Stores/ }))
  fireEvent.click(await screen.findByRole('button', { name: 'Reverse this payment' }))
  type('Reason', 'Cheque bounced')
  click('Reverse payment')
  expect(await screen.findByText(/Reason: Cheque bounced/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Reverse/ })).not.toBeInTheDocument()
  expect(changes()[0]?.body).toEqual({ reason: 'Cheque bounced' })
})

test('an Accountant cannot reverse, and a Viewer cannot record', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'ACCOUNTANT' })
  const { router, queryClient } = renderAt('/businesses/shop/payments/paid')
  await heading('Payment of ₹450.00')
  expect(screen.queryByRole('button', { name: /Reverse/ })).not.toBeInTheDocument()

  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  await queryClient.invalidateQueries()
  await router.navigate('/businesses/shop/invoices/one')
  await screen.findByText('Partly paid, overdue')
  expect(screen.queryByRole('link', { name: 'Record a payment' })).not.toBeInTheDocument()
  await router.navigate('/businesses/shop/payments/new')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
})
