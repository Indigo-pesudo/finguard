import { useMutation, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, type Schemas } from '@/lib/api'

export type CreditNote = Schemas['CreditNoteResponse']
export type CreditNoteDetails = Schemas['CreditNoteDetails']
export type CreditPreview = Schemas['CreditPreview']

const invoicePath = (businessId: string, invoiceId: string) =>
  `${businessPath(businessId)}/invoices/${encodeURIComponent(invoiceId)}`
const creditNotePath = (businessId: string, id: string) =>
  `${businessPath(businessId)}/credit-notes/${encodeURIComponent(id)}`

export const useCreditNotes = (businessId: string, invoiceId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'creditNotes', invoiceId],
    queryFn: () => apiGet<CreditNote[]>(`${invoicePath(businessId, invoiceId)}/credit-notes`),
  })

/** What is left to credit on an invoice. */
export const useCreditable = (businessId: string, invoiceId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'creditable', invoiceId],
    queryFn: () => apiGet<Schemas['CreditableInvoice']>(`${invoicePath(businessId, invoiceId)}/creditable`),
    // Not kept, so the form always starts from what is left now.
    gcTime: 0,
  })

export const useCreditNote = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'creditNote', id],
    queryFn: () => apiGet<CreditNote>(creditNotePath(businessId, id)),
  })

/** Saves nothing, so nothing has to be loaded again. */
export const usePreviewCredit = (businessId: string, invoiceId: string) =>
  useMutation({
    mutationFn: (details: CreditNoteDetails) =>
      apiPost<CreditPreview>(`${invoicePath(businessId, invoiceId)}/credit-notes/preview`, details),
  })

/** The same key makes the backend answer with the first credit note instead of issuing a second one. */
export const useIssueCredit = (businessId: string, invoiceId: string) =>
  useChange(({ key, details }: { key: string; details: CreditNoteDetails }) =>
    apiPost<CreditNote>(`${invoicePath(businessId, invoiceId)}/credit-notes`, details, { 'Idempotency-Key': key }),
  )

export const useVoidCredit = (businessId: string, id: string) =>
  useChange((reason: string) => apiPost<CreditNote>(`${creditNotePath(businessId, id)}/void`, { reason }))
