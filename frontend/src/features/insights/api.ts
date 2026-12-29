import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Alert = Schemas['AlertResponse']
export type AlertStatus = Alert['status']
export type AlertLimits = Schemas['AlertLimits']
export type Forecast = Schemas['ForecastResponse']
export type SavedLimits = Schemas['LimitsResponse']

const alertsPath = (businessId: string) => `${businessPath(businessId)}/alerts`

export const useAlerts = (businessId: string, status: AlertStatus, page: number) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'alerts', status, page],
    queryFn: () => apiGet<Schemas['AlertPage']>(`${alertsPath(businessId)}?status=${status}&page=${page}`),
    // Never another business's alerts, and never open alerts under the title "Dismissed".
    placeholderData: (previous, old) =>
      old?.queryKey[1] === businessId && old.queryKey[3] === status ? keepPreviousData(previous) : undefined,
  })

export const useCheckAlerts = (businessId: string) =>
  useChange(() => apiPost<Schemas['CheckResult']>(`${alertsPath(businessId)}/check`))

export const useDismissAlert = (businessId: string) =>
  useChange((id: string) => apiPost<Alert>(`${alertsPath(businessId)}/${encodeURIComponent(id)}/dismiss`))

export const useForecast = (businessId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'forecast'],
    queryFn: () => apiGet<Forecast>(`${businessPath(businessId)}/forecast`),
  })

export const useCashBalances = (businessId: string, page: number) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'cash-balances', page],
    queryFn: () => apiGet<Schemas['CashBalancePage']>(`${businessPath(businessId)}/cash-balances?page=${page}`),
    // Never another business's balances.
    placeholderData: (previous, old) => (old?.queryKey[1] === businessId ? keepPreviousData(previous) : undefined),
  })

export const useEnterCashBalance = (businessId: string) =>
  useChange((balance: Schemas['CashBalanceRequest']) =>
    apiPost<Schemas['CashBalanceResponse']>(`${businessPath(businessId)}/cash-balances`, balance),
  )

export const useAlertLimits = (businessId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'alert-limits'],
    queryFn: () => apiGet<SavedLimits>(`${alertsPath(businessId)}/limits`),
  })

export const useUpdateAlertLimits = (businessId: string) =>
  useChange(({ version, limits }: { version: number; limits: AlertLimits }) =>
    apiPut<SavedLimits>(`${alertsPath(businessId)}/limits?version=${version}`, limits),
  )
