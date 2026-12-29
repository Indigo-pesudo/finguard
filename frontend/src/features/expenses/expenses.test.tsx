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
const unpaid = {
  id: 'rent-dec',
  categoryId: 'rent',
  categoryName: 'Rent',
  vendorId: 'landlord',
  vendorName: 'Old Landlord',
  description: 'December rent',
  amount: '12000.00',
  expenseDate: '2026-12-01',
  dueDate: '2026-12-15',
  status: 'UNPAID',
  overdue: true,
  payments: [] as unknown[],
  voided: null as unknown,
  recurring: null as unknown,
  version: 3,
}
const paidOn5th = { amount: '12000.00', paidOn: '2026-12-05', method: 'UPI', reference: 'R-1', reversal: null }
const paid = { ...unpaid, status: 'PAID', overdue: false, payments: [paidOn5th], version: 4 }
const ok = (body: unknown) => ({ status: 200, body })
const refused = (errors: Record<string, string>) => ({
  status: 400,
  body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors },
})
const SHOP = '/organizations/shop'
const EXPENSE = `${SHOP}/expenses/rent-dec`
const PAGE = '/businesses/shop/expenses/rent-dec'

/** Answers a change, and every later request, with the new state. */
const becomes = (state: unknown) => () => {
  answers[`GET ${EXPENSE}`] = ok(state)
  return ok(state)
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers[`GET ${SHOP}/contacts?search=&archived=false&page=0&type=VENDOR`] = ok({
    contacts: [{ id: 'power', name: 'Power Company' }],
    hasMore: false,
  })
  answers[`GET ${SHOP}/expense-categories`] = ok([
    { id: 'travel', name: 'Travel', archived: false },
    { id: 'rent', name: 'Rent', archived: true },
  ])
  answers[`GET ${SHOP}/recurring-expenses`] = ok([])
  answers[`GET ${SHOP}/expenses?page=0`] = ok({ expenses: [unpaid], hasMore: false })
  answers[`GET ${EXPENSE}`] = ok(unpaid)
})

test('lists expenses and filters them by status', async () => {
  answers[`GET ${SHOP}/expenses?page=0&status=PAID`] = ok({ expenses: [], hasMore: false })
  renderAt('/businesses/shop/expenses')
  expect(await screen.findByRole('link', { name: /December rent/ })).toHaveTextContent(
    'Unpaid, overdue · Rent · Old Landlord · 1 Dec 2026₹12,000.00',
  )
  type('Status', 'PAID')
  expect(await screen.findByText('No expenses with this status.')).toBeInTheDocument()
})

test('records a paid expense, and sends the same key again after a lost connection', async () => {
  const { router } = renderAt('/businesses/shop/expenses/new')
  await screen.findByLabelText('What was it for?')
  type('What was it for?', 'Bus ticket')
  type('Category', 'travel')
  // Archived categories cannot be chosen for a new expense.
  expect(screen.queryByRole('option', { name: 'Rent' })).not.toBeInTheDocument()
  type('Amount in ₹', '40')
  type('Expense date', '2026-12-02')
  type('Due date (optional)', '2026-12-20')
  fireEvent.click(screen.getByLabelText('Already paid'))
  expect(screen.queryByLabelText('Due date (optional)')).not.toBeInTheDocument()
  type('Payment date', '2026-12-03')
  type('Method', 'CASH')
  // No answer from the backend: it may or may not have recorded the expense.
  click('Record expense')
  expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the server.')

  answers[`POST ${SHOP}/expenses`] = refused({ 'payment.paidOn': 'Not in the future.' })
  click('Record expense')
  await waitFor(() => expect(screen.getByLabelText('Payment date')).toHaveAccessibleDescription('Not in the future.'))

  answers[`POST ${SHOP}/expenses`] = { status: 201, body: unpaid }
  click('Record expense')
  await waitFor(() => expect(router.state.location.pathname).toBe(PAGE))
  const sent = changes()
  expect(sent[0]?.key).toMatch(/^[0-9a-f-]{36}$/)
  expect(new Set(sent.map((request) => request.key)).size).toBe(1)
  expect(sent[2]?.body).toEqual({
    categoryId: 'travel',
    vendorId: null,
    description: 'Bus ticket',
    amount: '40',
    expenseDate: '2026-12-02',
    dueDate: null,
    payment: { paidOn: '2026-12-03', method: 'CASH', reference: null },
    recurring: null,
  })
})

