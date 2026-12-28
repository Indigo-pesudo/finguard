import { screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { todayInIndia } from '@/lib/dates'
import { periodOf } from '@/lib/periods'
import { answers, asha, heading, installFakeApi, renderAt, requests, type } from '@/test/fakeApi'

installFakeApi()

const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'VIEWER' }
const REPORTS = '/organizations/shop/reports'
const ok = (body: unknown) => ({ status: 200, body })
const query = (from: string, to: string) => `?from=${from}&to=${to}`
const thisMonth = periodOf('THIS_MONTH', todayInIndia())
const lastMonth = periodOf('LAST_MONTH', todayInIndia())

const summary = {
  moneyIn: '750.00',
  moneyOut: '12340.50',
  difference: '-11590.50',
  asOf: '2026-12-27',
  owedToYou: '2010.30',
  owedToYouOverdue: '1160.20',
  youOwe: '1100.00',
  youOweOverdue: '500.00',
}
const amounts = {
  notDue: '850.10',
  days1To30: '500.20',
  days31To60: '400.00',
  days61To90: '0.00',
  over90: '0.00',
  total: '1750.30',
}
const correction = {
  type: 'CUSTOMER_PAYMENT',
  recordId: 'bounced',
  name: 'Ravi Stores',
  amount: '400.00',
  paidOn: '2026-11-15',
  correctedAt: '2026-12-01T10:00:00Z',
  reason: 'Cheque bounced',
}

/** Everything that depends on the period. */
function answerPeriod(from: string, to: string, moneyIn = '750.00') {
  answers[`GET ${REPORTS}/summary${query(from, to)}`] = ok({ ...summary, moneyIn })
  answers[`GET ${REPORTS}/spending${query(from, to)}`] = ok({
    categories: [{ categoryId: 'rent', categoryName: 'Rent', amount: '1100.00' }],
    total: '1539.50',
  })
  answers[`GET ${REPORTS}/corrections${query(from, to)}&page=0`] = ok({
    corrections: [correction, { ...correction, type: 'EXPENSE_PAYMENT', recordId: 'tea', name: 'Tea' }],
    hasMore: false,
  })
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers['GET /organizations/shop'] = ok(shop)
  answers[`GET ${REPORTS}/receivables-aging`] = ok({
    asOf: '2026-12-27',
    customers: [{ customerId: 'ravi', customerName: 'Ravi Stores', amounts }],
    total: amounts,
  })
  answerPeriod(thisMonth.from, thisMonth.to)
})

const section = (name: string) => screen.findByRole('region', { name })

test('shows the figures as the backend calculated them', async () => {
  renderAt('/businesses/shop')
  await heading('Dashboard')
  const money = await section('Money in and out')
  expect(within(money).getByText('Received from customers').nextSibling).toHaveTextContent('₹750.00')
  expect(within(money).getByText('Paid for expenses').nextSibling).toHaveTextContent('₹12,340.50')
  expect(within(money).getByText('Difference').nextSibling).toHaveTextContent('-₹11,590.50')
  const open = await section('Still open')
  expect(open).toHaveTextContent('Today, 27 Dec 2026')
  expect(within(open).getByText('Customers owe you').parentElement).toHaveTextContent(
    '₹2,010.30₹1,160.20 of it is overdue',
  )
  expect(within(open).getByText('You still have to pay').parentElement).toHaveTextContent(
    '₹1,100.00₹500.00 of it is overdue',
  )

  const row = await within(await section('Who owes you')).findByRole('row', { name: /^Ravi Stores/ })
  expect(within(row).getAllByRole('cell').map((cell) => cell.textContent)).toEqual([
    '₹850.10',
    '₹500.20',
    '₹400.00',
    '–',
    '–',
    '₹1,750.30',
  ])
  expect(await within(await section('Spending by category')).findByRole('row', { name: /Total/ })).toHaveTextContent(
    '₹1,539.50',
  )
  const corrections = await section('Corrections')
  expect(await within(corrections).findByRole('link', { name: /Ravi Stores/ })).toHaveAttribute(
    'href',
    '/businesses/shop/payments/bounced',
  )
  expect(within(corrections).getByRole('link', { name: /Tea/ })).toHaveAttribute('href', '/businesses/shop/expenses/tea')
})

test('another period never shows the figures of the old one', async () => {
  renderAt('/businesses/shop')
  await screen.findByText('₹750.00')
  // The backend cannot be reached at first. The page tries again by itself.
  type('Period', 'LAST_MONTH')
  expect(screen.queryByText('₹750.00')).not.toBeInTheDocument()
  answerPeriod(lastMonth.from, lastMonth.to, '99.00')
  expect(await screen.findByText('₹99.00')).toBeInTheDocument()
})

test('any two dates can be chosen, and a wrong order is explained', async () => {
  answerPeriod('2026-11-05', thisMonth.to, '5.00')
  renderAt('/businesses/shop')
  await screen.findByText('₹750.00')
  type('Period', 'CUSTOM')
  type('First day', '2026-11-05')
  expect(await screen.findByText('₹5.00')).toBeInTheDocument()

  const wrong = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check the highlighted fields.', errors: { to: 'Wrong order.' } },
  }
  for (const report of ['summary', 'spending']) {
    answers[`GET ${REPORTS}/${report}${query('2026-11-05', '2026-11-01')}`] = wrong
  }
  answers[`GET ${REPORTS}/corrections${query('2026-11-05', '2026-11-01')}&page=0`] = wrong
  const before = requests.length
  // An unfinished date changes nothing.
  type('Last day', '')
  expect(requests).toHaveLength(before)
  type('Last day', '2026-11-01')
  await waitFor(() => expect(screen.getAllByText('Wrong order.')).toHaveLength(3))
})

test('an empty business says so', async () => {
  answers[`GET ${REPORTS}/receivables-aging`] = ok({ asOf: '2026-12-27', customers: [], total: amounts })
  const { from, to } = thisMonth
  answers[`GET ${REPORTS}/spending${query(from, to)}`] = ok({ categories: [], total: '0.00' })
  answers[`GET ${REPORTS}/corrections${query(from, to)}&page=0`] = ok({ corrections: [], hasMore: false })
  renderAt('/businesses/shop')
  expect(await screen.findByText('Nobody owes you anything.')).toBeInTheDocument()
  expect(await screen.findByText('No expenses in this period.')).toBeInTheDocument()
  expect(await screen.findByText('No corrections in this period.')).toBeInTheDocument()
})
