import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toApiError } from '@/api/client'
import { transactionsApi, type MoveResult } from '@/api/transactions'
import { Badge } from '@/components/ui/Badge'
import { Button, ButtonLink } from '@/components/ui/Button'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { usePersonalBook } from '@/features/books/hooks'
import { useInvalidateTransactions, usePrivateSummary } from '@/features/transactions/hooks'
import { useBookStore } from '@/stores/bookStore'

/**
 * 공유 가계부의 나만 보기 정리 (D-34).
 * 공유 가계부에는 나만 보기 거래를 더 만들 수 없고, 이미 있는 것은 작성자가 개인 가계부로 옮기거나 함께 보기로 바꾼다.
 */

/**
 * 옮긴 뒤 공유 가계부와 개인 가계부 화면을 함께 갱신.
 * staleShared: 공유 가계부 쪽은 바로 다시 받지 않고 오래됨 표시만 한다 (지금 보고 있는 화면이 지워진 거래일 때)
 */
function useInvalidateBoth(bookId: number) {
  const queryClient = useQueryClient()
  const invalidateShared = useInvalidateTransactions(bookId)
  const personal = usePersonalBook()
  return (staleShared = false) =>
    Promise.all([
      staleShared
        ? Promise.all(['tx', 'stats', 'budgets', 'settlements'].map((k) =>
            queryClient.invalidateQueries({ queryKey: [k, bookId], refetchType: 'none' })))
        : invalidateShared(),
      staleShared && queryClient.invalidateQueries({ queryKey: ['dashboard'] }),
      personal && queryClient.invalidateQueries({ queryKey: ['tx', personal.id] }),
      personal && queryClient.invalidateQueries({ queryKey: ['stats', personal.id] }),
      personal && queryClient.invalidateQueries({ queryKey: ['budgets', personal.id] }),
    ])
}

/** 공유 가계부 화면 위: "정리할 나만 보기 거래 N건" + 모두 옮기기. 남은 거래가 없으면 아무것도 그리지 않는다 */
export function PrivateCleanupBanner({ bookId, shared }: { bookId: number; shared: boolean }) {
  const summary = usePrivateSummary(bookId, shared)
  const personal = usePersonalBook()
  const invalidate = useInvalidateBoth(bookId)
  const [confirming, setConfirming] = useState(false)
  const [result, setResult] = useState<MoveResult | null>(null)

  const moveAll = useMutation({
    mutationFn: () => transactionsApi.moveAllToPersonal(bookId),
    onSuccess: (r) => {
      setResult(r)
      setConfirming(false)
      void invalidate()
    },
  })

  if (result) {
    return (
      <div className="mb-4">
        <FormAlert tone="info">
          {result.moved}건을 개인 가계부로 옮겼어요.
          {result.uncategorized > 0 && ` 개인 가계부에 같은 이름의 카테고리가 없는 ${result.uncategorized}건은 미분류로 옮겼어요.`}{' '}
          <Link to={`/books/${result.personalBookId}/transactions`} className="font-semibold underline">개인 가계부 보기</Link>
        </FormAlert>
      </div>
    )
  }

  const count = summary.data?.count ?? 0
  if (!shared || count === 0) return null

  return (
    <section aria-label="나만 보기 거래 정리" className="mb-4 rounded-card border-l-4 border-l-personal bg-surface p-4 shadow-card ring-1 ring-line">
      <p className="flex flex-wrap items-center gap-2 text-sm font-semibold">
        <Badge tone="personal">나만 보기</Badge>
        정리할 거래가 {count}건 있어요
      </p>
      <p className="mt-1.5 text-sm text-ink-muted">
        이제 나만 볼 거래는 {personal ? personal.name : '개인 가계부'}에 기록해요. 이 가계부에 남은 내 나만 보기 거래를 개인 가계부로 옮겨 주세요.
      </p>
      <div className="mt-3 flex flex-wrap gap-2">
        <Button onClick={() => setConfirming(true)}>모두 개인 가계부로 옮기기</Button>
        <ButtonLink to={`/books/${bookId}/transactions?visibility=PRIVATE`} variant="secondary">목록에서 하나씩 보기</ButtonLink>
      </div>

      <ConfirmDialog
        open={confirming}
        title={`나만 보기 거래 ${count}건을 옮길까요?`}
        description="개인 가계부에 같은 내용으로 옮기고, 이 공유 가계부에서는 지워요. 카테고리는 개인 가계부에 같은 이름이 있으면 그대로, 없으면 미분류가 돼요."
        confirmLabel="모두 옮기기"
        tone="primary"
        pending={moveAll.isPending}
        onConfirm={() => moveAll.mutate()}
        onClose={() => {
          setConfirming(false)
          moveAll.reset()
        }}
      >
        {moveAll.error && <FormAlert>{toApiError(moveAll.error).message}</FormAlert>}
      </ConfirmDialog>
    </section>
  )
}

/** 거래 상세: 공유 가계부에 남은 내 나만 보기 거래 한 건 정리 */
export function LegacyPrivateActions({ bookId, transactionId }: { bookId: number; transactionId: number }) {
  const navigate = useNavigate()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const invalidate = useInvalidateBoth(bookId)
  const [confirming, setConfirming] = useState(false)

  const move = useMutation({
    mutationFn: () => transactionsApi.moveToPersonal(bookId, transactionId),
    onSuccess: (moved) => {
      // 개인 가계부의 새 거래로 이동. 공유 가계부 쪽은 오래됨 표시만 해서 지워진 원래 거래를 다시 조회하지 않게 한다
      void invalidate(true)
      setCurrentBookId(moved.bookId)
      navigate(`/books/${moved.bookId}/transactions/${moved.id}`, { replace: true })
    },
  })

  return (
    <section aria-label="나만 보기 거래 정리" className="rounded-card border-l-4 border-l-personal bg-surface p-4 shadow-card ring-1 ring-line">
      <p className="text-sm font-semibold">개인 가계부로 옮겨 주세요</p>
      <p className="mt-1.5 text-sm text-ink-muted">
        공유 가계부의 나만 보기 거래는 이전 방식이에요. 개인 가계부로 옮기거나, 구성원과 함께 볼 거래라면 함께 보기로 바꿔 주세요.
      </p>
      <div className="mt-3 flex flex-wrap gap-2">
        <Button onClick={() => setConfirming(true)}>개인 가계부로 옮기기</Button>
        <ButtonLink to={`/books/${bookId}/transactions/${transactionId}/edit?publish=1`} variant="secondary">함께 보기로 바꾸기</ButtonLink>
      </div>

      <ConfirmDialog
        open={confirming}
        title="개인 가계부로 옮길까요?"
        description="개인 가계부에 같은 내용으로 옮기고, 이 공유 가계부에서는 지워요. 카테고리는 개인 가계부에 같은 이름이 있으면 그대로, 없으면 미분류가 돼요."
        confirmLabel="옮기기"
        tone="primary"
        pending={move.isPending}
        onConfirm={() => move.mutate()}
        onClose={() => {
          setConfirming(false)
          move.reset()
        }}
      >
        {move.error && <FormAlert>{toApiError(move.error).message}</FormAlert>}
      </ConfirmDialog>
    </section>
  )
}
