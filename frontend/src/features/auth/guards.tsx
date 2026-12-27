import { Navigate, Outlet, useLocation, type Location } from 'react-router'
import { Button } from '@/components/ui/button'
import { useCurrentUser } from '@/features/auth/api'

/** Pages inside need a login. This is for convenience: the backend enforces access. */
export function RequireLogin() {
  const user = useCurrentUser()
  const location = useLocation()
  if (user.isPending) return <p role="status">Loading…</p>
  if (user.data === undefined) return <LoadFailed message={user.error?.message} onRetry={() => user.refetch()} />
  if (user.data === null) return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}

/** Login and register pages. Logged-in users go to the page they first asked for. */
export function GuestsOnly() {
  const user = useCurrentUser()
  const location = useLocation()
  if (user.isPending) return <p role="status">Loading…</p>
  if (user.data) {
    const from = (location.state as { from?: Location } | null)?.from
    return <Navigate to={from ?? '/'} replace />
  }
  return <Outlet />
}

function LoadFailed({ message, onRetry }: { message?: string; onRetry: () => void }) {
  return (
    <div role="alert">
      <p>{message ?? 'Something went wrong.'}</p>
      <Button className="mt-4" onClick={onRetry}>
        Try again
      </Button>
    </div>
  )
}
