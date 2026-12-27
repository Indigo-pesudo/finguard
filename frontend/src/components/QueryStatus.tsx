import { Button } from '@/components/ui/button'

type Props = { error: Error | null; onRetry: () => void }

/** Shown while a page has no data: a loading message, or the error with a retry button. */
export function QueryStatus({ error, onRetry }: Props) {
  if (!error) return <p role="status">Loading…</p>
  return (
    <div role="alert">
      <p>{error.message}</p>
      <Button className="mt-4" onClick={onRetry}>
        Try again
      </Button>
    </div>
  )
}
