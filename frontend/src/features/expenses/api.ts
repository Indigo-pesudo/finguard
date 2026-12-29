import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { businessKey, businessPath, useChange } from '@/features/organizations/api'
import { apiGet, apiPost, apiPut, type Schemas } from '@/lib/api'

export type Expense = Schemas['ExpenseResponse']
export type ExpenseDetails = Schemas['ExpenseDetails']
export type Category = Schemas['CategoryResponse']
export type RecurringExpense = Schemas['RecurringExpenseResponse']
export type RecurringDetails = Schemas['RecurringExpenseDetails']
export type RecurringLink = Schemas['RecurringLink']
export type CategoryBudget = Schemas['CategoryBudget']
export type Correction = 'reopen' | 'void'

const expensesPath = (businessId: string) => `${businessPath(businessId)}/expenses`
const expensePath = (businessId: string, id: string) => `${expensesPath(businessId)}/${encodeURIComponent(id)}`
const recurringPath = (businessId: string) => `${businessPath(businessId)}/recurring-expenses`
const oneRecurringPath = (businessId: string, id: string) => `${recurringPath(businessId)}/${encodeURIComponent(id)}`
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

/** Null removes the link. This is the only change that a paid expense allows. */
export const useLinkExpense = (businessId: string) =>
  useChange(({ id, version, recurring }: { id: string; version: number; recurring: RecurringLink | null }) =>
    apiPut<Expense>(`${expensePath(businessId, id)}/recurring?version=${version}`, { recurring }),
  )

export const useRecurringExpenses = (businessId: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'recurring-expenses'],
    queryFn: () => apiGet<RecurringExpense[]>(recurringPath(businessId)),
  })

export const useRecurringExpense = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'recurring-expense', id],
    queryFn: () => apiGet<RecurringExpense>(oneRecurringPath(businessId, id)),
  })

export const useRecurringBills = (businessId: string, id: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'recurring-expense', id, 'bills'],
    queryFn: () => apiGet<Schemas['RecurringBills']>(`${oneRecurringPath(businessId, id)}/expenses`),
  })

export const useCreateRecurringExpense = (businessId: string) =>
  useChange((details: RecurringDetails) => apiPost<RecurringExpense>(recurringPath(businessId), details))

export const useUpdateRecurringExpense = (businessId: string, id: string) =>
  useChange(({ version, details }: { version: number; details: RecurringDetails }) =>
    apiPut<RecurringExpense>(`${oneRecurringPath(businessId, id)}?version=${version}`, details),
  )

/** `month` is its first day. */
export const useBudgets = (businessId: string, month: string) =>
  useQuery({
    queryKey: [...businessKey(businessId), 'budgets', month],
    queryFn: () => apiGet<Schemas['BudgetMonth']>(`${businessPath(businessId)}/budgets?month=${month}`),
  })

export const useSetBudget = (businessId: string) =>
  useChange(({ categoryId, request }: { categoryId: string; request: Schemas['BudgetRequest'] }) =>
    apiPut<Schemas['BudgetMonth']>(`${businessPath(businessId)}/budgets/${categoryId}`, request),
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
