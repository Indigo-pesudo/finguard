import type { Schemas } from '@/lib/api'

export const methodLabels: Record<Schemas['PaymentDetails']['method'], string> = {
  UPI: 'UPI',
  BANK_TRANSFER: 'Bank transfer',
  CASH: 'Cash',
  CHEQUE: 'Cheque',
  CARD: 'Card',
  OTHER: 'Other',
}
