import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiDelete, apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Invoice = Schemas['InvoiceResponse']
export type InvoiceDetails = Schemas['InvoiceDetails']

const invoicesPath = (businessId: string) => `${businessPath(businessId)}/invoices`
const invoicePath = (businessId: string, id: string) => `${invoicesPath(businessId)}/${encodeURIComponent(id)}`

export const useInvoices = (businessId: string, status: string, page: number, customerId = '') =>
  useQuery({
    queryKey: [...businessKey(businessId), 'invoices', status, page, customerId],
    queryFn: () => 
      apiGet<Schemas['InvoicePage']>(
        `${invoicesPath(businessId)}?page=${page}${status && `&status=${status}`}${customerId && `&customerId=${customerId}`}`,
      ),
    placeholderData: (previous, old) => (old?.queryKey[1] === businessId ? keepPreviousData(previous) : undefined),
  })

export const useInvoice = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'invoice', id],
    queryFn: () => apiGet<Invoice>(invoicePath(businessId, id)),
    // Not kept after leaving the page, so an edit always starts from the latest version.
    gcTime: 0,
  })

export const useCreateInvoice = (businessId: string) =>
  useChange((details: InvoiceDetails) => apiPost<Invoice>(invoicesPath(businessId), details))

export const useUpdateInvoice = (businessId: string, id: string) =>
  useChange(({ version, details }: { version: number; details: InvoiceDetails }) =>
    apiPut<Invoice>(`${invoicePath(businessId, id)}?version=${version}`, details),
  )

export const useDeleteInvoice = (businessId: string, id: string) =>
  useChange((version: number) => apiDelete(`${invoicePath(businessId, id)}?version=${version}`))

export const useIssueInvoice = (businessId: string, id: string) =>
  useChange((reviewed: Schemas['IssueRequest']) => apiPost<Invoice>(`${invoicePath(businessId, id)}/issue`, reviewed))

export const useVoidInvoice = (businessId: string, id: string) =>
  useChange((request: Schemas['VoidRequest']) => apiPost<Invoice>(`${invoicePath(businessId, id)}/void`, request))
