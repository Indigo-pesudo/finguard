import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Contact = Schemas['ContactResponse']
export type ContactDetails = Schemas['ContactDetails']
export type ContactFilter = { search: string; type: string; archived: boolean; page: number }

const contactsPath = (businessId: string) => `${businessPath(businessId)}/contacts`
const contactPath = (businessId: string, id: string) => `${contactsPath(businessId)}/${encodeURIComponent(id)}`

export function useContacts(businessId: string, { search, type, archived, page }: ContactFilter) {
  const query = new URLSearchParams({ search, archived: String(archived), page: String(page) })
  if (type) query.set('type', type)
  return useQuery({
    queryKey: [...businessKey(businessId), 'contacts', query.toString()],
    queryFn: () => apiGet<Schemas['ContactPage']>(`${contactsPath(businessId)}?${query}`),
    // Keeps the old list visible while the next one loads, but never another business's contacts.
    placeholderData: (previous, old) => (old?.queryKey[1] === businessId ? keepPreviousData(previous) : undefined),
  })
}

export const useContact = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'contact', id],
    queryFn: () => apiGet<Contact>(contactPath(businessId, id)),
    // Not kept after leaving the page, so an edit always starts from the latest version.
    gcTime: 0,
  })

export const useCreateContact = (businessId: string) =>
  useChange((details: ContactDetails) => apiPost<Contact>(contactsPath(businessId), details))

export const useUpdateContact = (businessId: string, id: string) =>
  useChange(({ version, details }: { version: number; details: ContactDetails }) =>
    apiPut<Contact>(`${contactPath(businessId, id)}?version=${version}`, details),
  )

export const useArchiveContact = (businessId: string, id: string) =>
  useChange((action: 'archive' | 'restore') => apiPost<Contact>(`${contactPath(businessId, id)}/${action}`))
