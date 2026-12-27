import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { todayInIndia } from '@/lib/dates'
import { periodLabels, periodOf, type Period, type PeriodName } from '@/lib/periods'

/** Offers common periods, or any two dates. */
export function PeriodPicker({ value, onChange }: { value: Period; onChange: (period: Period) => void }) {
  const [name, setName] = useState<PeriodName | 'CUSTOM'>('THIS_MONTH')
  return (
    <div className="flex flex-wrap items-start gap-4">
      <SelectField
        label="Period"
        value={name}
        onChange={(event) => {
          const chosen = event.target.value as PeriodName | 'CUSTOM'
          setName(chosen)
          // Custom dates start from the period shown until now.
          if (chosen !== 'CUSTOM') onChange(periodOf(chosen, todayInIndia()))
        }}
      >
        {Object.entries(periodLabels).map(([key, label]) => (
          <option key={key} value={key}>
            {label}
          </option>
        ))}
        <option value="CUSTOM">Other dates</option>
      </SelectField>
      {name === 'CUSTOM' &&
        (['from', 'to'] as const).map((end) => (
          <FormField
            key={end}
            label={end === 'from' ? 'First day' : 'Last day'}
            type="date"
            defaultValue={value[end]}
            // A date is empty while it is being typed.
            onChange={(event) => event.target.value && onChange({ ...value, [end]: event.target.value })}
          />
        ))}
    </div>
  )
}
