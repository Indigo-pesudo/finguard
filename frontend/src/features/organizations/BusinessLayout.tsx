import { NavLink, Outlet, useNavigate, useParams } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useBusiness, useBusinesses } from '@/features/organizations/api'
import { roleLabels } from '@/features/organizations/labels'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/utils'

/** Loads the business named in the address, and gives it to the page inside. */
export function BusinessLayout() {
  const { businessId = '' } = useParams()
  const business = useBusiness(businessId)
  const businesses = useBusinesses()
  const navigate = useNavigate()

  // Being removed from the business hides data loaded earlier. A network problem does not, because
  // that would throw away unsaved edits.
  const accessLost = business.error instanceof ApiError && [403, 404].includes(business.error.status)
  if (!business.data || accessLost) {
    return <QueryStatus error={business.error} onRetry={() => business.refetch()} />
  }

  const tabs = [
    { to: '.', label: 'Dashboard' },
    { to: 'invoices', label: 'Invoices' },
    { to: 'payments', label: 'Payments' },
    { to: 'expenses', label: 'Expenses' },
    { to: 'cash-balance', label: 'Cash balance' },
    { to: 'alerts', label: 'Alerts' },
    { to: 'contacts', label: 'Contacts' },
    { to: 'tax-rates', label: 'Tax rates' },
    { to: 'members', label: 'Members' },
    { to: 'details', label: 'Details' },
    ...(business.data.role === 'OWNER' ? [{ to: 'activity', label: 'Activity' }] : []),
  ]
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-4 print:hidden">
        <select
          aria-label="Business"
          className="h-9 max-w-full rounded-lg border border-input bg-background px-3 font-medium"
          value={businessId}
          onChange={(event) => navigate(`/businesses/${event.target.value}`)}
        >
          {(businesses.data ?? [business.data]).map((item) => (
            <option key={item.id} value={item.id}>
              {item.legalName}
            </option>
          ))}
        </select>
        <span className="text-sm text-muted-foreground">You are: {roleLabels[business.data.role]}</span>
      </div>
      <nav className="my-6 flex flex-wrap gap-x-4 gap-y-2 border-b text-sm print:hidden">
        {tabs.map((tab) => (
          <NavLink
            key={tab.to}
            to={tab.to}
            end={tab.to === '.'}
            className={({ isActive }) =>
              cn('-mb-px border-b-2 border-transparent pb-2', isActive && 'border-foreground font-medium')
            }
          >
            {tab.label}
          </NavLink>
        ))}
      </nav>
      {/* The key resets forms and page numbers when switching business. */}
      <Outlet key={businessId} context={business.data} />
    </>
  )
}
