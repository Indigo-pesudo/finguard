import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test, vi } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt, type } from '@/test/fakeApi'

installFakeApi()

const shop = {
  id: 'shop',
  legalName: 'Asha Traders',
  address: '1 Test Road',
  stateCode: '27',
  gstStatus: 'REGULAR',
  gstin: '27AAPFU0939F1ZV',
  invoicePrefix: 'INV',
  roundOffEnabled: false,
  version: 0,
  role: 'OWNER',
}
const ravi = {
  id: 'ravi',
  name: 'Ravi Stores',
  customer: true,
  vendor: false,
  stateCode: '29',
  gstin: null,
  address: null,
  archived: false,
  version: 0,
}
const gst18 = {
  id: 'gst18',
  name: 'GST 18%',
  treatment: 'TAXABLE',
  percentage: '18',
  effectiveFrom: '2026-04-01',
  effectiveTo: null,
  retired: false,
}
const draft = {
  id: 'draft',
  status: 'DRAFT',
  customerId: 'old',
  customerName: 'Old Customer',
  invoiceDate: '2026-12-27',
  dueDate: '2027-01-26',
  placeOfSupply: '27',
  supplyType: 'INTRA_STATE',
  lines: [
    {
      description: 'Paper',
      hsnSac: '4802',
      quantity: '3',
      unit: 'box',
      unitPrice: '333.33',
      gross: '999.99',
      discountType: 'PERCENTAGE',
      discountValue: '10',
      discountAmount: '100.00',
      taxableAmount: '899.99',
      taxRateId: 'gst18',
      taxRateName: 'GST 18%',
      taxTreatment: 'TAXABLE',
      taxes: [
        { taxType: 'CGST', percentage: '9', amount: '81.00' },
        { taxType: 'SGST', percentage: '9', amount: '81.00' },
      ],
      total: '1061.99',
    },
  ],
  grossTotal: '999.99',
  discountTotal: '100.00',
  taxableTotal: '899.99',
  taxTotals: [
    { taxType: 'CGST', amount: '81.00' },
    { taxType: 'SGST', amount: '81.00' },
  ],
  roundOffAmount: '0.00',
  total: '1061.99',
  version: 4,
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
  answers['GET /states'] = ok([
    { code: '27', name: 'Maharashtra' },
    { code: '29', name: 'Karnataka' },
  ])
  answers[`GET ${SHOP}/contacts?search=&archived=false&page=0&type=CUSTOMER`] = ok({ contacts: [ravi], hasMore: false })
  answers[`GET ${SHOP}/tax-rates`] = ok([gst18, { ...gst18, id: 'old', name: 'Old rate', retired: true }])
  answers[`GET ${SHOP}/invoices?page=0`] = ok({ invoices: [draft], hasMore: false })
  answers[`GET ${SHOP}/invoices/draft`] = ok(draft)
})

test('creates a draft, with the place of supply taken from the customer', async () => {
  answers[`POST ${SHOP}/invoices`] = { status: 201, body: draft }
  const { router } = renderAt('/businesses/shop/invoices/new')
  await screen.findByRole('option', { name: 'Ravi Stores' })
  await screen.findByRole('option', { name: 'Karnataka' })
  expect(screen.queryByRole('option', { name: /Old rate/ })).not.toBeInTheDocument()

  type('Customer', 'ravi')
  expect(screen.getByLabelText('Place of supply')).toHaveValue('29')
  type('Invoice date', '2026-12-27')
  type('Due date', '2027-01-26')
  type('Description', 'Paper')
  type('Unit price in ₹, without GST', '99.95')
  type('Tax rate', 'gst18')
  click('Save draft')

  await heading('Draft invoice')
  expect(router.state.location.pathname).toBe('/businesses/shop/invoices/draft')
  expect(changes()[0]?.body).toEqual({
    customerId: 'ravi',
    invoiceDate: '2026-12-27',
    dueDate: '2027-01-26',
    placeOfSupply: '29',
    lines: [
      {
        description: 'Paper',
        hsnSac: null,
        quantity: '1',
        unit: null,
        unitPrice: '99.95',
        discountType: null,
        discountValue: null,
        taxRateId: 'gst18',
      },
    ],
  })
})

test('points out empty fields without asking the backend', async () => {
  renderAt('/businesses/shop/invoices/new')
  await screen.findByRole('option', { name: 'Ravi Stores' })
  click('Save draft')
  await screen.findByText('Choose a customer.')
  for (const message of ['Enter the due date.', 'Enter a description.', 'Enter a unit price.', 'Choose a tax rate.']) {
    expect(screen.getByText(message)).toBeInTheDocument()
  }
  expect(changes()).toHaveLength(0)
})

