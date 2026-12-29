# 18. CSV import

- **Status:** accepted when the Phase 13 pull request is merged
- **Date:** 2026-12-29

## Context

A new user has contacts and expenses in a spreadsheet, and typing them in again is the most work of starting with
FinGuard. A file from a user is untrusted: it can be wrong, very large, or made to cause harm.

## Decision

**Two steps**
- **Check** shows every row as ready, a possible duplicate or wrong, with its row number and reasons. It saves nothing.
- **Import** sends the file again and checks it again. If the number of rows to import is no longer what the user saw,
  nothing is saved.
- An import saves all chosen rows or none. One wrong row stops the whole file, so nobody has to find out which half of
  it was saved.

**Same rules as the forms**
- Each row becomes what the normal form would send, and goes through the same checks and the same service. Each record
  has its own event in the activity log, and the import has one as well.
- A category or vendor that does not exist is an error. Creating it would turn every typing mistake into a new one.
- Owners and Accountants can import, because they can add contacts and expenses by hand.

**Possible duplicates**
- Contacts: the same name or GSTIN, also as an archived contact. Expenses: the same date, amount, vendor and
  description, except void ones. Capital letters and extra spaces do not matter.
- A row can also repeat an earlier row of the same file.
- They are left out unless the user ticks them, because two equal expenses on one day can both be real.

**Importing once**
- The browser chooses a key for each check, as for payments. The same import sent again returns the first result.
- Imports of one business follow each other. If two people import the same file at once, the second one sees the
  duplicates and gets an error.

**The file**
- UTF-8 only, up to 1 MB and 1,000 rows, with the headings of the template. Unknown headings are an error, because
  ignoring one would lose data silently.
- Dates as `2026-12-31` or `31/12/2026`. `31-12-2026` also works, because Excel writes it with Indian settings. The day
  always comes before the month.
- The file stays in memory and is never stored. `imports` keeps only a hash, the counts, who and when.
- Row numbers are those of the spreadsheet, not lines of text, because a cell can contain line breaks.

**Formulas**
- Spreadsheets run a cell that starts with `=`, `+`, `-` or `@`. Such text is saved as typed, because FinGuard never runs
  it. In the file with the problems, it gets an apostrophe in front.

**Library:** Apache Commons CSV 1.14.1 (Apache License 2.0). It brings Commons IO and Commons Codec.

## Alternatives

- **Our own CSV reader:** no new library, but quotes and line breaks are easy to get wrong.
- **Importing the good rows and reporting the others:** faster for large files, but sending the corrected file again
  would then depend on finding every duplicate.
- **Keeping the file between the steps:** no second upload, but personal data would need storing and deleting.
- **Excel files:** need a much larger library, and can contain macros and formulas.

## Limits

- 1,000 expenses take about 10 seconds in the demo, because each one goes through the normal service.
- An import cannot be undone in one step. Contacts can be archived and expenses voided one by one.
- An expense typed in by hand during an import is not seen as a duplicate.
- Imported expenses can raise alerts, for example about possible duplicates. The page says so.
- Invoices, payments and bank statements cannot be imported.
