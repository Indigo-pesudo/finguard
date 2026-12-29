import type { CreditNote } from '@/features/creditNotes/api'
import { treatmentLabels } from '@/features/organizations/labels'
import { formatMoney } from '@/lib/money'

/** The credited lines and totals, as calculated by the backend. */
export function CreditAmounts({ amounts }: { amounts: CreditNote['amounts'] }) {
  const hasTax = amounts.lines.some((line) => line.taxTreatment)
  const totals = [
    ...(Number(amounts.taxableTotal) === 0 ? [] : [['Taxable amount', amounts.taxableTotal]]),
    ...(Number(amounts.exemptTotal) === 0 ? [] : [['Exempt or nil-rated', amounts.exemptTotal]]),
    ...amounts.taxTotals.map((tax) => [tax.taxType, tax.amount]),
    ...(Number(amounts.roundOffAmount) === 0 ? [] : [['Round-off', amounts.roundOffAmount]]),
  ] as [string, string][]
  return (
    <>
      <div className="overflow-x-auto print:overflow-visible">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b text-left text-muted-foreground [&>th]:py-2 [&>th]:pr-4 [&>th]:font-medium">
              <th>Description</th>
              {hasTax && (
                <>
                  <th className="text-right">Before tax</th>
                  <th>Tax</th>
                </>
              )}
              <th className="pr-0! text-right">Total</th>
            </tr>
          </thead>
          <tbody>
            {amounts.lines.map((line) => (
              <tr key={line.lineNumber} className="border-b align-top [&>td]:py-2 [&>td]:pr-4">
                <td className="break-words">
                  {line.description}
                  {line.hsnSac && <div className="text-muted-foreground">HSN/SAC {line.hsnSac}</div>}
                </td>
                {hasTax && (
                  <>
                    <td className="text-right">{formatMoney(line.amount)}</td>
                    <td>
                      {line.taxes.length === 0 && line.taxTreatment && treatmentLabels[line.taxTreatment]}
                      {line.taxes.map((tax) => (
                        <div key={tax.taxType}>
                          {tax.taxType} {tax.percentage}%: {formatMoney(tax.amount)}
                        </div>
                      ))}
                    </td>
                  </>
                )}
                <td className="pr-0! text-right">{formatMoney(line.total)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <dl className="mt-4 ml-auto grid w-fit grid-cols-[auto_auto] gap-x-8 gap-y-1 text-right text-sm">
        {totals.map(([label, amount]) => (
          <div key={label} className="contents">
            <dt className="text-muted-foreground">{label}</dt>
            <dd>{formatMoney(amount)}</dd>
          </div>
        ))}
        <div className="contents text-base font-semibold">
          <dt>Total credit</dt>
          <dd>{formatMoney(amounts.total)}</dd>
        </div>
      </dl>
    </>
  )
}
