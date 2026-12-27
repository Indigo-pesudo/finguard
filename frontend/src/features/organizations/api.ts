import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Business = Schemas['OrganizationResponse']
export type BusinessDetails = Schemas['BusinessDetails']
export type BusinessSummary = Schemas['OrganizationSummary']
export type Member = Schemas['MemberResponse']
export type Role = Business['role']
export type GstStatus = Business['gstStatus']

// Every key for one business includes its ID, so businesses never share cached data.
const listKey = ['organizations']
export const businessKey = (id: string) => ['organizations', id]
export const businessPath = (id: string) => `/organizations/${encodeURIComponent(id)}`

export const useBusinesses = () =>
  useQuery({ queryKey: listKey, queryFn: () => apiGet<BusinessSummary[]>('/organizations') })

export const useBusiness = (id: string) =>
  useQuery({ queryKey: [...businessKey(id), 'details'], queryFn: () => apiGet<Business>(businessPath(id)) })

export const useStates = () =>
  useQuery({
    queryKey: ['states'],
    queryFn: () => apiGet<Schemas['State'][]>('/states'),
    staleTime: Infinity,
  })

export const useMembers = (id: string) =>
  useQuery({ queryKey: [...businessKey(id), 'members'], queryFn: () => apiGet<Member[]>(`${businessPath(id)}/members`) })

export const useAuditEvents = (id: string, page: number) =>
  useQuery({
    queryKey: [...businessKey(id), 'audit-events', page],
    queryFn: () => apiGet<Schemas['Page']>(`${businessPath(id)}/audit-events?page=${page}`),
    // Keeps the old page visible while the next one loads, but never another business's events.
    placeholderData: (previous, query) => (query?.queryKey[1] === id ? keepPreviousData(previous) : undefined),
  })

/** Runs a change, then reloads everything about businesses, including the list and activity. */
export function useChange<Input, Output>(mutationFn: (input: Input) => Promise<Output>) {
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
    apiPut<Business>(`${businessPath(id)}?version=${version}`, details),
  )

export const useAddMember = (id: string) =>
  useChange((member: Schemas['AddMemberRequest']) => apiPost<Member>(`${businessPath(id)}/members`, member))

export const useChangeRole = (id: string) =>
  useChange(({ userId, role }: { userId: string; role: Role }) =>
    apiPut<Member>(`${businessPath(id)}/members/${userId}`, { role }),
  )

export const useRemoveMember = (id: string) =>
  useChange((userId: string) => apiDelete(`${businessPath(id)}/members/${userId}`))
