import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, type Schemas } from '@/lib/api'

export type Payment = Schemas['PaymentResponse']
export type PaymentDetails = Schemas['PaymentDetails']

/** The values of PaidFields. */
export const paidValues = (values: Record<string, string | undefined>) => ({
  paidOn: values.paidOn ?? '',
  method: values.method as PaymentDetails['method'],
  reference: values.reference || null,
})

const paymentsPath = (businessId: string) => `${businessPath(businessId)}/payments`
const paymentPath = (businessId: string, id: string) => `${paymentsPath(businessId)}/${encodeURIComponent(id)}`

/** All payments, or only those for one invoice. */
export const usePayments = (businessId: string, page: number, invoiceId?: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'payments', invoiceId, page],
    queryFn: () =>
      apiGet<Schemas['PaymentPage']>(
        `${paymentsPath(businessId)}?page=${page}${invoiceId ? `&invoiceId=${invoiceId}` : ''}`,
      ),
    placeholderData: (previous, old) =>
      old?.queryKey[1] === businessId && old.queryKey[3] === invoiceId ? keepPreviousData(previous) : undefined,
  })

export const usePayment = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'payment', id],
    queryFn: () => apiGet<Payment>(paymentPath(businessId, id)),
  })

/** The same key makes the backend answer with the first payment instead of recording a second one. */
export const useRecordPayment = (businessId: string) =>
  useChange(({ key, details }: { key: string; details: PaymentDetails }) =>
    apiPost<Payment>(paymentsPath(businessId), details, { 'Idempotency-Key': key }),
  )

export const useReversePayment = (businessId: string, id: string) =>
  useChange((reason: string) => apiPost<Payment>(`${paymentPath(businessId, id)}/reverse`, { reason }))
