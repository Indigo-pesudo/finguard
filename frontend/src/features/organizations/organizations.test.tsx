import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test, vi } from 'vitest'
import { answers, asha, changes, click, heading, notLoggedIn, renderAt, requests, type, installFakeApi } from '@/test/fakeApi'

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
  version: 3,
  role: 'OWNER',
}
const cafe = { ...shop, id: 'cafe', legalName: 'Corner Cafe', role: 'VIEWER' }
const ravi = { userId: '2', email: 'ravi@example.com', displayName: 'Ravi', role: 'VIEWER' }
const ok = (body: unknown) => ({ status: 200, body })

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop, cafe])
  answers['GET /organizations/shop'] = ok(shop)
  answers['GET /organizations/cafe'] = ok(cafe)
  answers['GET /organizations/shop/members'] = ok([ravi])
  answers['GET /organizations/cafe/members'] = ok([{ ...ravi, displayName: 'Meera' }])
  answers['GET /states'] = ok([
    { code: '27', name: 'Maharashtra' },
    { code: '29', name: 'Karnataka' },
  ])
})

test('lists businesses with the role in each', async () => {
  renderAt('/')
  expect(await screen.findByRole('link', { name: /Asha Traders/ })).toHaveTextContent('Owner')
  expect(screen.getByRole('link', { name: /Corner Cafe/ })).toHaveTextContent('Viewer')
})

test('adds a business and opens it, asking for a GSTIN only when registered', async () => {
  answers['POST /organizations'] = { status: 201, body: shop }
  const { router } = renderAt('/businesses/new')
  await screen.findByRole('option', { name: 'Karnataka' })
  expect(screen.queryByLabelText('GSTIN')).not.toBeInTheDocument()

  type('Legal name', 'Asha Traders')
  type('Address', '1 Test Road')
  type('State', '27')
  type('GST status', 'REGULAR')
  type('GSTIN', '27AAPFU0939F1ZV')
  fireEvent.click(screen.getByLabelText('Round invoice totals to the nearest rupee'))
  click('Add business')

  await heading('Dashboard')
  expect(router.state.location.pathname).toBe('/businesses/shop')
  expect(changes()[0]?.body).toEqual({
    legalName: 'Asha Traders',
    address: '1 Test Road',
    stateCode: '27',
    gstStatus: 'REGULAR',
    gstin: '27AAPFU0939F1ZV',
    invoicePrefix: 'INV',
    roundOffEnabled: true,
  })
})

test('an Owner edits details based on the version they saw', async () => {
  answers['PUT /organizations/shop?version=3'] = ok({ ...shop, legalName: 'New Name', version: 4 })
  answers['PUT /organizations/shop?version=4'] = {
    status: 409,
    body: { code: 'CHANGED_BY_SOMEONE_ELSE', detail: 'Someone else changed these details.' },
  }
  renderAt('/businesses/shop/details')
  await screen.findByRole('option', { name: 'Maharashtra' })
  expect(screen.getByLabelText('State')).toHaveValue('27')
  type('Legal name', 'New Name')
  click('Save changes')
  await screen.findByText('Saved.')
  expect(changes()[0]?.body).toMatchObject({ legalName: 'New Name', stateCode: '27', gstin: null })

  type('Legal name', 'Newer Name')
  click('Save changes')
  expect(await screen.findByRole('alert')).toHaveTextContent('Someone else changed these details.')
  expect(screen.getByLabelText('Legal name')).toHaveValue('Newer Name')
})

test('a Viewer can read but gets no controls to change anything', async () => {
  const { router } = renderAt('/businesses/cafe/details')
  await screen.findByText('Only an Owner can change these details.')
  expect(screen.queryByRole('button', { name: 'Save changes' })).not.toBeInTheDocument()
  expect(screen.queryByRole('link', { name: 'Activity' })).not.toBeInTheDocument()

  await router.navigate('/businesses/cafe/members')
  const row = (await screen.findByText('Meera')).closest('li')!
  expect(within(row).getByText('Viewer')).toBeInTheDocument()
  expect(within(row).queryByRole('button')).not.toBeInTheDocument()
  expect(screen.queryByText('Add a member')).not.toBeInTheDocument()
})

test('switching business shows only that business', async () => {
  const { router } = renderAt('/businesses/shop/members')
  await screen.findByText('Ravi')
  await screen.findByRole('option', { name: 'Corner Cafe' })
  type('Business', 'cafe')
  await screen.findByText('You are: Viewer')
  await router.navigate('/businesses/cafe/members')

  await screen.findByText('Meera')
  expect(screen.queryByText('Ravi')).not.toBeInTheDocument()
})

