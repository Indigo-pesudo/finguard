import { Link } from 'react-router'
import { FormField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useArchiveCategory, useCategories, useCreateCategory } from '@/features/expenses/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formErrors } from '@/lib/formErrors'

export function CategoriesPage() {
  const business = useCurrentBusiness()
  const categories = useCategories(business.id)
  const archive = useArchiveCategory(business.id)
  const canEdit = business.role !== 'VIEWER'
  return (
    <>
      <Link to={`/businesses/${business.id}/expenses`} className="mb-4 inline-block text-sm underline">
        All expenses
      </Link>
      <h1 className="mb-6 text-2xl font-semibold">Expense categories</h1>
      {archive.error && (
        <p role="alert" className="mb-4 text-sm text-destructive">
          {archive.error.message}
        </p>
      )}
      {!categories.data ? (
        <QueryStatus error={categories.error} onRetry={() => categories.refetch()} />
      ) : (
        <ul className="divide-y rounded-lg border">
          {categories.data.map(({ id, name, archived }) => {
            const action = archived ? 'Restore' : 'Archive'
            return (
              <li key={id} className="flex min-h-13 items-center gap-3 px-4 py-2 text-sm">
                <span className="min-w-0 flex-1 break-words">
                  {name}
                  {archived && <span className="text-muted-foreground"> (archived)</span>}
                </span>
                {canEdit && (
                  <Button
                    variant="outline"
                    aria-label={`${action} ${name}`}
                    disabled={archive.isPending}
                    onClick={() => archive.mutate({ id, action: archived ? 'restore' : 'archive' })}
                  >
                    {action}
                  </Button>
                )}
              </li>
            )
          })}
        </ul>
      )}
      {canEdit && <AddCategory businessId={business.id} />}
    </>
  )
}

function AddCategory({ businessId }: { businessId: string }) {
  const create = useCreateCategory(businessId)
  const errors = formErrors(create.error)
  return (
    <section className="mt-10 max-w-sm">
      <h2 className="mb-1 text-lg font-semibold">Add a category</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        A category cannot be renamed. An archived one stays on its old expenses.
      </p>
      <SubmitForm
        submitLabel="Add category"
        pending={create.isPending}
        error={errors.form}
        onSubmit={(values, form) => create.mutate(values.name ?? '', { onSuccess: () => form.reset() })}
      >
        <FormField label="Name" name="name" maxLength={50} error={errors.fields.name} />
      </SubmitForm>
    </section>
  )
}
