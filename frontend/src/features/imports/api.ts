import { useMutation } from '@tanstack/react-query'
import { businessPath, useChange } from '@/features/organizations/api'
import { apiUpload, type Schemas } from '@/lib/api'

export type ImportKind = 'contacts' | 'expenses'
export type ImportCheck = Schemas['ImportCheck']
export type ImportRow = Schemas['ImportRow']

export const importPath = (businessId: string, kind: ImportKind) => `${businessPath(businessId)}/${kind}/import`

/** Saves nothing. */
export const useCheckImport = (businessId: string, kind: ImportKind) =>
  useMutation({
    mutationFn: (file: File) => apiUpload<ImportCheck>(`${importPath(businessId, kind)}/check`, { file }),
  })

/** `rows` is how many rows the user saw. If that is no longer right, the backend imports nothing. */
export const useRunImport = (businessId: string, kind: ImportKind) =>
  useChange(({ key, file, include, rows }: { key: string; file: File; include: number[]; rows: number }) =>
    apiUpload<Schemas['ImportResult']>(
      importPath(businessId, kind),
      { file, include: include.join(','), rows: String(rows) },
      { 'Idempotency-Key': key },
    ),
  )
