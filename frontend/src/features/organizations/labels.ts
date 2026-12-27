import type { GstStatus, Role } from '@/features/organizations/api'

export const roleLabels: Record<Role, string> = { OWNER: 'Owner', ACCOUNTANT: 'Accountant', VIEWER: 'Viewer' }

export const gstStatusLabels: Record<GstStatus, string> = {
  UNREGISTERED: 'Not registered',
  REGULAR: 'Regular',
  COMPOSITION: 'Composition scheme',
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
}