test('shows backend errors beside the right line, and errors about all lines at the top', async () => {
  const one = `PUT ${SHOP}/invoices/draft?version=4`
  answers[one] = refused({ 'lines[1].quantity': 'The quantity must be above 0.' })
  renderAt('/businesses/shop/invoices/draft')
  fireEvent.click(await screen.findByRole('button', { name: 'Add a line' }))
  const second = screen.getByRole('group', { name: 'Line 2' })
  fireEvent.change(within(second).getByLabelText('Description'), { target: { value: 'Pens' } })
  fireEvent.change(within(second).getByLabelText('Quantity'), { target: { value: '0' } })
  fireEvent.change(within(second).getByLabelText('Unit price in ₹, without GST'), { target: { value: '5' } })
  fireEvent.change(within(second).getByLabelText('Tax rate'), { target: { value: 'gst18' } })
  click('Save draft')
  expect(await within(second).findByText('The quantity must be above 0.')).toBeInTheDocument()
  expect(within(second).getByLabelText('Description')).toHaveValue('Pens')

  answers[one] = refused({ lines: 'The invoice total is too large.' })
  click('Save draft')
  expect(await screen.findByRole('alert')).toHaveTextContent('The invoice total is too large.')
})

test('edits a draft from the version on screen and shows the new amounts', async () => {
  answers[`PUT ${SHOP}/invoices/draft?version=4`] = ok({ ...draft, total: '1234567.89', version: 5 })
  renderAt('/businesses/shop/invoices/draft')
  await screen.findByLabelText('Description')
  await screen.findByRole('option', { name: 'Ravi Stores' })
  expect(screen.getByLabelText('Customer')).toHaveValue('old')
  expect(screen.getAllByText('₹1,061.99')).toHaveLength(2)
  expect(screen.getByText('-₹100.00')).toBeInTheDocument()
  expect(screen.getByText('CGST 9%: ₹81.00')).toBeInTheDocument()

  type('Discount type', '')
  click('Save draft')
  await screen.findByText('Saved.')
  expect(screen.getByText('₹12,34,567.89')).toBeInTheDocument()
  expect(changes()[0]?.body).toMatchObject({
    customerId: 'old',
    lines: [{ hsnSac: '4802', unit: 'box', discountType: null, discountValue: null }],
  })
})

test('a conflicting edit is reported and stays on screen', async () => {
  answers[`PUT ${SHOP}/invoices/draft?version=4`] = {
    status: 409,
    body: { code: 'CHANGED_BY_SOMEONE_ELSE', detail: 'Someone else changed these details.' },
  }
  renderAt('/businesses/shop/invoices/draft')
  await screen.findByLabelText('Description')
  type('Description', 'My edit')
  click('Save draft')
  expect(await screen.findByRole('alert')).toHaveTextContent('Someone else changed these details.')
  expect(screen.getByLabelText('Description')).toHaveValue('My edit')
})

test('deletes a draft only after confirming', async () => {
  answers[`DELETE ${SHOP}/invoices/draft?version=4`] = { status: 204 }
  const confirm = vi.fn(() => false)
  vi.stubGlobal('confirm', confirm)
  renderAt('/businesses/shop/invoices/draft')
  fireEvent.click(await screen.findByRole('button', { name: 'Delete draft' }))
  expect(changes()).toHaveLength(0)
  confirm.mockReturnValue(true)
  click('Delete draft')
  await heading('Invoices')
  expect(changes()).toHaveLength(1)
})

test('a business that cannot charge GST sees no tax fields', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, gstStatus: 'UNREGISTERED', gstin: null })
  renderAt('/businesses/shop/invoices/new')
  await screen.findByLabelText('Unit price in ₹')
  expect(screen.queryByLabelText('Tax rate')).not.toBeInTheDocument()
})

test('a Viewer can look at invoices and rates but not change them', async () => {
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  const { router } = renderAt('/businesses/shop/invoices')
  fireEvent.click(await screen.findByRole('link', { name: /Old Customer/ }))
  await screen.findByText('CGST 9%: ₹81.00')
  expect(screen.queryByRole('button', { name: /Save|Delete/ })).not.toBeInTheDocument()

  await router.navigate('/businesses/shop/invoices/new')
  expect(await screen.findByText('Your role does not allow this.')).toBeInTheDocument()
  await router.navigate('/businesses/shop/tax-rates')
  expect(await screen.findAllByText('18%, from 1 Apr 2026')).toHaveLength(2)
  expect(screen.queryByRole('button', { name: /Retire|Add/ })).not.toBeInTheDocument()
})

test('an Owner adds and retires tax rates', async () => {
  answers[`POST ${SHOP}/tax-rates`] = { status: 201, body: gst18 }
  answers[`POST ${SHOP}/tax-rates/gst18/retire`] = ok({ ...gst18, retired: true })
  vi.stubGlobal('confirm', () => true)
  renderAt('/businesses/shop/tax-rates')
  await screen.findByText('GST 18%')
  type('Name', 'Books')
  type('GST percentage', '5')
  type('Type', 'EXEMPT')
  expect(screen.queryByLabelText('GST percentage')).not.toBeInTheDocument()
  type('First day', '2026-04-01')
  click('Add tax rate')
  await waitFor(() => expect(screen.getByLabelText('Name')).toHaveValue(''))
  click('Retire GST 18%')

  await waitFor(() => expect(changes()).toHaveLength(2))
  expect(changes()[0]?.body).toEqual({
    name: 'Books',
    treatment: 'EXEMPT',
    percentage: null,
    effectiveFrom: '2026-04-01',
    effectiveTo: null,
  })
  expect(changes()[1]?.path).toBe(`${SHOP}/tax-rates/gst18/retire`)
})