test('an Owner adds, changes and removes members', async () => {
  answers['POST /organizations/shop/members'] = { status: 201, body: ravi }
  answers['PUT /organizations/shop/members/2'] = ok({ ...ravi, role: 'OWNER' })
  answers['DELETE /organizations/shop/members/2'] = { status: 204 }
  const confirm = vi.fn(() => false)
  vi.stubGlobal('confirm', confirm)
  renderAt('/businesses/shop/members')
  await screen.findByText('Ravi')

  type('Email', 'ravi@example.com')
  type('Role', 'ACCOUNTANT')
  click('Add member')
  await waitFor(() => expect(screen.getByLabelText('Email')).toHaveValue(''))
  type('Role of Ravi', 'OWNER')
  await waitFor(() => expect(screen.getByRole('button', { name: 'Remove Ravi' })).toBeEnabled())
  click('Remove Ravi')
  expect(changes()).toHaveLength(2)
  confirm.mockReturnValue(true)
  click('Remove Ravi')

  await waitFor(() => expect(changes()).toHaveLength(3))
  expect(changes().map((c) => [c.method, c.body])).toEqual([
    ['POST', { email: 'ravi@example.com', role: 'ACCOUNTANT' }],
    ['PUT', { role: 'OWNER' }],
    ['DELETE', undefined],
  ])
})

test('explains why the last Owner cannot be removed', async () => {
  answers['PUT /organizations/shop/members/2'] = {
    status: 422,
    body: { code: 'LAST_OWNER', detail: 'A business needs at least one Owner.' },
  }
  renderAt('/businesses/shop/members')
  await screen.findByText('Ravi')
  type('Role of Ravi', 'ACCOUNTANT')
  expect(await screen.findByRole('alert')).toHaveTextContent('A business needs at least one Owner.')
  expect(screen.getByLabelText('Role of Ravi')).toHaveValue('VIEWER')
})

test('shows activity in Indian time with readable changes, page by page', async () => {
  const event = {
    id: 'e1',
    // 27 December in India, but still 26 December in UTC.
    occurredAt: '2026-12-26T18:45:00Z',
    actorName: 'Asha Rao',
    action: 'ORGANIZATION_UPDATED',
    changes: { stateCode: { before: '27', after: '29' }, roundOffEnabled: { before: false, after: true } },
  }
  answers['GET /organizations/shop/audit-events?page=0'] = ok({ events: [event], hasMore: true })
  answers['GET /organizations/shop/audit-events?page=1'] = ok({
    events: [{ ...event, id: 'e2', action: 'MEMBER_ADDED', changes: { role: { before: null, after: 'VIEWER' } } }],
    hasMore: false,
  })
  renderAt('/businesses/shop/activity')

  expect(await screen.findByText('State: Maharashtra → Karnataka')).toBeInTheDocument()
  expect(screen.getByText('Round-off: off → on')).toBeInTheDocument()
  expect(screen.getByText(/27 Dec 2026/)).toBeInTheDocument()
  click('Older')
  expect(await screen.findByText('Role: Viewer')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Older' })).toBeDisabled()
})

test('a business you cannot open shows the reason without retrying', async () => {
  answers['GET /organizations/other'] = { status: 404, body: { code: 'NOT_FOUND', detail: 'You are not a member.' } }
  renderAt('/businesses/other')
  expect(await screen.findByRole('alert')).toHaveTextContent('You are not a member.')
  expect(requests.filter((r) => r.path === '/organizations/other')).toHaveLength(1)
})

test('an expired session leads to the login page', async () => {
  const { queryClient } = renderAt('/businesses/shop/members')
  await screen.findByText('Ravi')
  answers['PUT /organizations/shop/members/2'] = notLoggedIn
  answers['GET /auth/me'] = notLoggedIn
  type('Role of Ravi', 'OWNER')

  await heading('Log in')
  expect(queryClient.getQueryData(['organizations'])).toBeUndefined()
})

test('a network problem keeps unsaved edits, but losing access hides the business', async () => {
  const { queryClient } = renderAt('/businesses/shop/details')
  await screen.findByRole('option', { name: 'Maharashtra' })
  type('Legal name', 'Unsaved')
  const reload = () => queryClient.refetchQueries({ queryKey: ['organizations', 'shop'] }, { throwOnError: false })
  queryClient.setDefaultOptions({ queries: { retry: false } })

  delete answers['GET /organizations/shop']
  await reload()
  expect(screen.getByLabelText('Legal name')).toHaveValue('Unsaved')

  answers['GET /organizations/shop'] = { status: 404, body: { code: 'NOT_FOUND', detail: 'You are not a member.' } }
  await reload()
  expect(await screen.findByRole('alert')).toHaveTextContent('You are not a member.')
  expect(screen.queryByLabelText('Legal name')).not.toBeInTheDocument()
})

test('after logging out, the next person starts at home', async () => {
  answers['POST /auth/logout'] = { status: 204 }
  answers['POST /auth/login'] = ok({ ...asha, displayName: 'Ravi' })
  const { router } = renderAt('/businesses/shop/members')
  await screen.findByText('Add a member')
  answers['GET /auth/me'] = notLoggedIn
  click('Log out')
  await heading('Log in')
  click('Log in')

  await heading('Welcome, Ravi')
  expect(router.state.location.pathname).toBe('/')
})
