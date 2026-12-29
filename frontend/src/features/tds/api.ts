import { useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, type Schemas } from '@/lib/api'

export type Tds = Schemas['TdsResponse']
export type TdsDetails = Schemas['TdsDetails']

const invoiceTdsPath = (businessId: string, invoiceId: string) =>
  `${businessPath(businessId)}/invoices/${encodeURIComponent(invoiceId)}/tds-deductions`

export const useInvoiceTds = (businessId: string, invoiceId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'tds', 'invoice', invoiceId],
    queryFn: () => apiGet<Tds[]>(invoiceTdsPath(businessId, invoiceId)),
  })

/** `financialYear` is the year in which it starts. */
export const useTdsYear = (businessId: string, financialYear: number, page: number) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'tds', 'year', financialYear, page],
    queryFn: () =>
      apiGet<Schemas['TdsYear']>(
        `${businessPath(businessId)}/tds-deductions?financialYear=${financialYear}&page=${page}`,
      ),
  })

/** The same key makes the backend answer with the first entry instead of recording a second one. */
export const useRecordTds = (businessId: string, invoiceId: string) =>
  useChange(({ key, details }: { key: string; details: TdsDetails }) =>
    apiPost<Tds>(invoiceTdsPath(businessId, invoiceId), details, { 'Idempotency-Key': key }),
  )

export const useReverseTds = (businessId: string, id: string) =>
  useChange((reason: string) =>
    apiPost<Tds>(`${businessPath(businessId)}/tds-deductions/${encodeURIComponent(id)}/reverse`, { reason }),
  )
