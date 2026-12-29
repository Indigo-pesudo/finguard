import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, expect, test, vi } from 'vitest'
import { answers, asha, changes, click, heading, installFakeApi, renderAt } from '@/test/fakeApi'

installFakeApi()

const SHOP = '/organizations/shop'
const PAGE = '/businesses/shop/contacts/import'
const ok = (body: unknown) => ({ status: 200, body })
const shop = { id: 'shop', legalName: 'Asha Traders', gstStatus: 'UNREGISTERED', version: 0, role: 'ACCOUNTANT' }
const ready = {
  row: 2,
  status: 'READY',
  title: 'Ravi',
  amount: null,
  date: null,
  details: ['Customer', 'Maharashtra'],
  duplicate: null,
  problems: [],
}
const duplicate = { ...ready, row: 3, status: 'DUPLICATE', title: 'Meera', duplicate: 'Your contact “Meera” has the same name.' }
const wrong = {
  ...ready,
  row: 4,
  status: 'WRONG',
  title: '',
  problems: [{ column: 'State', value: '=1+1', message: 'Write the name of a state.' }],
}
const checked = (rows: Record<string, unknown>[]) => {
  const count = (status: string) => rows.filter((row) => row.status === status).length
  return ok({ rows, ready: count('READY'), duplicates: count('DUPLICATE'), wrong: count('WRONG') })
}

beforeEach(() => {
  answers['GET /auth/me'] = ok(asha)
  answers['GET /organizations'] = ok([shop])
  answers[`GET ${SHOP}`] = ok(shop)
})

const choose = async (file = new File(['Name\nRavi'], 'my.csv')) =>
  fireEvent.change(await screen.findByLabelText('CSV file'), { target: { files: [file] } })

test('checks a file, then imports it with a ticked duplicate', async () => {
  answers[`POST ${SHOP}/contacts/import/check`] = checked([ready, duplicate])
  answers[`POST ${SHOP}/contacts/import`] = { status: 409, body: { code: 'IMPORT_CHANGED', detail: 'Check again.' } }
  renderAt(PAGE)
  await heading('Import contacts')
  expect(screen.getByRole('link', { name: 'template' })).toHaveAttribute(
    'href',
    '/api/v1/organizations/shop/contacts/import/template',
  )
  await choose()
  expect(await screen.findByText('1 ready · 1 possible duplicate · 0 wrong')).toBeInTheDocument()
  expect(screen.getByText('Row 2 · Customer · Maharashtra')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Import 1 contact' })).toBeEnabled()
  fireEvent.click(within(screen.getByRole('region', { name: 'Possible duplicates' })).getByRole('checkbox'))
  click('Import 2 contacts')
  expect(await screen.findByText('Check again.')).toBeInTheDocument()

  answers[`POST ${SHOP}/contacts/import`] = ok({ added: 2, leftOut: 0 })
  click('Import 2 contacts')
  expect(await screen.findByText(/Added 2 contacts\./)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /^Import/ })).not.toBeInTheDocument()
  const [check, first, second] = changes()
  expect(check?.csrf).toBe('token-1')
  expect(first?.body).toMatchObject({ include: '3', rows: '2' })
  expect(await ((first?.body as { file: File }).file).text()).toBe('Name\nRavi')
  // The same key, so trying again can never import twice.
  expect(first?.key).toBeTruthy()
  expect(second?.key).toBe(first?.key)
})

test('explains wrong rows, offers them as a file, and does not import', async () => {
  answers[`POST ${SHOP}/contacts/import/check`] = checked([ready, duplicate, wrong])
  let saved: Blob | undefined
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: (blob: Blob) => ((saved = blob), 'blob:x'), revokeObjectURL: () => {} }))
  const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  renderAt(PAGE)
  await choose()
  expect(await screen.findByText('State: Write the name of a state.')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /^Import/ })).not.toBeInTheDocument()
  expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
  click('Download the problems')
  expect(clicked).toHaveBeenCalledOnce()
  clicked.mockRestore()
  expect(await saved?.text()).toContain(`"4","State","'=1+1","Write the name of a state."`)
})

test('shows problems with the file itself, and forgets the last check', async () => {
  answers[`POST ${SHOP}/contacts/import/check`] = checked([ready])
  renderAt(PAGE)
  await choose()
  await screen.findByText(/^1 ready/)
  await choose(new File([new Uint8Array(1024 * 1024 + 1)], 'big.csv'))
  expect(await screen.findByText(/larger than 1 MB/)).toBeInTheDocument()
  expect(screen.queryByText(/^1 ready/)).not.toBeInTheDocument()
  expect(changes()).toHaveLength(1)

  answers[`POST ${SHOP}/contacts/import/check`] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check.', errors: { file: 'The file is empty.' } },
  }
  await choose()
  await waitFor(() => expect(screen.getByLabelText('CSV file')).toHaveAccessibleDescription('The file is empty.'))
})

test('shows dates and amounts of expenses, and a Viewer cannot import', async () => {
  answers[`POST ${SHOP}/expenses/import/check`] = checked([
    { ...ready, title: 'Paper', amount: '1200.50', date: '2026-02-01', details: ['Office supplies', 'Unpaid'] },
  ])
  const { router } = renderAt('/businesses/shop/expenses/import')
  await choose()
  expect(await screen.findByText('Row 2 · 1 Feb 2026 · ₹1,200.50 · Office supplies · Unpaid')).toBeInTheDocument()
  answers[`GET ${SHOP}`] = ok({ ...shop, role: 'VIEWER' })
  answers['GET /organizations'] = ok([{ ...shop, role: 'VIEWER' }])
  await router.navigate('/')
  renderAt(PAGE)
  expect(await screen.findByText('Only an Owner or Accountant can import contacts.')).toBeInTheDocument()
})
