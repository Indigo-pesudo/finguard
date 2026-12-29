import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import {
  importPath,
  useCheckImport,
  useRunImport,
  type ImportCheck,
  type ImportKind,
  type ImportRow,
} from '@/features/imports/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { download, toCsv } from '@/lib/csv'
import { formatDate } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

const MAX_BYTES = 1024 * 1024

export const ContactImportPage = () => (
  <ImportPage kind="contacts" one="contact">
    <li>
      <b>Name</b>, <b>Type</b> (Customer, Vendor or Both) and <b>State</b> (its name or GST code) are needed.
    </li>
    <li>
      <b>GSTIN</b> and <b>Address</b> can be empty.
    </li>
  </ImportPage>
)

export const ExpenseImportPage = () => (
  <ImportPage kind="expenses" one="expense">
    <li>
      <b>Expense date</b>, <b>Category</b>, <b>Description</b> and <b>Amount</b> (including GST, without commas) are
      needed.
    </li>
    <li>
      <b>Vendor</b> can be empty. Otherwise it must be one of your vendors, so import contacts first.
    </li>
    <li>
      <b>Due date</b> can be empty, and is then the expense date.
    </li>
    <li>
      For a paid expense, fill in <b>Paid on</b> and <b>Paid by</b> (Cash, UPI, Bank transfer, Cheque, Card or Other).{' '}
      <b>Reference</b> can be empty.
    </li>
    <li>Write dates as 2026-12-31 or 31/12/2026, with the day before the month.</li>
    <li>Imported expenses can raise alerts, for example about possible duplicates.</li>
  </ImportPage>
)

type Props = { kind: ImportKind; one: string; children: ReactNode }
/** The key belongs to one check, so sending the same import twice saves it once. */
type Checked = { file: File; key: string; result: ImportCheck }

function ImportPage({ kind, one, children }: Props) {
  const business = useCurrentBusiness()
  const check = useCheckImport(business.id, kind)
  const run = useRunImport(business.id, kind)
  const [checked, setChecked] = useState<Checked | null>(null)
  const [fileProblem, setFileProblem] = useState<string>()
  const { form, fields } = formErrors(check.error)

  async function choose(chosen: File) {
    setChecked(null)
    setFileProblem(undefined)
    check.reset()
    run.reset()
    if (chosen.size > MAX_BYTES) {
      setFileProblem('The file is larger than 1 MB. Split it into smaller files.')
      return
    }
    try {
      // A copy, so that the file that was checked is the one that is imported.
      const file = new File([await chosen.arrayBuffer()], chosen.name, { type: 'text/csv' })
      check.mutate(file, { onSuccess: (result) => setChecked({ file, key: crypto.randomUUID(), result }) })
    } catch {
      setFileProblem('This file cannot be read. Close it in other programs, and choose it again.')
    }
  }

  return (
    <>
      <Link to={`/businesses/${business.id}/${kind}`} className="mb-4 inline-block text-sm underline">
        All {kind}
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Import {kind}</h1>
      {business.role === 'VIEWER' ? (
        <p>Only an Owner or Accountant can import {kind}.</p>
      ) : (
        <>
          <p className="max-w-2xl text-sm">
            Fill in the{' '}
            <a href={`/api/v1${importPath(business.id, kind)}/template`} download className="font-medium underline">
              template
            </a>{' '}
            in Excel or Google Sheets, and save it as CSV. In Excel, choose “CSV UTF-8”. A file can have 1,000 rows and
            1 MB.
          </p>
          <ul className="my-4 max-w-2xl list-disc space-y-1 pl-5 text-sm text-muted-foreground">{children}</ul>
          <div className="max-w-md">
            <FormField
              label="CSV file"
              type="file"
              accept=".csv,text/csv"
              className="block w-full text-sm file:mr-3 file:rounded-lg file:border file:bg-background file:px-3 file:py-1.5 file:font-medium"
              hint="It is checked first. Nothing is saved until you import it."
              error={fileProblem ?? fields.file ?? form}
              disabled={check.isPending || run.isPending}
              // Otherwise choosing the same file again, after correcting it, does nothing.
              onClick={(event) => {
                event.currentTarget.value = ''
              }}
              onChange={(event) => {
                const file = event.target.files?.[0]
                if (file) void choose(file)
              }}
            />
          </div>
          {check.isPending && (
            <p role="status" className="mt-6">
              Checking…
            </p>
          )}
          {run.data ? (
            <p role="status" className="mt-6 text-sm font-medium">
              Added {count(run.data.added, one)}
              {run.data.leftOut > 0 && `, and left out ${count(run.data.leftOut, 'possible duplicate')}`}.{' '}
              <Link to={`/businesses/${business.id}/${kind}`} className="underline">
                See all {kind}
              </Link>
            </p>
          ) : (
            checked && (
              <CheckedFile
                key={checked.key}
                result={checked.result}
                one={one}
                pending={run.isPending}
                error={run.error && (formErrors(run.error).form ?? formErrors(run.error).fields.file)}
                onImport={(include, rows) => run.mutate({ key: checked.key, file: checked.file, include, rows })}
              />
            )
          )}
        </>
      )}
    </>
  )
}

