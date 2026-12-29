import { useStates } from '@/features/organizations/api'

/** Turns a state code into text such as "Maharashtra (27)". */
export function useStateName() {
  const states = useStates()
  return (code: string) => `${states.data?.find((item) => item.code === code)?.name ?? 'State'} (${code})`
}
