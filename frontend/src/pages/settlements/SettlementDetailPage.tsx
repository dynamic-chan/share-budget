import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useParams } from 'react-router'
import { toApiError } from '@/api/client'
import { SETTLEMENT_STATUS_LABEL, settlementsApi } from '@/api/settlements'
import { PageHeader } from '@/components/layout/PageHeader'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { useScopedBook } from '@/features/books/hooks'
import { useInvalidateTransactions } from '@/features/transactions/hooks'
import { formatDay } from '@/lib/date'
import { formatAmount, formatDate } from '@/lib/format'
import { Balances, Transfers } from './SettlementsPage'

/** 정산 상세 — 정산 시점 스냅샷을 보여주며 원본 거래가 바뀌어도 그대로다 (원본 6-6) */
export function SettlementDetailPage() {
  const book = useScopedBook()
  const id = Number(useParams().settlementId)
  const queryClient = useQueryClient()
  const invalidateTx = useInvalidateTransactions(book.id)
  const [dialog, setDialog] = useState<'complete' | 'cancel' | null>(null)
  const [reason, setReason] = useState('')

  const detail = useQuery({ queryKey: ['settlements', book.id, 'detail', id], queryFn: () => settlementsApi.get(book.id, id) })
  const onChanged = (data: Awaited<ReturnType<typeof settlementsApi.get>>) => {
    queryClient.setQueryData(['settlements', book.id, 'detail', id], data)
    void queryClient.invalidateQueries({ queryKey: ['settlements', book.id, 'list'] })
    void invalidateTx()
    setDialog(null)
  }
  const complete = useMutation({ mutationFn: () => settlementsApi.complete(book.id, id), onSuccess: onChanged })
  const cancel = useMutation({ mutationFn: () => settlementsApi.cancel(book.id, id, reason.trim()), onSuccess: onChanged })

  if (detail.isPending) return <Card><LoadingState lines={5} /></Card>
  if (detail.isError) {
    const error = toApiError(detail.error)
    return <Card>{error.status === 404 ? <EmptyState title="정산을 찾을 수 없어요" /> : <ErrorState message={error.message} onRetry={() => void detail.refetch()} />}</Card>
  }

  const s = detail.data
  const active = dialog === 'complete' ? complete : cancel

  return (
    <>
      <PageHeader
        title="정산 상세"
        description={`${s.from} ~ ${s.to} · ${s.requesterNickname} 요청`}
        action={s.canManage && s.status !== 'CANCELED' && (
          <div className="flex gap-2">
            <Button variant="ghost" onClick={() => setDialog('cancel')}>정산 취소</Button>
            {s.status === 'REQUESTED' && <Button onClick={() => setDialog('complete')}>완료 처리</Button>}
          </div>
        )}
      />

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Card>
          <div className="flex items-center gap-2">
            <Badge tone={s.status === 'COMPLETED' ? 'brand' : s.status === 'CANCELED' ? 'muted' : 'personal'}>{SETTLEMENT_STATUS_LABEL[s.status]}</Badge>
            <span className="text-sm text-ink-muted">합계 <strong className="text-ink tabular-nums">{formatAmount(s.totalAmount)}</strong></span>
          </div>
          <p className="mt-2 text-xs text-ink-subtle">
            요청 {formatDate(s.createdAt)}
            {s.completedAt && ` · 완료 ${formatDate(s.completedAt)}`}
            {s.canceledAt && ` · 취소 ${formatDate(s.canceledAt)}${s.cancelReason ? ` (${s.cancelReason})` : ''}`}
          </p>
          <h2 className="mt-5 mb-2 text-sm font-semibold">송금할 내역</h2>
          <Transfers transfers={s.transfers} />
          <Balances members={s.members} />
          {s.status === 'CANCELED' && (
            <p className="mt-4 rounded-xl bg-canvas p-3 text-sm text-ink-muted">취소된 정산이에요. 포함됐던 거래는 다시 수정하거나 정산할 수 있어요.</p>
          )}
        </Card>

        <Card title={`포함된 지출 ${s.transactions.length}건`}>
          <ul className="divide-y divide-line">
            {s.transactions.map((t) => (
              <li key={t.transactionId} className="py-3 text-sm">
                <div className="flex items-baseline justify-between gap-3">
                  {t.hidden ? (
                    <span className="truncate text-ink-muted">볼 수 없는 거래</span>
                  ) : (
                    <span className="truncate font-medium">{t.title}</span>
                  )}
                  <span className="shrink-0 font-semibold tabular-nums">{formatAmount(t.amount)}</span>
                </div>
                <p className="text-xs text-ink-muted">
                  {formatDay(t.transactionDate)} · {t.payerNickname} 결제{t.categoryName ? ` · ${t.categoryName}` : ''}
                </p>
                <p className="mt-1 text-xs text-ink-subtle">
                  {t.shares.map((sh) => `${sh.nickname} ${formatAmount(sh.amount)}`).join(' · ')}
                </p>
              </li>
            ))}
          </ul>
        </Card>
      </div>

      <ConfirmDialog
        open={dialog != null}
        tone={dialog === 'complete' ? 'primary' : 'danger'}
        title={dialog === 'complete' ? '정산을 완료 처리할까요?' : '정산을 취소할까요?'}
        description={dialog === 'complete'
          ? '송금을 모두 마쳤을 때 완료 처리해 주세요. 포함된 지출은 계속 잠겨 있어요.'
          : '포함된 지출의 잠금이 풀려요. 이 정산 기록은 이력으로 남아요.'}
        confirmLabel={dialog === 'complete' ? '완료 처리' : '정산 취소'}
        pending={active.isPending}
        onConfirm={() => active.mutate()}
        onClose={() => { setDialog(null); complete.reset(); cancel.reset() }}
      >
        {dialog === 'cancel' && <TextField label="취소 사유 (선택)" maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />}
        {active.error && <div className="mt-3"><FormAlert>{toApiError(active.error).message}</FormAlert></div>}
      </ConfirmDialog>
    </>
  )
}
