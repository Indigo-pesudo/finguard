import { useId, type ComponentProps, type ReactNode } from 'react'
import { cn } from '@/lib/utils'

type FieldProps = { label: string; hint?: string; error?: string }

const controlClass = cn(
  'w-full rounded-lg border border-input bg-background px-3 text-sm outline-none',
  'focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50',
  'aria-invalid:border-destructive aria-invalid:ring-destructive/20',
  'disabled:bg-muted disabled:text-muted-foreground',
)

/** Connects the label, and lets screen readers announce the hint or error. */
function useField({ hint, error }: FieldProps) {
  const id = useId()
  return {
    id,
    'aria-invalid': error ? true : undefined,
    'aria-describedby': (error ?? hint) ? `${id}-message` : undefined,
  }
}

function Field({ id, label, hint, error, children }: FieldProps & { id: string; children: ReactNode }) {
  const message = error ?? hint
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      {children}
      {message && (
        <p id={`${id}-message`} className={cn('text-sm', error ? 'text-destructive' : 'text-muted-foreground')}>
          {message}
        </p>
      )}
    </div>
  )
}

export function FormField({ label, hint, error, ...input }: Omit<ComponentProps<'input'>, 'id'> & FieldProps) {
  const field = useField({ label, hint, error })
  return (
    <Field id={field.id} label={label} hint={hint} error={error}>
      <input {...field} className={cn(controlClass, 'h-9')} {...input} />
    </Field>
  )
}

export function TextAreaField({ label, hint, error, ...input }: Omit<ComponentProps<'textarea'>, 'id'> & FieldProps) {
  const field = useField({ label, hint, error })
  return (
    <Field id={field.id} label={label} hint={hint} error={error}>
      <textarea {...field} rows={3} className={cn(controlClass, 'py-2')} {...input} />
    </Field>
  )
}

/** Pass the options as children. */
export function SelectField({ label, hint, error, ...input }: Omit<ComponentProps<'select'>, 'id'> & FieldProps) {
  const field = useField({ label, hint, error })
  return (
    <Field id={field.id} label={label} hint={hint} error={error}>
      <select {...field} className={cn(controlClass, 'h-9')} {...input} />
    </Field>
  )
}
