import { useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, type Schemas } from '@/lib/api'

export type TaxRate = Schemas['TaxRateResponse']
export type TaxTreatment = TaxRate['treatment']

const path = (businessId: string) => `${businessPath(businessId)}/tax-rates`

export const useTaxRates = (businessId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'tax-rates'],
    queryFn: () => apiGet<TaxRate[]>(path(businessId)),
  })

export const useCreateTaxRate = (businessId: string) =>
  useChange((details: Schemas['TaxRateDetails']) => apiPost<TaxRate>(path(businessId), details))

export const useRetireTaxRate = (businessId: string) =>
  useChange((id: string) => apiPost<TaxRate>(`${path(businessId)}/${id}/retire`))
