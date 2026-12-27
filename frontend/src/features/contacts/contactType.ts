import type { Contact } from '@/features/contacts/api'

export const contactType = ({ customer, vendor }: Contact) =>
  customer && vendor ? 'Customer and vendor' : customer ? 'Customer' : 'Vendor'
