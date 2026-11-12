import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type ReactNode } from 'react'
import { useNavigate, useParams } from 'react-router'
import { toApiError } from '@/api/client'
import { transactionsApi } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useInvalidateTransactions } from '@/features/transactions/hooks'
import { LegacyPrivateActions } from '@/features/transactions/PrivateCleanup'
import { formatDay } from '@/lib/date'
import { formatAmount, formatDate } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'

const SHARE_TYPE_LABEL = { EQUAL: '1/N', RATIO: '비율', AMOUNT: '금액 지정' } as const

export function TransactionDetailPage() {
  const book = useScopedBook()
  const navigate = useNavigate()
  const id = Number(useParams().txId)
  const invalidate = useInvalidateTransactions(book.id)
  const [confirming, setConfirming] = useState(false)

  const tx = useQuery({ queryKey: queryKeys.tx.detail(book.id, id), queryFn: () => transactionsApi.get(book.id, id) })
  const remove = useMutation({
    mutationFn: () => transactionsApi.remove(book.id, id),
    onSuccess: () => {
      void invalidate()
      navigate(`/books/${book.id}/transactions`, { replace: true })
    },
  })

  if (tx.isPending) return <Card><LoadingState lines={5} /></Card>
  if (tx.isError) {
    const error = toApiError(tx.error)
    return (
      <Card>
        {error.status === 404 ? (
          <EmptyState title="거래를 찾을 수 없어요" description="삭제되었거나 볼 수 없는 거래입니다." />
        ) : (
          <ErrorState message={error.message} onRetry={() => void tx.refetch()} />
        )}
      </Card>
    )
  }

  const t = tx.data
  const shared = book.type === 'SHARED'

  return (
    <>
      <PageHeader
        title="거래 상세"
        action={
          t.editable && (
            <div className="flex gap-2">
              <Button variant="ghost" onClick={() => setConfirming(true)}>삭제</Button>
              <ButtonLink to={`/books/${book.id}/transactions/${t.id}/edit`} variant="secondary">수정</ButtonLink>
            </div>
          )
        }
      />

      <div className="grid gap-4 lg:grid-cols-[1fr_22rem]">
        <Card>
          <div className="flex flex-wrap items-center gap-2">
            <Badge tone={t.type === 'INCOME' ? 'brand' : 'danger'}>{t.type === 'INCOME' ? '수입' : '지출'}</Badge>
            {shared && t.visibility === 'PRIVATE' && <Badge tone="personal">나만 보기</Badge>}
            {t.locked && <Badge>정산에 포함됨</Badge>}
          </div>
          <h2 className="mt-3 text-lg font-semibold">{t.title}</h2>
          <Amount value={t.amount} type={t.type} className="mt-1 block text-3xl font-bold" />

          <dl className="mt-6 divide-y divide-line text-sm">
            <Row label="날짜">{formatDay(t.transactionDate)}</Row>
            <Row label="카테고리">{t.category?.name ?? '미분류'}</Row>
            <Row label="결제 수단">{t.paymentMethod?.name ?? '—'}</Row>
            {shared && <Row label={t.type === 'INCOME' ? '받은 사람' : '결제한 사람'}>{t.payer.nickname}</Row>}
            {shared && <Row label="작성자">{t.author.nickname}</Row>}
            {t.memo && <Row label="메모"><span className="whitespace-pre-wrap">{t.memo}</span></Row>}
            <Row label="기록">{formatDate(t.createdAt)}{t.updatedAt !== t.createdAt && ` · 수정 ${formatDate(t.updatedAt)}`}</Row>
          </dl>
          {t.locked && (
            <p className="mt-4 rounded-xl bg-canvas p-3 text-sm text-ink-muted">정산에 포함된 거래는 정산을 취소하기 전까지 수정·삭제할 수 없어요.</p>
          )}
        </Card>

        {/* D-34: 공유 가계부에 남은 내 나만 보기 거래 (작성자에게만 보인다) */}
        {shared && t.visibility === 'PRIVATE' && t.editable && <LegacyPrivateActions bookId={book.id} transactionId={t.id} />}

        {shared && t.type === 'EXPENSE' && t.visibility === 'BOOK' && (
          <Card title={`부담 내역 · ${t.shareType ? SHARE_TYPE_LABEL[t.shareType] : ''}`}>
            <ul className="divide-y divide-line">
              {t.shares.map((s) => (
                <li key={s.userId} className="flex items-center justify-between py-2.5 text-sm">
                  <span className="font-medium">{s.nickname}</span>
                  <span className="tabular-nums">
                    {s.ratio != null && <span className="mr-2 text-ink-subtle">{s.ratio}%</span>}
                    <span className="font-semibold">{formatAmount(s.amount)}</span>
                  </span>
                </li>
              ))}
            </ul>
          </Card>
        )}
      </div>

      <ConfirmDialog
        open={confirming}
        title="이 거래를 삭제할까요?"
        description="삭제한 거래는 목록과 통계에서 사라져요."
        confirmLabel="삭제하기"
        pending={remove.isPending}
        onConfirm={() => remove.mutate()}
        onClose={() => {
          setConfirming(false)
          remove.reset()
        }}
      >
        {remove.error && <FormAlert>{toApiError(remove.error).message}</FormAlert>}
      </ConfirmDialog>
    </>
  )
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex gap-4 py-2.5">
      <dt className="w-24 shrink-0 text-ink-muted">{label}</dt>
      <dd className="min-w-0 flex-1">{children}</dd>
    </div>
  )
}
