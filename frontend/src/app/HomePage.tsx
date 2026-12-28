import { Link } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { buttonVariants } from '@/components/ui/button'
import { useCurrentUser } from '@/features/auth/api'
import { useBusinesses } from '@/features/organizations/api'
import { roleLabels } from '@/features/organizations/labels'

export function HomePage() {
  const { data: user } = useCurrentUser()
  const businesses = useBusinesses()
  return (
    <>
      <h1 className="text-2xl font-semibold">Welcome, {user?.displayName}</h1>
      <h2 className="mt-8 mb-3 text-lg font-semibold">Your businesses</h2>
      {!businesses.data ? (
        <QueryStatus error={businesses.error} onRetry={() => businesses.refetch()} />
      ) : businesses.data.length === 0 ? (
        <p className="text-muted-foreground">
          You have none yet. Add one, or ask an Owner to add you with the email {user?.email}.
        </p>
      ) : (
        <ul className="divide-y rounded-lg border">
          {businesses.data.map((business) => (
            <li key={business.id}>
              <Link
                to={`/businesses/${business.id}`}
                className="flex justify-between gap-4 px-4 py-3 hover:bg-muted"
              >
                <span className="min-w-0 truncate font-medium">{business.legalName}</span>
                <span className="text-sm text-muted-foreground">{roleLabels[business.role]}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      <Link to="/businesses/new" className={buttonVariants({ size: 'lg', className: 'mt-6' })}>
        Add a business
      </Link>
    </>
  )
}