test('edits an unpaid expense, keeping its archived category and vendor', async () => {
  answers[`PUT ${EXPENSE}?version=3`] = becomes({ ...unpaid, amount: '11500.00', version: 4 })
  renderAt(PAGE)
  fireEvent.click(await screen.findByRole('button', { name: 'Edit' }))
  expect(await screen.findByLabelText('Category')).toHaveDisplayValue('Rent')
  expect(screen.getByLabelText('Vendor (optional)')).toHaveDisplayValue('Old Landlord')
  type('Amount in ₹', '11500')
  click('Save changes')
  expect(await screen.findByText('₹11,500.00')).toBeInTheDocument()
  expect(changes()[0]?.body).toMatchObject({ categoryId: 'rent', vendorId: 'landlord', amount: '11500', payment: null })
  expect(screen.queryByLabelText('Amount in ₹')).not.toBeInTheDocument()
})

test('marks an expense as paid, and an Owner reopens it', async () => {
  answers[`POST ${EXPENSE}/mark-paid`] = becomes(paid)
  renderAt(PAGE)
  fireEvent.click(await screen.findByRole('button', { name: 'Mark as paid' }))
  type('Payment date', '2026-12-05')
  type('Reference (optional)', 'R-1')
  click('Record payment')
  expect(await screen.findByText('5 Dec 2026 · UPI · R-1')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()

  const reversal = { reversedAt: '2026-12-09T10:00:00Z', reason: 'Wrong date' }
  answers[`POST ${EXPENSE}/reopen`] = becomes({ ...unpaid, payments: [{ ...paidOn5th, reversal }], version: 5 })
  click('Reopen this expense')
  type('Reason', 'Wrong date')
  click('Reopen expense')
  expect(await screen.findByText(/Reversed on .* Reason: Wrong date/)).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Mark as paid' })).toBeInTheDocument()
  expect(changes().map((request) => request.body)).toEqual([
    { version: 3, payment: { paidOn: '2026-12-05', method: 'UPI', reference: 'R-1' } },
    { version: 4, reason: 'Wrong date' },
  ])
})

test('an Owner voids an unpaid expense', async () => {
  const voided = { voidedAt: '2026-12-09T10:00:00Z', reason: 'Entered twice' }
  answers[`POST ${EXPENSE}/void`] = becomes({ ...unpaid, status: 'VOID', overdue: false, voided, version: 4 })
  renderAt(PAGE)
  fireEvent.click(await screen.findByRole('button', { name: 'Void this expense' }))
  type('Reason', 'Entered twice')
  click('Void expense')
  expect(await screen.findByText(/Reason: Entered twice/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /paid|Edit|Void|Reopen/ })).not.toBeInTheDocument()
})

test('an Accountant cannot void or reopen, and a Viewer can only look', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'ACCOUNTANT' })
  const { router, queryClient } = renderAt(PAGE)
  expect(await screen.findByRole('button', { name: 'Mark as paid' })).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Void/ })).not.toBeInTheDocument()
  answers[`GET ${EXPENSE}`] = ok(paid)
  await queryClient.invalidateQueries()
  await waitFor(() => expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument())
  expect(screen.queryByRole('button', { name: /Reopen/ })).not.toBeInTheDocument()

  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  answers[`GET ${EXPENSE}`] = ok(unpaid)
  await queryClient.invalidateQueries()
  await screen.findByText('Unpaid, overdue')
  await waitFor(() => expect(screen.queryByRole('button', { name: /paid|Edit|Void/ })).not.toBeInTheDocument())
  await router.navigate('/businesses/shop/expenses/new')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
  await router.navigate('/businesses/shop/expenses/categories')
  await heading('Expense categories')
  expect(await screen.findByText('Travel')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Archive|Restore|Add/ })).not.toBeInTheDocument()
})

test('adds and archives categories', async () => {
  answers[`POST ${SHOP}/expense-categories`] = refused({ name: 'This category already exists.' })
  answers[`POST ${SHOP}/expense-categories/travel/archive`] = ok({ id: 'travel', name: 'Travel', archived: true })
  renderAt('/businesses/shop/expenses/categories')
  fireEvent.click(await screen.findByRole('button', { name: 'Archive Travel' }))
  type('Name', 'travel')
  click('Add category')
  expect(await screen.findByText('This category already exists.')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Restore Rent' })).toBeInTheDocument()
  expect(changes().map((request) => request.path)).toEqual([
    `${SHOP}/expense-categories/travel/archive`,
    `${SHOP}/expense-categories`,
  ])
})
