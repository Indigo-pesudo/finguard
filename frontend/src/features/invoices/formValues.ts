import { z } from 'zod'
import type { Invoice, InvoiceDetails } from '@/features/invoices/api'
import { todayInIndia } from '@/lib/dates'

/** Finds empty fields before sending. The backend checks everything else, so rules exist only once. */
export const invoiceSchema = (chargesGst: boolean) =>
  z.object({
    customerId: z.string().min(1, 'Choose a customer.'),
    invoiceDate: z.string().min(1, 'Enter the invoice date.'),
    dueDate: z.string().min(1, 'Enter the due date.'),
    placeOfSupply: z.string().min(1, 'Choose the place of supply.'),
    lines: z
      .array(
        z.object({
          description: z.string().trim().min(1, 'Enter a description.'),
          hsnSac: z.string(),
          quantity: z.string().trim().min(1, 'Enter a quantity.'),
          unit: z.string(),
          unitPrice: z.string().trim().min(1, 'Enter a unit price.'),
          discountType: z.enum(['', 'AMOUNT', 'PERCENTAGE']),
          discountValue: z.string(),
          taxRateId: chargesGst ? z.string().min(1, 'Choose a tax rate.') : z.string(),
        }),
      )
      .min(1),
  })

export type InvoiceValues = z.infer<ReturnType<typeof invoiceSchema>>

export const emptyLine: InvoiceValues['lines'][number] = {
  description: '',
  hsnSac: '',
  quantity: '1',
  unit: '',
  unitPrice: '',
  discountType: '',
  discountValue: '',
  taxRateId: '',
}

export function toValues(invoice?: Invoice): InvoiceValues {
  if (!invoice) {
    return { customerId: '', invoiceDate: todayInIndia(), dueDate: '', placeOfSupply: '', lines: [emptyLine] }
  }
  return {
    customerId: invoice.customerId,
    invoiceDate: invoice.invoiceDate,
    dueDate: invoice.dueDate,
    placeOfSupply: invoice.placeOfSupply,
    lines: invoice.lines.map((line) => ({
      description: line.description,
      hsnSac: line.hsnSac ?? '',
      quantity: line.quantity,
      unit: line.unit ?? '',
      unitPrice: line.unitPrice,
      discountType: line.discountType ?? '',
      discountValue: line.discountValue ?? '',
      taxRateId: line.taxRateId ?? '',
    })),
  }
}

export const toDetails = ({ lines, ...header }: InvoiceValues): InvoiceDetails => ({
  ...header,
  lines: lines.map((line) => ({
    ...line,
    hsnSac: line.hsnSac || null,
    unit: line.unit || null,
    discountType: line.discountType || null,
    // Hidden without a discount type, so an old value must not be sent.
    discountValue: line.discountType ? line.discountValue || null : null,
    taxRateId: line.taxRateId || null,
  })),
})
