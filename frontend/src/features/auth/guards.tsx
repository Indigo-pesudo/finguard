import { Navigate, Outlet, useLocation, type Location } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useCurrentUser } from '@/features/auth/api'

/** Pages inside need a login. This is for convenience: the backend enforces access. */
export function RequireLogin() {
  const user = useCurrentUser()
  const location = useLocation()
  if (user.data === undefined) return <QueryStatus error={user.error} onRetry={() => user.refetch()} />
  if (user.data === null) return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}

/** Login and register pages. Logged-in users go to the page they first asked for. */
export function GuestsOnly() {
  const user = useCurrentUser()
  const location = useLocation()
  if (user.isPending) return <QueryStatus error={null} onRetry={() => user.refetch()} />
  if (user.data) {
    const from = (location.state as { from?: Location } | null)?.from
    return <Navigate to={from ?? '/'} replace />
  }
  return <Outlet />
}
