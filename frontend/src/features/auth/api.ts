import { hashKey, useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { ApiError, apiGet, apiPost } from '@/lib/api'

export type User = { id: string; email: string; displayName: string }
export type Credentials = { email: string; password: string }
export type Registration = Credentials & { displayName: string }

export const currentUserKey = ['auth', 'me']

/** `data` is null when nobody is logged in. */
export function useCurrentUser() {
  return useQuery({
    queryKey: currentUserKey,
    queryFn: async () => {
      try {
        return await apiGet<User>('/auth/me')
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) return null
        throw error
      }
    },
    retry: false,
  })
}

/** Changes who is logged in, and drops everything loaded for the previous user. */
export async function switchUser(queryClient: QueryClient, user: User | null) {
  // An answer that is still on its way must not replace the new state.
  await queryClient.cancelQueries()
  // Not queryClient.clear(): visible pages would stay attached to the deleted user query.
  queryClient.setQueryData(currentUserKey, user)
  queryClient.removeQueries({ predicate: (query) => query.queryHash !== hashKey(currentUserKey) })
}

function useStartSession<T>(path: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: T) => apiPost<User>(path, body),
    onSuccess: (user) => switchUser(queryClient, user),
  })
}

export const useLogin = () => useStartSession<Credentials>('/auth/login')
export const useRegister = () => useStartSession<Registration>('/auth/register')

export function useLogout() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: () => apiPost<void>('/auth/logout'),
    onSuccess: async () => {
      // Leaves the current page first. Otherwise the login page would remember it, and the next
      // person to log in here would be sent to the previous user's page.
      await navigate('/')
      await switchUser(queryClient, null)
    },
  })
}
