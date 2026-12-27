import type { components } from '@/lib/api-types'

/** The backend's data types by name. After an API change, see "Adding a feature" in the README. */
export type Schemas = components['schemas']

/** An error answer from the backend. `code` is stable; `errors` maps form fields to messages. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly errors: Record<string, string>

  constructor(status: number, code: string, message: string, errors: Record<string, string> = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.errors = errors
  }
}

const UNREACHABLE = 'Cannot reach the server. Check your connection and try again.'

function csrfToken() {
  return document.cookie
    .split('; ')
    .find((cookie) => cookie.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length)
}

async function send(path: string, init: RequestInit) {
  try {
    return await fetch(`/api/v1${path}`, { ...init, credentials: 'same-origin' })
  } catch {
    throw new ApiError(0, 'UNREACHABLE', UNREACHABLE)
  }
}

async function parse<T>(response: Response): Promise<T> {
  const body = await response.json().catch(() => undefined)
  if (response.ok) return body as T
  // A proxy in front of a stopped backend answers without our JSON format.
  if (!body?.code) throw new ApiError(response.status, 'UNREACHABLE', UNREACHABLE)
  throw new ApiError(response.status, body.code, body.detail, body.errors)
}

export async function apiGet<T>(path: string): Promise<T> {
  return parse<T>(await send(path, {}))
}

async function change<T>(method: string, path: string, body?: unknown, headers = {}): Promise<T> {
  // Login and logout remove the CSRF cookie. Any GET request issues a new one.
  if (!csrfToken()) await send('/auth/me', {})
  return parse<T>(
    await send(path, {
      method,
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrfToken() ?? '', ...headers },
      body: body === undefined ? undefined : JSON.stringify(body),
    }),
  )
}

export const apiPost = <T>(path: string, body?: unknown, headers?: Record<string, string>) =>
  change<T>('POST', path, body, headers)
export const apiPut = <T>(path: string, body: unknown) => change<T>('PUT', path, body)
export const apiDelete = (path: string) => change<void>('DELETE', path)
