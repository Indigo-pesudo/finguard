import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Expense = Schemas['ExpenseResponse']
export type ExpenseDetails = Schemas['ExpenseDetails']
export type Category = Schemas['CategoryResponse']
export type Correction = 'reopen' | 'void'

const expensesPath = (businessId: string) => `${businessPath(businessId)}/expenses`
const expensePath = (businessId: string, id: string) => `${expensesPath(businessId)}/${encodeURIComponent(id)}`
const categoriesPath = (businessId: string) => `${businessPath(businessId)}/expense-categories`

export const useExpenses = (businessId: string, status: string, page: number) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'expenses', status, page],
    queryFn: () =>
      apiGet<Schemas['ExpensePage']>(`${expensesPath(businessId)}?page=${page}${status && `&status=${status}`}`),
    // Never another business's expenses.
    placeholderData: (previous, old) => (old?.queryKey[1] === businessId ? keepPreviousData(previous) : undefined),
  })

export const useExpense = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'expense', id],
    queryFn: () => apiGet<Expense>(expensePath(businessId, id)),
  })

/** The same key makes the backend answer with the first expense instead of recording a second one. */
export const useRecordExpense = (businessId: string) =>
  useChange(({ key, details }: { key: string; details: ExpenseDetails }) =>
    apiPost<Expense>(expensesPath(businessId), details, { 'Idempotency-Key': key }),
  )

export const useUpdateExpense = (businessId: string, id: string) =>
  useChange(({ version, details }: { version: number; details: ExpenseDetails }) =>
    apiPut<Expense>(`${expensePath(businessId, id)}?version=${version}`, details),
  )

export const useMarkPaid = (businessId: string, id: string) =>
  useChange((request: Schemas['MarkPaidRequest']) =>
    apiPost<Expense>(`${expensePath(businessId, id)}/mark-paid`, request),
  )

export const useCorrectExpense = (businessId: string, id: string, action: Correction) =>
  useChange((request: Schemas['CorrectionRequest']) =>
    apiPost<Expense>(`${expensePath(businessId, id)}/${action}`, request),
  )

/** Archived categories come last. */
export const useCategories = (businessId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'expense-categories'],
    queryFn: () => apiGet<Category[]>(categoriesPath(businessId)),
  })

export const useCreateCategory = (businessId: string) =>
  useChange((name: string) => apiPost<Category>(categoriesPath(businessId), { name }))

export const useArchiveCategory = (businessId: string) =>
  useChange(({ id, action }: { id: string; action: 'archive' | 'restore' }) =>
    apiPost<Category>(`${categoriesPath(businessId)}/${id}/${action}`),
  )
