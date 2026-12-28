import { Button } from '@/components/ui/button'

type Props = { page: number; hasMore: boolean; labels: [back: string, forward: string]; onChange: (page: number) => void }

/** `page` starts at 0. */
export function PageButtons({ page, hasMore, labels, onChange }: Props) {
  return (
    <div className="mt-4 flex gap-2">
      <Button variant="outline" disabled={page === 0} onClick={() => onChange(page - 1)}>
        {labels[0]}
      </Button>
      <Button variant="outline" disabled={!hasMore} onClick={() => onChange(page + 1)}>
        {labels[1]}
      </Button>
    </div>
  )
}
