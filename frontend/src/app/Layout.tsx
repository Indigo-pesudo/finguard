import { Link, Outlet } from 'react-router'
import { Button } from '@/components/ui/button'
import { useCurrentUser, useLogout } from '@/features/auth/api'

export function Layout() {
  const user = useCurrentUser()
  const logout = useLogout()
  return (
    <div className="mx-auto min-h-screen max-w-5xl px-6 py-8 print:p-0">
      <header className="print:hidden flex min-h-12 items-center justify-between gap-4 border-b pb-4">
        <Link to="/" className="text-lg font-semibold">
          FinGuard
        </Link>
        {user.data && (
          <div className="flex min-w-0 items-center gap-3 text-sm">
            <span className="truncate">{user.data.displayName}</span>
            <Button variant="outline" disabled={logout.isPending} onClick={() => logout.mutate()}>
              Log out
            </Button>
          </div>
        )}
      </header>
      {logout.isError && (
        <p role="alert" className="mt-4 text-sm text-destructive">
          You are still logged in. {logout.error.message}
        </p>
      )}
      <main className="py-8 print:p-0">
        <Outlet />
      </main>
    </div>
  )
}
