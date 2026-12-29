import type { Invoice } from '@/features/invoices/api'

type Balance = NonNullable<Invoice['balance']>

export const statusLabels: Record<Invoice['status'], string> = { DRAFT: 'Draft', ISSUED: 'Issued', VOID: 'Void' }

export const documentTitles: Record<NonNullable<Invoice['issued']>['documentType'], string> = {
  TAX_INVOICE: 'Tax invoice',
  BILL_OF_SUPPLY: 'Bill of supply',
  INVOICE_CUM_BILL_OF_SUPPLY: 'Invoice-cum-bill of supply',
  INVOICE: 'Invoice',
}

export const filterLabels = {
  DRAFT: 'Draft',
  ISSUED: 'Issued',
  OUTSTANDING: 'Still owed',
  OVERDUE: 'Overdue',
  UNPAID: 'Unpaid',
  PARTLY_PAID: 'Partly paid',
  PAID: 'Paid',
  CREDITED: 'Credited',
  VOID: 'Void',
}

/** Such as "Partly paid, overdue". */
export const balanceLabel = ({ status, overdue }: Balance) => filterLabels[status] + (overdue ? ', overdue' : '')
