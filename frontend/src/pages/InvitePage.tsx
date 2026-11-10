import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useParams } from 'react-router'
import { invitationsApi } from '@/api/books'
import { toApiError } from '@/api/client'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { EmptyState, LoadingState } from '@/components/ui/StateViews'
import { formatDate } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { useBookStore } from '@/stores/bookStore'

/** 초대 링크(/invite/:code) — 로그인 후 미리보기 → 수락/거절 */
export function InvitePage() {
  const { code = '' } = useParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)

  const preview = useQuery({
    queryKey: queryKeys.invitations.preview(code),
    queryFn: () => invitationsApi.preview(code),
    retry: false,
  })

  const goToBook = (bookId: number) => {
    setCurrentBookId(bookId)
    navigate(`/books/${bookId}/calendar`, { replace: true })
  }

  const accept = useMutation({
    mutationFn: () => invitationsApi.accept(code),
    onSuccess: (book) => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.books.all })
      void queryClient.invalidateQueries({ queryKey: queryKeys.invitations.received() })
      goToBook(book.id)
    },
  })
  const decline = useMutation({
    mutationFn: () => invitationsApi.decline(code),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.invitations.received() })
      navigate('/books', { replace: true })
    },
  })

  if (preview.isPending) {
    return (
      <AuthLayout title="가계부 초대">
        <LoadingState lines={3} />
      </AuthLayout>
    )
  }

  if (preview.isError) {
    const error = toApiError(preview.error)
    return (
      <AuthLayout title="가계부 초대">
        <EmptyState
          title={error.status === 410 ? '사용할 수 없는 초대예요' : '초대를 찾을 수 없어요'}
          description={
            error.status === 410
              ? '초대가 만료되었거나 회수되었습니다. 초대한 분께 새 초대를 요청해 주세요.'
              : error.status === 404
                ? '코드를 다시 확인해 주세요.'
                : error.message
          }
          action={<Link to="/books" className="font-semibold text-accent-strong underline-offset-4 hover:underline">가계부 목록으로</Link>}
        />
      </AuthLayout>
    )
  }

  const inv = preview.data
  const actionError = accept.error ?? decline.error

  return (
    <AuthLayout title="가계부 초대">
      <div className="flex items-center gap-3">
        <span
          className="grid size-12 shrink-0 place-items-center rounded-xl text-white"
          style={{ backgroundColor: inv.bookColor ?? 'var(--color-shared)' }}
        >
          <Icon name="users" size={22} />
        </span>
        <div className="min-w-0">
          <p className="truncate text-lg font-bold">{inv.bookName}</p>
          <p className="text-sm text-ink-muted">
            {inv.inviterNickname}님이 초대했어요 · 구성원 {inv.memberCount}명
          </p>
        </div>
      </div>

      <p className="mt-4 rounded-xl bg-canvas px-4 py-3 text-sm text-ink-muted">
        참여하면 이 가계부의 공유 거래를 함께 기록하고 볼 수 있어요. 내 개인 거래는 다른 구성원에게 보이지 않아요.
        <br />
        <span className="text-xs text-ink-subtle">유효기간 {formatDate(inv.expiresAt)}까지</span>
      </p>

      {actionError && <div className="mt-4"><FormAlert>{toApiError(actionError).message}</FormAlert></div>}

      <div className="mt-6 space-y-2">
        {inv.alreadyMember ? (
          <Button size="lg" fullWidth onClick={() => goToBook(inv.bookId)}>
            이미 참여 중이에요 · 가계부로 이동
          </Button>
        ) : (
          <>
            <Button size="lg" fullWidth onClick={() => accept.mutate()} disabled={accept.isPending || decline.isPending}>
              {accept.isPending ? '참여하는 중…' : '참여하기'}
            </Button>
            {inv.type === 'USER' && (
              <Button variant="ghost" fullWidth onClick={() => decline.mutate()} disabled={accept.isPending || decline.isPending}>
                거절하기
              </Button>
            )}
          </>
        )}
      </div>
    </AuthLayout>
  )
}
