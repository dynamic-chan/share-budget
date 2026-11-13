import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toApiError } from '@/api/client'
import { SETTLEMENT_STATUS_LABEL, settlementsApi, type MemberLine, type TransferLine } from '@/api/settlements'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { useScopedBook } from '@/features/books/hooks'
import { useInvalidateTransactions } from '@/features/transactions/hooks'
import { monthRange, thisMonth, todayISO } from '@/lib/date'
import { formatAmount, formatDate } from '@/lib/format'

/** 정산 (/books/:bookId/settlements): 기간 선택 → 미리보기 → 요청, 그리고 이력 */
export function SettlementsPage() {
  const book = useScopedBook()

  if (book.type === 'PERSONAL') {
    return (
      <>
        <PageHeader title="정산" />
        <Card><EmptyState title="개인 가계부는 정산이 없어요" description="함께 쓰는 공유 가계부에서 공동 지출을 정산할 수 있어요." /></Card>
      </>
    )
  }

  return (
    <>
      <PageHeader title="정산" description={`${book.name} · 함께 보는 지출만 정산해요 (나만 보기 거래 제외)`} />
      <div className="grid gap-4 lg:grid-cols-[1fr_24rem]">
        <NewSettlement bookId={book.id} />
        <History bookId={book.id} />
      </div>
    </>
  )
}

function NewSettlement({ bookId }: { bookId: number }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const invalidateTx = useInvalidateTransactions(bookId)
  const [from, setFrom] = useState(monthRange(thisMonth()).from)
  const [to, setTo] = useState(todayISO())
  const [confirming, setConfirming] = useState(false)
  const valid = !!from && !!to && from <= to

  const preview = useQuery({
    queryKey: ['settlements', bookId, 'preview', from, to],
    queryFn: () => settlementsApi.preview(bookId, from, to),
    enabled: valid,
  })
  const create = useMutation({
    mutationFn: () => settlementsApi.create(bookId, { from, to }),
    onSuccess: (s) => {
      void queryClient.invalidateQueries({ queryKey: ['settlements', bookId] })
      void invalidateTx()
      navigate(`/books/${bookId}/settlements/${s.id}`)
    },
  })

  return (
    <Card title="새 정산">
      <div className="grid grid-cols-2 gap-3">
        <TextField label="시작일" type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
        <TextField label="종료일" type="date" value={to} min={from} onChange={(e) => setTo(e.target.value)} />
      </div>
      {!valid && <p className="mt-2 text-sm text-expense">기간을 확인해 주세요.</p>}

      <div className="mt-5">
        {preview.isFetching && !preview.data && <LoadingState lines={3} />}
        {preview.isError && <ErrorState message={toApiError(preview.error).message} onRetry={() => void preview.refetch()} />}
        {preview.data && (preview.data.transactionCount === 0 ? (
          <EmptyState title="정산할 지출이 없어요" description="이미 정산했거나, 기간 안에 함께 보는 지출이 없어요." />
        ) : (
          <>
            <p className="mb-3 text-sm text-ink-muted">
              지출 {preview.data.transactionCount}건 · 합계 <strong className="text-ink tabular-nums">{formatAmount(preview.data.totalAmount)}</strong>
            </p>
            <Transfers transfers={preview.data.transfers} />
            <Balances members={preview.data.members} />
            <Button size="lg" fullWidth className="mt-5" onClick={() => setConfirming(true)}>정산 요청하기</Button>
          </>
        ))}
      </div>

      <ConfirmDialog
        open={confirming}
        tone="primary"
        title="정산을 요청할까요?"
        description="포함된 지출은 정산이 끝나거나 취소될 때까지 수정·삭제할 수 없어요."
        confirmLabel="요청하기"
        pending={create.isPending}
        onConfirm={() => create.mutate()}
        onClose={() => { setConfirming(false); create.reset() }}
      >
        {create.error && <FormAlert>{toApiError(create.error).message}</FormAlert>}
      </ConfirmDialog>
    </Card>
  )
}

export function Transfers({ transfers }: { transfers: TransferLine[] }) {
  if (transfers.length === 0) return <p className="rounded-xl bg-canvas p-3 text-sm text-ink-muted">주고받을 돈이 없어요.</p>
  return (
    <ul className="space-y-2" aria-label="송금할 내역">
      {transfers.map((t, i) => (
        <li key={i} className="flex items-center gap-2 rounded-xl bg-accent-soft px-4 py-3">
          <span className="font-semibold">{t.fromNickname}</span>
          <span className="text-ink-muted" aria-hidden="true">→</span>
          <span className="sr-only">님이</span>
          <span className="font-semibold">{t.toNickname}</span>
          <span className="sr-only">님에게</span>
          <span className="ml-auto font-bold tabular-nums text-accent-strong">{formatAmount(t.amount)}</span>
        </li>
      ))}
    </ul>
  )
}

export function Balances({ members }: { members: MemberLine[] }) {
  return (
    <table className="mt-4 w-full text-sm">
      <caption className="sr-only">구성원별 결제액·부담액·정산 잔액</caption>
      <thead>
        <tr className="text-left text-xs text-ink-muted">
          <th scope="col" className="py-2 font-medium">구성원</th>
          <th scope="col" className="py-2 text-right font-medium">결제</th>
          <th scope="col" className="py-2 text-right font-medium">부담</th>
          <th scope="col" className="py-2 text-right font-medium">받을/보낼 돈</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-line tabular-nums">
        {members.map((m) => (
          <tr key={m.userId}>
            <th scope="row" className="py-2.5 text-left font-medium">{m.nickname}</th>
            <td className="py-2.5 text-right">{formatAmount(m.paid)}</td>
            <td className="py-2.5 text-right">{formatAmount(m.burden)}</td>
            <td className="py-2.5 text-right"><Amount value={m.balance} net /></td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

function History({ bookId }: { bookId: number }) {
  const list = useQuery({ queryKey: ['settlements', bookId, 'list'], queryFn: () => settlementsApi.list(bookId) })
  return (
    <Card title="정산 이력">
      {list.isPending && <LoadingState lines={3} />}
      {list.isError && <ErrorState message={toApiError(list.error).message} onRetry={() => void list.refetch()} />}
      {list.data?.content.length === 0 && <EmptyState title="아직 정산 기록이 없어요" />}
      <ul className="divide-y divide-line">
        {list.data?.content.map((s) => (
          <li key={s.id}>
            <Link to={`/books/${bookId}/settlements/${s.id}`} className="flex items-center gap-3 py-3">
              <span className="min-w-0 flex-1">
                <span className="block text-sm font-semibold">{s.from} ~ {s.to}</span>
                <span className="block text-xs text-ink-muted">{s.requesterNickname} 요청 · {formatDate(s.createdAt)}</span>
              </span>
              <span className="text-right">
                <Badge tone={s.status === 'COMPLETED' ? 'brand' : s.status === 'CANCELED' ? 'muted' : 'personal'}>{SETTLEMENT_STATUS_LABEL[s.status]}</Badge>
                <span className="mt-0.5 block text-sm tabular-nums">{formatAmount(s.totalAmount)}</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </Card>
  )
}
