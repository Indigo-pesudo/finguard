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
  role: 'ACCOUNTANT',
}
const ravi = {
  id: 'ravi',
  name: 'Ravi Stores',
  customer: true,
  vendor: false,
  stateCode: '27',
  gstin: null,
  address: null,
  archived: false,
  version: 2,
}
const ok = (body: unknown) => ({ status: 200, body })
const list = (names: string[], hasMore = false) =>
  ok({ contacts: names.map((name) => ({ ...ravi, id: name, name })), hasMore })
const CONTACTS = '/organizations/shop/contacts'

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers['GET /organizations/shop'] = ok(shop)
  answers['GET /states'] = ok([
    { code: '27', name: 'Maharashtra' },
    { code: '29', name: 'Karnataka' },
  ])
  answers[`GET ${CONTACTS}?search=&archived=false&page=0`] = ok({ contacts: [ravi], hasMore: false })
  answers[`GET ${CONTACTS}/ravi`] = ok(ravi)
})

test('adds a contact and opens it', async () => {
  answers[`POST ${CONTACTS}`] = { status: 201, body: ravi }
  const { router } = renderAt('/businesses/shop/contacts/new')
  await screen.findByRole('option', { name: 'Karnataka' })
  type('Name', 'Ravi Stores')
  fireEvent.click(screen.getByLabelText('Vendor'))
  type('State', '27')
  click('Add contact')

  await heading('Ravi Stores')
  expect(router.state.location.pathname).toBe('/businesses/shop/contacts/ravi')
  expect(changes()[0]?.body).toEqual({
    name: 'Ravi Stores',
    customer: true,
    vendor: true,
    stateCode: '27',
    gstin: null,
    address: null,
  })
})

test('shows an error beside the customer and vendor choice', async () => {
  answers[`POST ${CONTACTS}`] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check.', errors: { customer: 'Choose customer, vendor or both.' } },
  }
  renderAt('/businesses/shop/contacts/new')
  fireEvent.click(await screen.findByLabelText('Customer'))
  click('Add contact')
  await screen.findByText('Choose customer, vendor or both.')
  expect(screen.getByRole('group')).toHaveAccessibleDescription('Choose customer, vendor or both.')
})

test('searches and filters from the first page, and returns to the same list', async () => {
  answers[`GET ${CONTACTS}?search=&archived=false&page=0`] = list(['First'], true)
  answers[`GET ${CONTACTS}?search=&archived=false&page=1`] = list(['Second'])
  answers[`GET ${CONTACTS}?search=ra+%26&archived=false&page=0`] = list(['Searched'])
  answers[`GET ${CONTACTS}?search=ra+%26&archived=false&page=0&type=VENDOR`] = ok({ contacts: [ravi], hasMore: false })
  const { router } = renderAt('/businesses/shop/contacts')
  await screen.findByText('First')
  click('Next')
  await screen.findByText('Second')
  expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled()

  type('Search by name', ' ra & ')
  click('Search')
  await screen.findByText('Searched')
  type('Type', 'VENDOR')
  fireEvent.click(await screen.findByRole('link', { name: /Ravi Stores/ }))
  await heading('Ravi Stores')
  fireEvent.click(screen.getByRole('link', { name: 'All contacts' }))

  await heading('Contacts')
  expect(router.state.location.search).toBe('?search=ra+%26&type=VENDOR')
  expect(screen.getByLabelText('Search by name')).toHaveValue('ra &')
})

test('a conflicting edit is reported and stays on screen', async () => {
  answers[`PUT ${CONTACTS}/ravi?version=2`] = {
    status: 409,
    body: { code: 'CHANGED_BY_SOMEONE_ELSE', detail: 'Someone else changed these details.' },
  }
  renderAt('/businesses/shop/contacts/ravi')
  await screen.findByLabelText('Name')
  type('Name', 'My edit')
  click('Save changes')
  expect(await screen.findByRole('alert')).toHaveTextContent('Someone else changed these details.')
  expect(screen.getByLabelText('Name')).toHaveValue('My edit')
})

test('archives and restores, and an archived contact cannot be edited', async () => {
  answers[`POST ${CONTACTS}/ravi/archive`] = () => {
    answers[`GET ${CONTACTS}/ravi`] = ok({ ...ravi, archived: true, version: 3 })
    return ok({})
  }
  answers[`POST ${CONTACTS}/ravi/restore`] = () => {
    answers[`GET ${CONTACTS}/ravi`] = ok({ ...ravi, version: 4 })
    return ok({})
  }
  answers[`PUT ${CONTACTS}/ravi?version=4`] = ok({ ...ravi, version: 5 })
  renderAt('/businesses/shop/contacts/ravi')
  await screen.findByLabelText('Name')
  click('Archive contact')
  await screen.findByText(/This contact is archived/)
  expect(screen.queryByLabelText('Name')).not.toBeInTheDocument()

  await waitFor(() => expect(screen.getByRole('button', { name: 'Restore contact' })).toBeEnabled())
  click('Restore contact')
  await screen.findByLabelText('Name')
  click('Save changes')
  await screen.findByText('Saved.')
})

test('a Viewer can look at contacts but not change them', async () => {
  answers['GET /organizations/shop'] = ok({ ...shop, role: 'VIEWER' })
  const { router } = renderAt('/businesses/shop/contacts')
  fireEvent.click(await screen.findByRole('link', { name: /Ravi Stores/ }))
  expect(await screen.findByText('Maharashtra')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Save|Archive/ })).not.toBeInTheDocument()

  await router.navigate('/businesses/shop/contacts')
  await heading('Contacts')
  expect(screen.queryByRole('link', { name: 'Add a contact' })).not.toBeInTheDocument()
  await router.navigate('/businesses/shop/contacts/new')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
})
