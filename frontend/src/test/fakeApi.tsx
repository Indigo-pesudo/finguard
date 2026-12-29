import { QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, vi } from 'vitest'
import { createQueryClient } from '@/app/queryClient'
import { routes } from '@/app/routes'

export const asha = { id: '1', email: 'asha@example.com', displayName: 'Asha Rao' }
export const notLoggedIn = { status: 401, body: { code: 'NOT_LOGGED_IN', detail: 'Log in to continue.' } }

type Answer = { status: number; body?: unknown }

/** What the pretend backend answers, by method and path. Anything missing is a network failure. */
export let answers: Record<string, Answer | (() => Answer)>
export let requests: { method: string; path: string; body?: unknown; csrf: string | null; key?: string }[]

/** Call once at the top of a test file. */
export function installFakeApi() {
  beforeEach(() => {
    answers = { 'GET /auth/me': notLoggedIn, 'GET /organizations': { status: 200, body: [] } }
    requests = []
    document.cookie = 'XSRF-TOKEN=token-1'
    vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) => {
      const method = init.method ?? 'GET'
      const path = url.replace('/api/v1', '')
      const csrf = new Headers(init.headers).get('X-XSRF-TOKEN')
      const key = new Headers(init.headers).get('Idempotency-Key') ?? undefined
      const body =
        init.body instanceof FormData ? Object.fromEntries(init.body) : init.body ? JSON.parse(init.body as string) : undefined
      requests.push({ method, path, csrf, key, body })
      const found = answers[`${method} ${path}`]
      if (!found) throw new TypeError('Failed to fetch')
      const answer = typeof found === 'function' ? found() : found
      // Like the real backend, remember who logged in. Otherwise a later refresh logs them out again.
      if (['/auth/login', '/auth/register'].includes(path) && answer.status < 300) {
        answers['GET /auth/me'] = { status: 200, body: answer.body }
      }
      return new Response(answer.body === undefined ? null : JSON.stringify(answer.body), { status: answer.status })
    })
  })
  afterEach(() => vi.unstubAllGlobals())
}

export function renderAt(path: string) {
  const queryClient = createQueryClient()
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
  return { queryClient, router }
}

export const type = (label: string, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
export const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }))
export const heading = (name: string) => screen.findByRole('heading', { name })
export const changes = () => requests.filter((request) => request.method !== 'GET')
