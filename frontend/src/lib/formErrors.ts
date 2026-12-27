import { ApiError } from '@/lib/api'

/** Splits a failed request into one message for the form and one per field. */
export function formErrors(error: Error | null): { form?: string; fields: Record<string, string> } {
  if (!error) return { fields: {} }
  if (!(error instanceof ApiError)) return { form: 'Something went wrong. Try again.', fields: {} }
  if (error.code === 'EMAIL_TAKEN') return { fields: { email: error.message } }
  if (Object.keys(error.errors).length > 0) return { fields: error.errors }
  return { form: error.message, fields: {} }
}
