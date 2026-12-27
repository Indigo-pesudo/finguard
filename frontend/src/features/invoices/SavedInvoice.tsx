import type { Invoice } from '@/features/invoices/api'
import { useStates } from '@/features/organizations/api'
import { treatmentLabels } from '@/features/organizations/labels'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

/** The invoice as calculated by the backend. */
export function SavedInvoice({ invoice }: { invoice: Invoice }) {
  const states = useStates()
  const place = states.data?.find((state) => state.code === invoice.placeOfSupply)?.name ?? invoice.placeOfSupply
  const totals = [
    ['Amount', invoice.grossTotal],
    ...(Number(invoice.discountTotal) === 0 ? [] : [['Discount', `-${invoice.discountTotal}`]]),
    ...(invoice.supplyType ? [['Taxable amount', invoice.taxableTotal]] : []),
    ...invoice.taxTotals.map((tax) => [tax.taxType, tax.amount]),
    ...(Number(invoice.roundOffAmount) === 0 ? [] : [['Round-off', invoice.roundOffAmount]]),
  ] as [string, string][]
  return (
    <>
      <p className="mb-4 text-sm text-muted-foreground">
        {invoice.customerName} · {formatDate(invoice.invoiceDate)}, due {formatDate(invoice.dueDate)} · Place of supply:{' '}
        {place}
      </p>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b text-left text-muted-foreground [&>th]:py-2 [&>th]:pr-4 [&>th]:font-medium">
              <th>Description</th>
              <th className="text-right">Quantity</th>
              <th className="text-right">Unit price</th>
              <th className="text-right">Discount</th>
              {invoice.supplyType && <th>Tax</th>}
              <th className="pr-0! text-right">Total</th>
            </tr>
          </thead>
          <tbody>
            {invoice.lines.map((line, index) => (
              <tr key={index} className="border-b align-top [&>td]:py-2 [&>td]:pr-4">
                <td className="break-words">
                  {line.description}
                  {line.hsnSac && <div className="text-muted-foreground">HSN/SAC {line.hsnSac}</div>}
                </td>
                <td className="text-right">
                  {line.quantity} {line.unit}
                </td>
                <td className="text-right">{formatMoney(line.unitPrice)}</td>
                <td className="text-right">{line.discountType ? formatMoney(line.discountAmount) : '–'}</td>
                {invoice.supplyType && (
                  <td>
                    {line.taxes.length === 0 && line.taxTreatment && treatmentLabels[line.taxTreatment]}
                    {line.taxes.map((tax) => (
                      <div key={tax.taxType}>
                        {tax.taxType} {tax.percentage}%: {formatMoney(tax.amount)}
                      </div>
                    ))}
                  </td>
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
          <dt>Total</dt>
          <dd>{formatMoney(invoice.total)}</dd>
        </div>
      </dl>
      <p className="mt-6 text-sm text-muted-foreground">
        FinGuard helps with GST calculations. It does not guarantee that an invoice meets legal requirements.
      </p>
    </>
  )
}
