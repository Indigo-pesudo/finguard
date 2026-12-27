import { FormField, SelectField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useAddMember, useChangeRole, useMembers, useRemoveMember, type Role } from '@/features/organizations/api'
import { roleLabels } from '@/features/organizations/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formErrors } from '@/lib/formErrors'

const roleOptions = Object.entries(roleLabels).map(([value, label]) => (
  <option key={value} value={value}>
    {label}
  </option>
))

export function MembersPage() {
  const business = useCurrentBusiness()
  const members = useMembers(business.id)
  const changeRole = useChangeRole(business.id)
  const remove = useRemoveMember(business.id)
  const isOwner = business.role === 'OWNER'
  const busy = changeRole.isPending || remove.isPending
  const error = changeRole.error ?? remove.error
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Members</h1>
      {error && (
        <p role="alert" className="mb-4 text-sm text-destructive">
          {error.message}
        </p>
      )}
      {!members.data ? (
        <QueryStatus error={members.error} onRetry={() => members.refetch()} />
      ) : (
        <ul className="divide-y rounded-lg border">
          {members.data.map((member) => (
            <li key={member.userId} className="flex flex-wrap items-center gap-3 px-4 py-3 text-sm">
              <div className="min-w-0 flex-1">
                <div className="truncate font-medium">{member.displayName}</div>
                <div className="truncate text-muted-foreground">{member.email}</div>
              </div>
              {isOwner ? (
                <>
                  <select
                    aria-label={`Role of ${member.displayName}`}
                    className="h-8 rounded-lg border border-input bg-background px-2"
                    value={member.role}
                    disabled={busy}
                    onChange={(event) => {
                      remove.reset()
                      changeRole.mutate({ userId: member.userId, role: event.target.value as Role })
                    }}
                  >
                    {roleOptions}
                  </select>
                  <Button
                    variant="destructive"
                    aria-label={`Remove ${member.displayName}`}
                    disabled={busy}
                    onClick={() => {
                      if (!window.confirm(`Remove ${member.displayName} from ${business.legalName}?`)) return
                      changeRole.reset()
                      remove.mutate(member.userId)
                    }}
                  >
                    Remove
                  </Button>
                </>
              ) : (
                <span>{roleLabels[member.role]}</span>
              )}
            </li>
          ))}
        </ul>
      )}
      {isOwner && <AddMember businessId={business.id} />}
    </>
  )
}

function AddMember({ businessId }: { businessId: string }) {
  const add = useAddMember(businessId)
  const errors = formErrors(add.error)
  return (
    <section className="mt-10 max-w-sm">
      <h2 className="mb-4 text-lg font-semibold">Add a member</h2>
      <SubmitForm
        submitLabel="Add member"
        pending={add.isPending}
        error={errors.form}
        onSubmit={({ email = '', role }, form) =>
          add.mutate({ email, role: role as Role }, { onSuccess: () => form.reset() })
        }
      >
        <FormField
          label="Email"
          name="email"
          type="email"
          hint="They must already have a FinGuard account."
          error={errors.fields.email}
        />
        <SelectField label="Role" name="role" defaultValue="VIEWER" error={errors.fields.role}>
          {roleOptions}
        </SelectField>
      </SubmitForm>
    </section>
  )
}
