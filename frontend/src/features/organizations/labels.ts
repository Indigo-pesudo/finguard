import type { GstStatus, Role } from '@/features/organizations/api'
import type { Schemas } from '@/lib/api'

type TaxTreatment = Schemas['TaxRateResponse']['treatment']

export const roleLabels: Record<Role, string> = { OWNER: 'Owner', ACCOUNTANT: 'Accountant', VIEWER: 'Viewer' }

export const gstStatusLabels: Record<GstStatus, string> = {
  UNREGISTERED: 'Not registered',
  REGULAR: 'Regular',
  COMPOSITION: 'Composition scheme',
}

export const treatmentLabels: Record<TaxTreatment, string> = {
  TAXABLE: 'Taxable',
  NIL_RATED: 'Nil-rated',
  EXEMPT: 'Exempt',
}

export const actionLabels: Record<string, string> = {
  ORGANIZATION_CREATED: 'Created the business',
  ORGANIZATION_UPDATED: 'Changed the business details',
  MEMBER_ADDED: 'Added a member',
  MEMBER_ROLE_CHANGED: "Changed a member's role",
  MEMBER_REMOVED: 'Removed a member',
  CONTACT_CREATED: 'Added a contact',
  CONTACT_UPDATED: 'Changed a contact',
  CONTACT_ARCHIVED: 'Archived a contact',
  CONTACT_RESTORED: 'Restored a contact',
  TAX_RATE_CREATED: 'Added a tax rate',
  TAX_RATE_RETIRED: 'Retired a tax rate',
  INVOICE_DRAFT_CREATED: 'Created a draft invoice',
  INVOICE_DRAFT_UPDATED: 'Changed a draft invoice',
  INVOICE_DRAFT_DELETED: 'Deleted a draft invoice',
  INVOICE_ISSUED: 'Issued an invoice',
  INVOICE_VOIDED: 'Voided an invoice',
  PAYMENT_RECORDED: 'Recorded a payment',
  PAYMENT_REVERSED: 'Reversed a payment',
  EXPENSE_RECORDED: 'Recorded an expense',
  EXPENSE_UPDATED: 'Changed an expense',
  EXPENSE_PAID: 'Marked an expense as paid',
  EXPENSE_REOPENED: 'Reopened an expense',
  EXPENSE_VOIDED: 'Voided an expense',
  EXPENSE_CATEGORY_CREATED: 'Added an expense category',
  EXPENSE_CATEGORY_ARCHIVED: 'Archived an expense category',
  EXPENSE_CATEGORY_RESTORED: 'Restored an expense category',
  ALERT_DISMISSED: 'Dismissed an alert',
}

export const fieldLabels: Record<string, string> = {
  legalName: 'Legal name',
  address: 'Address',
  stateCode: 'State',
  gstStatus: 'GST status',
  gstin: 'GSTIN',
  invoicePrefix: 'Invoice prefix',
  roundOffEnabled: 'Round-off',
  email: 'Member',
  role: 'Role',
  name: 'Contact',
  customer: 'Customer',
  vendor: 'Vendor',
  taxRate: 'Tax rate',
  treatment: 'Type',
  percentage: 'GST percentage',
  effectiveFrom: 'First day',
  effectiveTo: 'Last day',
  customerName: 'Customer',
  invoiceNumber: 'Invoice number',
  invoiceDate: 'Invoice date',
  dueDate: 'Due date',
  placeOfSupply: 'Place of supply',
  lines: 'Lines',
  roundOffAmount: 'Round-off amount',
  total: 'Total',
  voidReason: 'Reason',
  amount: 'Amount received',
  paidOn: 'Payment date',
  method: 'Method',
  reference: 'Reference',
  paidInvoices: 'Invoices',
  reversalReason: 'Reason',
  description: 'Expense',
  category: 'Category',
  vendorName: 'Vendor',
  expenseAmount: 'Amount',
  expenseDate: 'Expense date',
  alert: 'Alert',
}
