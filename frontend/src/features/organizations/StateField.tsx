import { SelectField } from '@/components/FormField'
import { useStates } from '@/features/organizations/api'

/** Choose an Indian state. The form value is `stateCode`. */
export function StateField({ defaultValue = '', error }: { defaultValue?: string; error?: string }) {
  const states = useStates()
  return (
    <SelectField
      // The options arrive later. A new key makes the saved state selected once they do.
      key={states.data ? 'loaded' : 'loading'}
      label="State"
      name="stateCode"
      defaultValue={defaultValue}
      error={error ?? states.error?.message}
    >
      <option value="" disabled>
        {states.data ? 'Choose a state' : 'Loading…'}
      </option>
      {states.data?.map((state) => (
        <option key={state.code} value={state.code}>
          {state.name}
        </option>
      ))}
    </SelectField>
  )
}
