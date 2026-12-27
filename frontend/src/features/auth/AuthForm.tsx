import type { ComponentProps, ReactNode } from 'react'
import { SubmitForm } from '@/components/SubmitForm'

type Props = ComponentProps<typeof SubmitForm> & { title: string; footer: ReactNode }

export function AuthForm({ title, footer, ...form }: Props) {
  return (
    <div className="mx-auto max-w-sm">
      <h1 className="text-2xl font-semibold">{title}</h1>
      <SubmitForm className="mt-6" submitClassName="w-full" {...form} />
      <p className="mt-4 text-sm text-muted-foreground">{footer}</p>
    </div>
  )
}
