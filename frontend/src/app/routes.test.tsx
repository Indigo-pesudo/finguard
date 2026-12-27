import { screen, waitFor } from '@testing-library/react'
import { expect, test } from 'vitest'
import { answers, asha, changes, click, heading, notLoggedIn, renderAt, type, installFakeApi } from '@/test/fakeApi'

installFakeApi()

test('sends visitors to the login page, then back after logging in', async () => {
  answers['POST /auth/login'] = { status: 200, body: asha }
  const { router } = renderAt('/?tab=1')
  await heading('Log in')

  type('Email', 'asha@example.com')
  type('Password', 'correct horse battery')
  click('Log in')

  await heading('Welcome, Asha Rao')
  expect(router.state.location.search).toBe('?tab=1')
  expect(changes()).toEqual([
    {
      method: 'POST',
      path: '/auth/login',
      csrf: 'token-1',
      body: { email: 'asha@example.com', password: 'correct horse battery' },
    },
  ])
})

test('shows a wrong-password message and stays on the page', async () => {
  answers['POST /auth/login'] = {
    status: 401,
    body: { code: 'INVALID_CREDENTIALS', detail: 'Wrong email or password.' },
  }
  renderAt('/login')
  await heading('Log in')
  type('Email', 'asha@example.com')
  click('Log in')

  expect(await screen.findByRole('alert')).toHaveTextContent('Wrong email or password.')
  expect(screen.getByLabelText('Email')).toHaveValue('asha@example.com')
})

test('fetches a CSRF token before posting when there is none', async () => {
  answers['POST /auth/login'] = { status: 200, body: asha }
  renderAt('/login')
  await heading('Log in')
  document.cookie = 'XSRF-TOKEN=; max-age=0'
  answers['GET /auth/me'] = () => {
    document.cookie = 'XSRF-TOKEN=token-2'
    return notLoggedIn
  }
  click('Log in')

  await heading('Welcome, Asha Rao')
  expect(changes()[0]?.csrf).toBe('token-2')
})

test('registers and opens the home page', async () => {
  answers['POST /auth/register'] = { status: 201, body: asha }
  renderAt('/register')
  await heading('Create an account')
  type('Your name', 'Asha Rao')
  type('Email', 'asha@example.com')
  type('Password', 'correct horse battery')
  click('Create account')

  await heading('Welcome, Asha Rao')
})

test('shows registration errors beside their fields', async () => {
  answers['POST /auth/register'] = {
    status: 400,
    body: { code: 'VALIDATION_FAILED', detail: 'Check the fields.', errors: { password: 'Too short.' } },
  }
  renderAt('/register')
  await heading('Create an account')
  click('Create account')

  await waitFor(() => expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('Too short.'))
  expect(screen.getByLabelText('Password')).toBeInvalid()

  answers['POST /auth/register'] = { status: 409, body: { code: 'EMAIL_TAKEN', detail: 'Already exists.' } }
  click('Create account')
  await waitFor(() => expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Already exists.'))
})

test('logging out returns to login and clears cached data', async () => {
  answers['GET /auth/me'] = { status: 200, body: asha }
  answers['POST /auth/logout'] = { status: 204 }
  const { queryClient } = renderAt('/')
  await heading('Welcome, Asha Rao')
  queryClient.setQueryData(['invoices'], ['private'])
  answers['GET /auth/me'] = notLoggedIn
  click('Log out')

  await heading('Log in')
  expect(queryClient.getQueryData(['invoices'])).toBeUndefined()
  expect(screen.queryByText('Asha Rao')).not.toBeInTheDocument()
})

test('says so when logging out fails', async () => {
  answers['GET /auth/me'] = { status: 200, body: asha }
  renderAt('/')
  await heading('Welcome, Asha Rao')
  click('Log out')

  expect(await screen.findByRole('alert')).toHaveTextContent('You are still logged in.')
  expect(screen.getByRole('heading', { name: 'Welcome, Asha Rao' })).toBeInTheDocument()
})

test('logged-in users skip the login page', async () => {
  answers['GET /auth/me'] = { status: 200, body: asha }
  renderAt('/login')
  await heading('Welcome, Asha Rao')
})

test('offers a retry when the server cannot be reached', async () => {
  delete answers['GET /auth/me']
  renderAt('/')
  expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the server.')

  answers['GET /auth/me'] = { status: 200, body: asha }
  click('Try again')
  await heading('Welcome, Asha Rao')
})

test('shows a not-found page with a link home', async () => {
  renderAt('/missing')
  await heading('Page not found')
  expect(screen.getByRole('link', { name: 'Go to home' })).toHaveAttribute('href', '/')
})
