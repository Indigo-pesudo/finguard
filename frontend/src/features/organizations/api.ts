import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut } from '@/lib/api'

export type Role = 'OWNER' | 'ACCOUNTANT' | 'VIEWER'
export type GstStatus = 'UNREGISTERED' | 'REGULAR' | 'COMPOSITION'

export type BusinessDetails = {
  legalName: string
  address: string
  stateCode: string
  gstStatus: GstStatus
  gstin: string | null
  invoicePrefix: string
  roundOffEnabled: boolean
}
export type Business = BusinessDetails & { id: string; version: number; role: Role }
export type BusinessSummary = { id: string; legalName: string; role: Role }
export type Member = { userId: string; email: string; displayName: string; role: Role }
export type AuditEvent = {
  id: string
  occurredAt: string
  actorName: string
  action: string
  changes: Record<string, { before: unknown; after: unknown }>
}

// Every key for one business includes its ID, so businesses never share cached data.
const listKey = ['organizations']
const businessKey = (id: string) => ['organizations', id]
const path = (id: string) => `/organizations/${encodeURIComponent(id)}`

export const useBusinesses = () =>
  useQuery({ queryKey: listKey, queryFn: () => apiGet<BusinessSummary[]>('/organizations') })

export const useBusiness = (id: string) =>
  useQuery({ queryKey: [...businessKey(id), 'details'], queryFn: () => apiGet<Business>(path(id)) })

export const useStates = () =>
  useQuery({
    queryKey: ['states'],
    queryFn: () => apiGet<{ code: string; name: string }[]>('/states'),
    staleTime: Infinity,
  })

export const useMembers = (id: string) =>
  useQuery({ queryKey: [...businessKey(id), 'members'], queryFn: () => apiGet<Member[]>(`${path(id)}/members`) })

export const useAuditEvents = (id: string, page: number) =>
  useQuery({
    queryKey: [...businessKey(id), 'audit-events', page],
    queryFn: () => apiGet<{ events: AuditEvent[]; hasMore: boolean }>(`${path(id)}/audit-events?page=${page}`),
    // Keeps the old page visible while the next one loads, but never another business's events.
    placeholderData: (previous, query) => (query?.queryKey[1] === id ? keepPreviousData(previous) : undefined),
  })

/** Runs a change, then reloads everything about businesses, including the list and activity. */
function useChange<Input, Output>(mutationFn: (input: Input) => Promise<Output>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: listKey }),
  })
}

export const useCreateBusiness = () =>
  useChange((details: BusinessDetails) => apiPost<Business>('/organizations', details))

export const useUpdateBusiness = (id: string) =>
  useChange(({ version, details }: { version: number; details: BusinessDetails }) =>
    apiPut<Business>(`${path(id)}?version=${version}`, details),
  )

export const useAddMember = (id: string) =>
  useChange((member: { email: string; role: Role }) => apiPost<Member>(`${path(id)}/members`, member))

export const useChangeRole = (id: string) =>
  useChange(({ userId, role }: { userId: string; role: Role }) =>
    apiPut<Member>(`${path(id)}/members/${userId}`, { role }),
  )

export const useRemoveMember = (id: string) =>
  useChange((userId: string) => apiDelete(`${path(id)}/members/${userId}`))
