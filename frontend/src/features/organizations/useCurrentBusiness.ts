import { useOutletContext } from 'react-router'
import type { Business } from '@/features/organizations/api'

/** The business in the address. For pages inside BusinessLayout. */
export const useCurrentBusiness = () => useOutletContext<Business>()
