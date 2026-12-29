import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { formatMonth, todayInIndia } from '@/lib/dates'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const SHOP = '/organizations/shop'
const ok = (body: unknown) => ({ status: 200, body })
const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'OWNER' }
const month = `${todayInIndia().slice(0, 7)}-01`
const travel = {
  categoryId: 'travel',
  categoryName: 'Travel',
  archived: false,
  limit: '10000.00',
  spent: '12000.50',
  left: '-2000.50',
  percentage: '120',
  level: 'OVER',
}
const rent = { ...travel, categoryId: 'rent', categoryName: 'Rent', spent: '8000.00', left: '2000.00', percentage: '80', level: 'NEAR' }
const other = {
  ...travel,
  categoryId: 'other',
  categoryName: 'Other',
  limit: null,
  spent: '50.00',
  left: null,
  percentage: null,
  level: 'NO_LIMIT',
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
  answers[`GET ${SHOP}/budgets?month=${month}`] = ok({ month, over: false, categories: [travel, rent, other] })
})

test('compares spending with each limit, and an Owner sets one', async () => {
  renderAt('/businesses/shop/expenses/budgets')
  await heading('Budgets')
  expect(await screen.findByText('₹12,000.50 of ₹10,000.00 (120%) · ₹2,000.50 over')).toBeInTheDocument()
  expect(screen.getByText('₹8,000.00 of ₹10,000.00 (80%) · ₹2,000.00 left')).toBeInTheDocument()
  expect(screen.getByText('₹50.00 spent, no limit')).toBeInTheDocument()

  answers[`PUT ${SHOP}/budgets/other`] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check.', errors: { amount: 'The limit must be above 0.' } },
  }
  click('Set the limit of Other')
  type('Monthly limit for Other in ₹', '0')
  click('Save limit')
  const field = screen.getByLabelText('Monthly limit for Other in ₹')
  await waitFor(() => expect(field).toHaveAccessibleDescription('The limit must be above 0.'))

  answers[`PUT ${SHOP}/budgets/other`] = () => {
    const body = { month, over: false, categories: [{ ...other, limit: '200.00', left: '150.00', percentage: '25', level: 'WITHIN' }] }
    answers[`GET ${SHOP}/budgets?month=${month}`] = ok(body)
    return ok(body)
  }
  type('Monthly limit for Other in ₹', '200')
  click('Save limit')
  expect(await screen.findByText('₹50.00 of ₹200.00 (25%) · ₹150.00 left')).toBeInTheDocument()
  expect(screen.queryByLabelText('Monthly limit for Other in ₹')).not.toBeInTheDocument()
  expect(changes()[1]?.body).toEqual({ month, amount: '200' })

  // Empty means no limit.
  answers[`PUT ${SHOP}/budgets/other`] = ok({ month, over: false, categories: [other] })
  click('Change the limit of Other')
  type('Monthly limit for Other in ₹', '')
  click('Save limit')
  await waitFor(() => expect(changes()).toHaveLength(3))
  expect(changes()[2]?.body).toEqual({ month, amount: null })
})

test('a month that is over cannot change', async () => {
  renderAt('/businesses/shop/expenses/budgets')
  await screen.findByText('₹50.00 spent, no limit')
  const earlier = within(screen.getByLabelText('Month')).getAllByRole<HTMLOptionElement>('option')[0]?.value ?? ''
  answers[`GET ${SHOP}/budgets?month=${earlier}`] = ok({ month: earlier, over: true, categories: [rent] })
  type('Month', earlier)
  expect(await screen.findByText(/This month is over/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /the limit of/ })).not.toBeInTheDocument()
})

test('an Accountant sees the limits but cannot change them', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'ACCOUNTANT' })
  renderAt('/businesses/shop/expenses/budgets')
  expect(await screen.findByText('Only an Owner can change the limits.')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /the limit of/ })).not.toBeInTheDocument()
})

test('the dashboard shows only categories close to or over their limit', async () => {
  renderAt('/businesses/shop')
  const box = await screen.findByRole('region', { name: 'Budgets' })
  expect(box).toHaveTextContent(`Close to or over a limit in ${formatMonth(month)}`)
  expect(within(box).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
    'Travel: ₹12,000.50 of ₹10,000.00 · ₹2,000.50 over',
    'Rent: ₹8,000.00 of ₹10,000.00 · ₹2,000.00 left',
  ])
  fireEvent.click(within(box).getByRole('link', { name: 'Budgets' }))
  await heading('Budgets')
})
