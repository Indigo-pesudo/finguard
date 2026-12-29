import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { todayInIndia } from '@/lib/dates'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'ACCOUNTANT' }
const rent = {
  id: 'rent',
  categoryId: 'cat',
  categoryName: 'Rent',
  vendorId: null,
  vendorName: null,
  description: 'Shop rent',
  amount: '25000.00',
  frequency: 'MONTHLY',
  firstDueOn: '2026-12-05',
  endsOn: null as string | null,
  nextDueOn: '2027-01-05' as string | null,
  version: 2,
}
const paid = {
  id: 'nov',
  categoryId: 'cat',
  categoryName: 'Rent',
  vendorId: null,
  vendorName: null,
  description: 'November rent',
  amount: '24000.00',
  expenseDate: '2026-11-05',
  dueDate: '2026-11-05',
  status: 'PAID',
  overdue: false,
  payments: [{ amount: '24000.00', paidOn: '2026-11-05', method: 'UPI', reference: null, reversal: null }],
  voided: null,
  recurring: null as unknown,
  version: 4,
}
const link = { recurringExpenseId: 'rent', description: 'Shop rent', period: '2026-11-01' }
const ok = (body: unknown) => ({ status: 200, body })
const refused = (errors: Record<string, string>) => ({
  status: 400,
  body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors },
})
const SHOP = '/organizations/shop'
const RENT = `${SHOP}/recurring-expenses/rent`
const LIST = '/businesses/shop/expenses/recurring'

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers[`GET ${SHOP}/contacts?search=&archived=false&page=0&type=VENDOR`] = ok({ contacts: [], hasMore: false })
  answers[`GET ${SHOP}/expense-categories`] = ok([{ id: 'cat', name: 'Rent', archived: false }])
  answers[`GET ${SHOP}/recurring-expenses`] = ok([rent, { ...rent, id: 'old', description: 'Old', nextDueOn: null }])
  answers[`GET ${RENT}`] = ok(rent)
  answers[`GET ${RENT}/expenses`] = ok({ linked: [], suggested: [paid] })
  answers[`GET ${SHOP}/expenses/nov`] = ok(paid)
})

test('lists recurring expenses with their next due date', async () => {
  renderAt(LIST)
  expect(await screen.findByRole('link', { name: /Shop rent/ })).toHaveTextContent(
    'Every month · Next due 5 Jan 2027 · Rent₹25,000.00',
  )
  expect(screen.getByRole('link', { name: /Old/ })).toHaveTextContent('Nothing more due')
})

test('adds a recurring expense and shows errors beside their fields', async () => {
  answers[`POST ${SHOP}/recurring-expenses`] = refused({ firstDueOn: 'Enter the next due date.' })
  const { router } = renderAt(`${LIST}/new`)
  await screen.findByLabelText('What is it for?')
  type('What is it for?', 'Shop rent')
  type('Category', 'cat')
  type('Expected amount in ₹', '25000')
  type('How often?', 'QUARTERLY')
  click('Add recurring expense')
  await waitFor(() =>
    expect(screen.getByLabelText('Next due date')).toHaveAccessibleDescription('Enter the next due date.'),
  )
  type('Next due date', '2026-12-05')
  answers[`POST ${SHOP}/recurring-expenses`] = { status: 201, body: rent }
  click('Add recurring expense')
  await waitFor(() => expect(router.state.location.pathname).toBe(`${LIST}/rent`))
  expect(changes()[1]?.body).toEqual({
    categoryId: 'cat',
    vendorId: null,
    description: 'Shop rent',
    amount: '25000',
    frequency: 'QUARTERLY',
    firstDueOn: '2026-12-05',
    endsOn: null,
  })
})

test('ends a recurring expense with a last day', async () => {
  const ended = { ...rent, endsOn: '2026-12-31', nextDueOn: null, version: 3 }
  answers[`PUT ${RENT}?version=2`] = () => {
    answers[`GET ${RENT}`] = ok(ended)
    return ok(ended)
  }
  renderAt(`${LIST}/rent`)
  fireEvent.click(await screen.findByRole('button', { name: 'Edit' }))
  await screen.findByLabelText('Last day (optional)')
  type('Last day (optional)', '2026-12-31')
  click('Save changes')
  expect(await screen.findByText('Nothing more due')).toBeInTheDocument()
  expect(changes()[0]?.body).toMatchObject({ endsOn: '2026-12-31', firstDueOn: '2026-12-05' })
})

test('the user confirms which past expenses belong to it', async () => {
  answers[`PUT ${SHOP}/expenses/nov/recurring?version=4`] = refused({ 'recurring.period': 'Already has a bill.' })
  renderAt(`${LIST}/rent`)
  const add = await screen.findByRole('button', { name: 'Add: November rent, 5 Nov 2026' })
  expect(screen.getByText('No bills yet.')).toBeInTheDocument()
  // Nothing is linked by itself.
  expect(changes()).toHaveLength(0)
  fireEvent.click(add)
  expect(await screen.findByRole('alert')).toHaveTextContent('Already has a bill.')

  answers[`PUT ${SHOP}/expenses/nov/recurring?version=4`] = () => {
    answers[`GET ${RENT}/expenses`] = ok({ linked: [{ ...paid, recurring: link, version: 5 }], suggested: [] })
    return ok({ ...paid, recurring: link, version: 5 })
  }
  click('Add: November rent, 5 Nov 2026')
  const remove = await screen.findByRole('button', { name: 'Remove: November rent, 5 Nov 2026' })
  expect(within(remove.closest('li')!).getByText('Nov 2026 · Paid')).toBeInTheDocument()
  expect(changes()[1]?.body).toEqual({ recurring: { recurringExpenseId: 'rent', period: null } })
})

test('a new expense can be a bill for a chosen month', async () => {
  answers[`POST ${SHOP}/expenses`] = { status: 201, body: paid }
  renderAt('/businesses/shop/expenses/new')
  await screen.findByRole('option', { name: 'Shop rent' })
  expect(screen.queryByLabelText('For which month?')).not.toBeInTheDocument()
  type('Recurring expense (optional)', 'rent')
  expect(screen.getByLabelText('For which month?')).toHaveDisplayValue('The month it is due')
  const thisMonth = `${todayInIndia().slice(0, 7)}-01`
  type('For which month?', thisMonth)
  click('Record expense')
  await waitFor(() => expect(changes()).toHaveLength(1))
  expect(changes()[0]?.body).toMatchObject({ recurring: { recurringExpenseId: 'rent', period: thisMonth } })
})

test('a paid expense can be linked, although it cannot be edited', async () => {
  answers[`PUT ${SHOP}/expenses/nov/recurring?version=4`] = () => {
    answers[`GET ${SHOP}/expenses/nov`] = ok({ ...paid, recurring: link, version: 5 })
    return ok({ ...paid, recurring: link, version: 5 })
  }
  renderAt('/businesses/shop/expenses/nov')
  fireEvent.click(await screen.findByRole('button', { name: 'Recurring expense' }))
  expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
  await screen.findByRole('option', { name: 'Shop rent' })
  type('Recurring expense (optional)', 'rent')
  click('Save')
  const shown = await screen.findByRole('link', { name: 'Shop rent' })
  expect(shown.parentElement).toHaveTextContent('Shop rent, Nov 2026')
})

test('a Viewer can only look', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  const { router } = renderAt(`${LIST}/rent`)
  await heading('Its bills')
  expect(screen.queryByRole('button')).toHaveTextContent('Log out')
  expect(screen.queryByText('Do these belong to it?')).not.toBeInTheDocument()
  await router.navigate(`${LIST}/new`)
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
})
