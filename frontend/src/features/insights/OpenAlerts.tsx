import { Link } from 'react-router'
import { useAlerts } from '@/features/insights/api'

/** One line on the dashboard. The figures below it matter more, so a problem here stays quiet. */
export function OpenAlerts({ businessId }: { businessId: string }) {
  const { data } = useAlerts(businessId, 'OPEN', 0)
  if (!data) return null
  const text = data.openCount === 1 ? '1 open alert' : `${data.openCount} open alerts`
  return (
    <p className="mt-6 text-sm">
      {data.openCount > 0 ? (
        <Link to={`/businesses/${businessId}/alerts`} className="font-medium underline">
          {text}
        </Link>
      ) : data.lastCheckedAt ? (
        'No open alerts.'
      ) : (
        'Not checked for alerts yet.'
      )}
    </p>
  )
}
