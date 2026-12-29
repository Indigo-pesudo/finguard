import { screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test, vi } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const ALERTS = '/organizations/shop/alerts'
const ok = (body: unknown) => ({ status: 200, body })
const alert = {
  id: 'late',
  rule: 'OVERDUE_INVOICE',
  status: 'OPEN',
  message: 'Invoice INV/26-27/0004 to Ravi was due on 27 Dec 2026, and ₹300 is still owed.',
  happenedOn: '2026-12-27',
  recordType: 'INVOICE',
  recordId: 'invoice-4',
  otherRecordId: null,
  raisedAt: '2026-12-28T06:30:00Z',
}
const duplicate = {
  ...alert,
  id: 'twice',
  rule: 'POSSIBLE_DUPLICATE',
  message: 'Two are the same.',
  recordType: 'EXPENSE',
  recordId: 'second',
  otherRecordId: 'first',
}
const limits = {
  largeMultiple: '2',
  largeMinHistory: '8',
  increasePercentage: '50',
  increaseMinAmount: '5000.00',
  delayMinLate: '3',
  delayInvoices: '5',
  delayDays: '7',
  duplicateDays: '3',
}

function page(alerts: unknown[], lastCheckedAt: string | null = '2026-12-28T06:30:00Z') {
  return ok({ alerts, hasMore: false, openCount: alerts.length, lastCheckedAt })
}

function signIn(role: string) {
  const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role }
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers['GET /organizations/shop'] = ok(shop)
}

beforeEach(() => {
  signIn('OWNER')
  answers[`GET ${ALERTS}?status=OPEN&page=0`] = page([alert, duplicate])
  answers[`GET ${ALERTS}/limits`] = ok({ limits, version: 4 })
})

test('explains each alert and links to its records', async () => {
  renderAt('/businesses/shop/alerts')
  const late = (await screen.findByText(alert.message)).closest('li')!
  expect(late).toHaveTextContent('Overdue invoice')
  expect(late).toHaveTextContent('If the customer deducted tax (TDS), record it on the invoice.')
  expect(within(late).getByRole('link', { name: 'Open the invoice' })).toHaveAttribute(
    'href',
    '/businesses/shop/invoices/invoice-4',
  )
  expect(screen.getByRole('link', { name: 'Open the first expense' })).toHaveAttribute(
    'href',
    '/businesses/shop/expenses/first',
  )
  expect(screen.getByRole('link', { name: 'Open the second expense' })).toHaveAttribute(
    'href',
    '/businesses/shop/expenses/second',
  )
  // 06:30 UTC is noon in India.
  expect(screen.getByText(/^Last checked 28 Dec 2026/)).toHaveTextContent('12:00')
})

test('checks now and shows what is new', async () => {
  answers[`GET ${ALERTS}?status=OPEN&page=0`] = page([], null)
  answers[`POST ${ALERTS}/check`] = () => {
    answers[`GET ${ALERTS}?status=OPEN&page=0`] = page([alert])
    return ok({ checkedAt: '2026-12-28T06:30:00Z', raised: 1, resolved: 0 })
  }
  renderAt('/businesses/shop/alerts')
  expect(await screen.findByText('Not checked yet.')).toBeInTheDocument()
  expect(screen.getByText('No open alerts.')).toBeInTheDocument()
  click('Check now')
  expect(await screen.findByText(alert.message)).toBeInTheDocument()
  expect(screen.getByRole('status')).toHaveTextContent('New alerts: 1. Resolved: 0.')
})

test('dismisses an alert only after a confirmation', async () => {
  answers[`POST ${ALERTS}/late/dismiss`] = () => {
    answers[`GET ${ALERTS}?status=OPEN&page=0`] = page([duplicate])
    return ok({ ...alert, status: 'DISMISSED' })
  }
  const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
  renderAt('/businesses/shop/alerts')
  await screen.findByText(alert.message)
  click(`Dismiss: ${alert.message}`)
  expect(changes()).toHaveLength(0)
  click(`Dismiss: ${alert.message}`)
  await waitFor(() => expect(screen.queryByText(alert.message)).not.toBeInTheDocument())
  expect(changes()).toHaveLength(1)
  confirm.mockRestore()
})

test('another status never shows the open alerts', async () => {
  renderAt('/businesses/shop/alerts')
  await screen.findByText(alert.message)
  answers[`GET ${ALERTS}?status=DISMISSED&page=0`] = page([{ ...alert, status: 'DISMISSED', message: 'Old one.' }])
  type('Status', 'DISMISSED')
  expect(screen.queryByText(alert.message)).not.toBeInTheDocument()
  expect(await screen.findByText('Old one.')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /^Dismiss/ })).not.toBeInTheDocument()
})

test('a Viewer can only read', async () => {
  signIn('VIEWER')
  renderAt('/businesses/shop/alerts')
  await screen.findByText(alert.message)
  expect(screen.queryByRole('button', { name: 'Check now' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /^Dismiss/ })).not.toBeInTheDocument()
})

test('an Owner changes the limits, and a wrong one is explained', async () => {
  answers[`PUT ${ALERTS}/limits?version=4`] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check.', errors: { largeMultiple: 'Enter a number from 1.01 to 100.' } },
  }
  renderAt('/businesses/shop/alerts/limits')
  await heading('Alert limits')
  await screen.findByLabelText('Times the usual amount')
  type('Times the usual amount', '1')
  click('Save limits')
  expect(await screen.findByText('Enter a number from 1.01 to 100.')).toBeInTheDocument()
  expect(screen.getByLabelText('Times the usual amount')).toBeInvalid()

  answers[`PUT ${ALERTS}/limits?version=4`] = ok({ limits: { ...limits, largeMultiple: '3' }, version: 5 })
  type('Times the usual amount', '3')
  click('Save limits')
  expect(await screen.findByText(/^Saved\./)).toBeInTheDocument()
  expect(changes().at(-1)?.body).toEqual({ ...limits, largeMultiple: '3' })
  expect(screen.getByLabelText('Times the usual amount')).toHaveValue('3')
})

test('others can see the limits but not change them', async () => {
  signIn('ACCOUNTANT')
  renderAt('/businesses/shop/alerts/limits')
  expect(await screen.findByText('Only an Owner can change these limits.')).toBeInTheDocument()
  expect(screen.getByText('5000.00')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Save limits' })).not.toBeInTheDocument()
})

test('the dashboard links to the open alerts', async () => {
  renderAt('/businesses/shop')
  expect(await screen.findByRole('link', { name: '2 open alerts' })).toHaveAttribute('href', '/businesses/shop/alerts')
})
