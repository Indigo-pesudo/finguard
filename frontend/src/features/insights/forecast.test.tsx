import { screen, within } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { answers, asha, heading, installFakeApi, renderAt } from '@/test/fakeApi'

installFakeApi()

const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'VIEWER' }
const ok = (body: unknown) => ({ status: 200, body })
const week = {
  from: '2026-12-28',
  to: '2027-01-03',
  incoming: '10000.00',
  incomingIfLater: '0.00',
  knownBills: '30000.00',
  recurring: '0.00',
  estimated: '3967.74',
  net: '-23967.74',
  netIfLater: '-33967.74',
  position: '26032.26' as string | null,
  positionIfLater: '-1000.00' as string | null,
}
const invoice = {
  invoiceId: 'i1',
  invoiceNumber: 'INV/1',
  customerName: 'Ravi',
  amount: '500.00',
  dueDate: '2027-01-05',
  expectedOn: '2027-01-15',
  delayDays: 10,
  basis: 'CUSTOMER',
}
const forecast = {
  asOf: '2026-12-28',
  cash: { balanceOn: '2026-12-20', balance: '49000.00', received: '2000.00', paid: '1000.00', now: '50000.00' },
  weeks: [week],
  lowest: { weekTo: '2027-01-03', amount: '26032.26', belowZero: false },
  lowestIfLater: { weekTo: '2027-01-03', amount: '-1000.00', belowZero: true },
  laterDays: 14,
  expectedInvoices: [
    invoice,
    { ...invoice, invoiceId: 'i2', customerName: 'Meera', basis: 'ALL_CUSTOMERS', delayDays: -1 },
    { ...invoice, invoiceId: 'i3', customerName: 'New', basis: 'DUE_DATE', delayDays: 0 },
  ],
  overdueInvoices: [{ ...invoice, invoiceId: 'late', invoiceNumber: 'INV/0', dueDate: '2026-12-01', amount: '7000.00' }],
  overdueTotal: '7000.00',
  missedExpenses: [{ recurringExpenseId: 'rent', description: 'Shop rent', amount: '600.00', dueOn: '2026-12-20' }],
  usualMonths: 6,
  usualSpending: [{ categoryName: 'Utilities', perMonth: '10000.00' }],
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers['GET /organizations/shop'] = ok(shop)
  answers['GET /organizations/shop/forecast'] = ok(forecast)
})

test('shows the figures, and why each invoice is expected when it is', async () => {
  renderAt('/businesses/shop/forecast')
  expect((await screen.findByText('Cash now')).parentElement).toHaveTextContent(
    '₹50,000.00₹49,000.00 at the end of 20 Dec 2026, plus ₹2,000.00 received and minus ₹1,000.00 paid since',
  )
  expect(screen.getByText('Lowest point').parentElement).not.toHaveTextContent('Below zero')
  expect(screen.getByText('Lowest point if customers pay 14 days later').parentElement).toHaveTextContent('Below zero')
  const row = screen.getByRole('row', { name: /28 Dec 2026/ })
  expect(within(row).getAllByRole('cell').map((cell) => cell.textContent)).toEqual([
    '₹10,000.00',
    '₹30,000.00',
    '–',
    '₹3,967.74',
    '₹26,032.26',
    '-₹1,000.00',
  ])
  expect(screen.getByRole('link', { name: /Shop rent/ })).toHaveAttribute(
    'href',
    '/businesses/shop/expenses/recurring/rent',
  )
  expect(screen.getByRole('region', { name: 'Overdue invoices, not counted' })).toHaveTextContent('INV/0')
  const expected = screen.getByRole('region', { name: 'When invoices are expected' })
  expect(expected).toHaveTextContent('Expected 15 Jan 2027: due 5 Jan 2027, Ravi usually pays 10 days late')
  expect(expected).toHaveTextContent('customers usually pay 1 day early')
  expect(expected).toHaveTextContent('too few paid invoices to know better')
  expect(screen.getByText(/from the last 6 complete months/)).toBeInTheDocument()
})

test('says what is missing without a balance and with too little history', async () => {
  answers['GET /organizations/shop/forecast'] = ok({
    ...forecast,
    cash: null,
    lowest: null,
    lowestIfLater: null,
    weeks: [{ ...week, position: null, positionIfLater: null }],
    expectedInvoices: [],
    overdueInvoices: [],
    missedExpenses: [],
    usualMonths: 0,
    usualSpending: [],
  })
  renderAt('/businesses/shop/forecast')
  expect(await screen.findByText(/No cash balance was entered/)).toBeInTheDocument()
  // A Viewer cannot enter one.
  expect(screen.queryByRole('link', { name: 'Enter a balance' })).not.toBeInTheDocument()
  expect(screen.getByRole('columnheader', { name: 'Difference' })).toBeInTheDocument()
  expect(screen.getByRole('row', { name: /28 Dec 2026/ })).toHaveTextContent('-₹23,967.74-₹33,967.74')
  expect(screen.getByText(/needs 3 complete months/)).toBeInTheDocument()
  expect(screen.queryByText('Overdue invoices, not counted')).not.toBeInTheDocument()
  await heading('What this assumes')
})
