import { screen, waitFor } from '@testing-library/react'
import { beforeEach, expect, test } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'ACCOUNTANT' }
const BALANCES = '/organizations/shop/cash-balances'
const older = { id: 'a', balanceOn: '2026-12-28', amount: '150000.50', enteredAt: '2026-12-28T10:00:00Z' }
const overdraft = { id: 'b', balanceOn: '2026-12-20', amount: '-2500.00', enteredAt: '2026-12-28T11:00:00Z' }
const ok = (body: unknown) => ({ status: 200, body })

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers['GET /organizations/shop'] = ok(shop)
  answers[`GET ${BALANCES}?page=0`] = ok({ balances: [older], hasMore: false })
})

test('enters a balance, and says which one counts', async () => {
  answers[`POST ${BALANCES}`] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check.', errors: { amount: 'Enter the balance.' } },
  }
  renderAt('/businesses/shop/forecast/balance')
  expect((await screen.findByText('28 Dec 2026')).closest('li')).toHaveTextContent('(counts now)')
  click('Save balance')
  await waitFor(() => expect(screen.getByLabelText('Balance in ₹')).toHaveAccessibleDescription('Enter the balance.'))

  answers[`POST ${BALANCES}`] = () => {
    answers[`GET ${BALANCES}?page=0`] = ok({ balances: [overdraft, older], hasMore: false })
    return { status: 201, body: overdraft }
  }
  type('At the end of', '2026-12-20')
  type('Balance in ₹', '-2500')
  click('Save balance')
  expect((await screen.findByText('20 Dec 2026')).closest('li')).toHaveTextContent('(counts now)')
  expect(screen.getByText('-₹2,500.00')).toBeInTheDocument()
  expect(screen.getByText('28 Dec 2026').closest('li')).not.toHaveTextContent('(counts now)')
  expect(changes()[1]?.body).toEqual({ balanceOn: '2026-12-20', amount: '-2500' })
  expect(screen.getByLabelText('Balance in ₹')).toHaveValue('')
})

test('a Viewer sees balances but cannot enter one', async () => {
  answers['GET /organizations/shop'] = ok({ ...shop, role: 'VIEWER' })
  renderAt('/businesses/shop/forecast/balance')
  await heading('Cash balance')
  expect(await screen.findByText('₹1,50,000.50')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Save balance' })).not.toBeInTheDocument()
})