const count = (number: number, one: string) => `${number.toLocaleString('en-IN')} ${one}${number === 1 ? '' : 's'}`

type CheckedProps = {
  result: ImportCheck
  one: string
  pending: boolean
  error?: string | null
  onImport: (include: number[], rows: number) => void
}

function CheckedFile({ result, one, pending, error, onImport }: CheckedProps) {
  const [include, setInclude] = useState<number[]>([])
  const wrong = result.rows.filter((row) => row.status === 'WRONG')
  const duplicates = result.rows.filter((row) => row.status === 'DUPLICATE')
  const ready = result.rows.filter((row) => row.status === 'READY')
  const rows = ready.length + include.length

  function downloadProblems() {
    const lines = wrong.flatMap(({ row, problems }) =>
      problems.map(({ column, value, message }) => [String(row), column, value ?? '', message]),
    )
    download('problems.csv', toCsv([['Row', 'Column', 'Value', 'Problem'], ...lines]))
  }

  return (
    <div className="mt-8 space-y-8">
      <p role="status" className="text-sm font-medium">
        {result.ready} ready · {result.duplicates} possible duplicate{result.duplicates === 1 ? '' : 's'} ·{' '}
        {result.wrong} wrong
      </p>
      {wrong.length > 0 && (
        <Rows title="Wrong" rows={wrong}>
          <p className="mb-3 text-sm">
            Nothing was imported. Correct these rows in your file, save it, and choose it again.{' '}
            <button type="button" className="font-medium underline" onClick={downloadProblems}>
              Download the problems
            </button>
          </p>
        </Rows>
      )}
      {duplicates.length > 0 && (
        <Rows
          title="Possible duplicates"
          rows={duplicates}
          include={wrong.length > 0 ? undefined : include}
          onInclude={setInclude}
        >
          <p className="mb-3 text-sm">These are left out{wrong.length === 0 && ', unless you tick them'}.</p>
        </Rows>
      )}
      {ready.length > 0 && <Rows title="Ready" rows={ready} />}
      {wrong.length === 0 && (
        <div>
          {error && (
            <p role="alert" className="mb-3 rounded-lg bg-destructive/10 px-3 py-2 text-sm text-destructive">
              {error}
            </p>
          )}
          <Button size="lg" disabled={pending || rows === 0} onClick={() => onImport(include, rows)}>
            {pending ? 'Please wait…' : `Import ${count(rows, one)}`}
          </Button>
        </div>
      )}
    </div>
  )
}

type RowsProps = {
  title: string
  rows: ImportRow[]
  children?: ReactNode
  /** The ticked rows. Without it, rows cannot be ticked. */
  include?: number[]
  onInclude?: (include: number[]) => void
}

function Rows({ title, rows, children, include, onInclude }: RowsProps) {
  return (
    <section aria-label={title}>
      <h2 className="mb-1 text-lg font-semibold">{title}</h2>
      {children}
      <ul className="max-h-96 divide-y overflow-y-auto rounded-lg border">
        {rows.map((row) => {
          const text = (
            <span className="min-w-0 flex-1 break-words">
              <span className="font-medium">{row.title || 'No name'}</span>
              <span className="block text-muted-foreground">
                {[`Row ${row.row}`, row.date && formatDate(row.date), row.amount && formatMoney(row.amount), ...row.details]
                  .filter(Boolean)
                  .join(' · ')}
              </span>
              {row.duplicate && <span className="block">{row.duplicate}</span>}
              {row.problems.map(({ column, message }) => (
                <span key={column} className="block text-destructive">
                  {column}: {message}
                </span>
              ))}
            </span>
          )
          return (
            <li key={row.row} className="px-4 py-3 text-sm">
              {include && onInclude ? (
                <label className="flex items-start gap-3">
                  <input
                    type="checkbox"
                    className="mt-1"
                    checked={include.includes(row.row)}
                    onChange={(event) =>
                      onInclude(event.target.checked ? [...include, row.row] : include.filter((n) => n !== row.row))
                    }
                  />
                  {text}
                </label>
              ) : (
                text
              )}
            </li>
          )
        })}
      </ul>
    </section>
  )
}
