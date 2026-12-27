import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'
import { switchUser } from '@/features/auth/api'
import { ApiError } from '@/lib/api'

export function createQueryClient() {
  // When a session has expired, any answer can say so. The login page then appears.
  const onError = (error: Error) => {
    if (error instanceof ApiError && error.code === 'NOT_LOGGED_IN') void switchUser(queryClient, null)
  }
  const queryClient: QueryClient = new QueryClient({
    queryCache: new QueryCache({ onError }),
    mutationCache: new MutationCache({ onError }),
    defaultOptions: {
      queries: {
        // Trying again helps when the server is unreachable, but not when it has refused.
        retry: (failures, error) =>
          failures < 2 && !(error instanceof ApiError && error.status >= 400 && error.status < 500),
      },
    },
  })
  return queryClient
}
