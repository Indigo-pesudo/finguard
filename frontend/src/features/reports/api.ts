import { useQuery } from '@tanstack/react-query'
import { businessKey, businessPath } from '@/features/organizations/api'
import { apiGet, type Schemas } from '@/lib/api'
import type { Period } from '@/lib/periods'

export type AgingAmounts = Schemas['AgingAmounts']

/** Nothing stays visible while another period loads, because the old figures would look like the new ones. */
function useReport<T>(businessId: string, path: string) {
  return useQuery({
    queryKey: [...businessKey(businessId), 'reports', path],
    queryFn: () => apiGet<T>(`${businessPath(businessId)}/reports/${path}`),
  })
}

const query = ({ from, to }: Period) => `?from=${from}&to=${to}`

export const useSummary = (businessId: string, period: Period) =>
  useReport<Schemas['SummaryReport']>(businessId, `summary${query(period)}`)

export const useAging = (businessId: string) =>
  useReport<Schemas['AgingReport']>(businessId, 'receivables-aging')

export const useSpending = (businessId: string, period: Period) =>
  useReport<Schemas['SpendingReport']>(businessId, `spending${query(period)}`)

export const useCorrections = (businessId: string, period: Period, page: number) =>
  useReport<Schemas['CorrectionPage']>(businessId, `corrections${query(period)}&page=${page}`)
