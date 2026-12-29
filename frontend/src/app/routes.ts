import type { RouteObject } from 'react-router'
import { HomePage } from '@/app/HomePage'
import { Layout } from '@/app/Layout'
import { NotFoundPage } from '@/app/NotFoundPage'
import { GuestsOnly, RequireLogin } from '@/features/auth/guards'
import { LoginPage } from '@/features/auth/LoginPage'
import { RegisterPage } from '@/features/auth/RegisterPage'
import { ContactPage } from '@/features/contacts/ContactPage'
import { ContactsPage } from '@/features/contacts/ContactsPage'
import { NewContactPage } from '@/features/contacts/NewContactPage'
import { CreditNotePage } from '@/features/creditNotes/CreditNotePage'
import { NewCreditNotePage } from '@/features/creditNotes/NewCreditNotePage'
import { BudgetsPage } from '@/features/expenses/BudgetsPage'
import { CategoriesPage } from '@/features/expenses/CategoriesPage'
import { ExpensePage } from '@/features/expenses/ExpensePage'
import { ExpensesPage } from '@/features/expenses/ExpensesPage'
import { NewExpensePage } from '@/features/expenses/NewExpensePage'
import { NewRecurringPage } from '@/features/expenses/NewRecurringPage'
import { RecurringListPage } from '@/features/expenses/RecurringListPage'
import { RecurringPage } from '@/features/expenses/RecurringPage'
import { ContactImportPage, ExpenseImportPage } from '@/features/imports/ImportPage'
import { AlertLimitsPage } from '@/features/insights/AlertLimitsPage'
import { AlertsPage } from '@/features/insights/AlertsPage'
import { CashBalancePage } from '@/features/insights/CashBalancePage'
import { ForecastPage } from '@/features/insights/ForecastPage'
import { InvoicePage } from '@/features/invoices/InvoicePage'
import { InvoicesPage } from '@/features/invoices/InvoicesPage'
import { NewInvoicePage } from '@/features/invoices/NewInvoicePage'
import { ActivityPage } from '@/features/organizations/ActivityPage'
import { BusinessLayout } from '@/features/organizations/BusinessLayout'
import { DetailsPage } from '@/features/organizations/DetailsPage'
import { MembersPage } from '@/features/organizations/MembersPage'
import { NewBusinessPage } from '@/features/organizations/NewBusinessPage'
import { NewPaymentPage } from '@/features/payments/NewPaymentPage'
import { PaymentPage } from '@/features/payments/PaymentPage'
import { PaymentsPage } from '@/features/payments/PaymentsPage'
import { DashboardPage } from '@/features/reports/DashboardPage'
import { NewTdsPage } from '@/features/tds/NewTdsPage'
import { TdsPage } from '@/features/tds/TdsPage'
import { TaxRatesPage } from '@/features/taxRates/TaxRatesPage'

export const routes: RouteObject[] = [
  {
    path: '/',
    Component: Layout,
    children: [
      {
        Component: RequireLogin,
        children: [
          { index: true, Component: HomePage },
          { path: 'businesses/new', Component: NewBusinessPage },
          {
            path: 'businesses/:businessId',
            Component: BusinessLayout,
            children: [
              { index: true, Component: DashboardPage },
              { path: 'details', Component: DetailsPage },
              { path: 'contacts', Component: ContactsPage },
              { path: 'contacts/new', Component: NewContactPage },
              { path: 'contacts/import', Component: ContactImportPage },
              { path: 'contacts/:contactId', Component: ContactPage },
              { path: 'invoices', Component: InvoicesPage },
              { path: 'invoices/new', Component: NewInvoicePage },
              { path: 'invoices/:invoiceId', Component: InvoicePage },
              { path: 'invoices/:invoiceId/credit', Component: NewCreditNotePage },
              { path: 'invoices/:invoiceId/tds', Component: NewTdsPage },
              { path: 'credit-notes/:creditNoteId', Component: CreditNotePage },
              { path: 'payments', Component: PaymentsPage },
              { path: 'payments/new', Component: NewPaymentPage },
              { path: 'payments/tds', Component: TdsPage },
              { path: 'payments/:paymentId', Component: PaymentPage },
              { path: 'expenses', Component: ExpensesPage },
              { path: 'expenses/new', Component: NewExpensePage },
              { path: 'expenses/budgets', Component: BudgetsPage },
              { path: 'expenses/categories', Component: CategoriesPage },
              { path: 'expenses/import', Component: ExpenseImportPage },
              { path: 'expenses/recurring', Component: RecurringListPage },
              { path: 'expenses/recurring/new', Component: NewRecurringPage },
              { path: 'expenses/recurring/:recurringId', Component: RecurringPage },
              { path: 'expenses/:expenseId', Component: ExpensePage },
              { path: 'forecast', Component: ForecastPage },
              { path: 'forecast/balance', Component: CashBalancePage },
              { path: 'alerts', Component: AlertsPage },
              { path: 'alerts/limits', Component: AlertLimitsPage },
              { path: 'tax-rates', Component: TaxRatesPage },
              { path: 'members', Component: MembersPage },
              { path: 'activity', Component: ActivityPage },
            ],
          },
        ],
      },
      {
        Component: GuestsOnly,
        children: [
          { path: 'login', Component: LoginPage },
          { path: 'register', Component: RegisterPage },
        ],
      },
      { path: '*', Component: NotFoundPage },
    ],
  },
]
