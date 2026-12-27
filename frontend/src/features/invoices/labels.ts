import type { Invoice } from '@/features/invoices/api'

export const statusLabels: Record<Invoice['status'], string> = { DRAFT: 'Draft', ISSUED: 'Issued', VOID: 'Void' }

export const documentTitles: Record<NonNullable<Invoice['issued']>['documentType'], string> = {
  TAX_INVOICE: 'Tax invoice',
  BILL_OF_SUPPLY: 'Bill of supply',
  INVOICE_CUM_BILL_OF_SUPPLY: 'Invoice-cum-bill of supply',
  INVOICE: 'Invoice',
}
