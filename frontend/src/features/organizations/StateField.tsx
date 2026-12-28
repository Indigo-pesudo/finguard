import type { ComponentProps } from 'react'
import { SelectField } from '@/components/FormField'
import { useStates } from '@/features/organizations/api'

/** Choose an Indian state or union territory by its GST code. Pass `value` or `defaultValue`. */
export function StateField({
  label = 'State',
  name = 'stateCode',
  error,
  defaultValue,
  ...select
}: Partial<ComponentProps<typeof SelectField>>) {
  const states = useStates()
  return (
    <SelectField
      // The options arrive later. A new key makes the saved state selected once they do.
      key={states.data ? 'loaded' : 'loading'}
      label={label}
      name={name}
      defaultValue={select.value === undefined ? (defaultValue ?? '') : undefined}
      error={error ?? states.error?.message}
      {...select}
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
