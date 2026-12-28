import type { ReactNode } from 'react'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'

type Props = {
  submitLabel: string
  pending: boolean
  /** An error about the whole form. Errors about one field appear beside that field. */
  error?: string
  /** Receives the values by field name. An unticked checkbox is missing. */
  onSubmit: (values: Record<string, string | undefined>, form: HTMLFormElement) => void
  children: ReactNode
  className?: string
  submitClassName?: string
}

export function SubmitForm({
  submitLabel,
  pending,
  error,
  onSubmit,
  children,
  className,
  submitClassName,
}: Props) {
  return (
    <form
      // The backend checks the values, so there is one set of rules and messages.
      noValidate
      className={cn('space-y-4', className)}
      onSubmit={(event) => {
        event.preventDefault()
        if (pending) return
        const values = [...new FormData(event.currentTarget)].map(([name, value]) => [name, String(value)])
        onSubmit(Object.fromEntries(values), event.currentTarget)
      }}
    >
      {error && (
        <p role="alert" className="rounded-lg bg-destructive/10 px-3 py-2 text-sm text-destructive">
          {error}
        </p>
      )}
      {children}
      <Button type="submit" size="lg" className={submitClassName} disabled={pending}>
        {pending ? 'Please wait…' : submitLabel}
      </Button>
    </form>
  )
}
