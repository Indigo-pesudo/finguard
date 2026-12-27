import type { ReactNode } from 'react'
import { Button } from '@/components/ui/button'

type Props = {
  title: string
  submitLabel: string
  pending: boolean
  /** An error about the whole form. Errors about one field appear beside that field. */
  error?: string
  onSubmit: (values: Record<string, string>) => void
  children: ReactNode
  footer: ReactNode
}

export function AuthForm({ title, submitLabel, pending, error, onSubmit, children, footer }: Props) {
  return (
    <div className="mx-auto max-w-sm">
      <h1 className="text-2xl font-semibold">{title}</h1>
      <form
        // The backend checks the values, so there is one set of rules and messages.
        noValidate
        className="mt-6 space-y-4"
        onSubmit={(event) => {
          event.preventDefault()
          if (pending) return
          const values = new FormData(event.currentTarget)
          onSubmit(Object.fromEntries([...values].map(([name, value]) => [name, String(value)])))
        }}
      >
        {error && (
          <p role="alert" className="rounded-lg bg-destructive/10 px-3 py-2 text-sm text-destructive">
            {error}
          </p>
        )}
        {children}
        <Button type="submit" size="lg" className="w-full" disabled={pending}>
          {pending ? 'Please wait…' : submitLabel}
        </Button>
      </form>
      <p className="mt-4 text-sm text-muted-foreground">{footer}</p>
    </div>
  )
}
