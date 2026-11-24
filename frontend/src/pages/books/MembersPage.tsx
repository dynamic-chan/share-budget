import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { booksApi, inviteUrl, type Book, type Invitation, type Member, type MemberRole } from '@/api/books'
import { toApiError } from '@/api/client'
import { PageHeader } from '@/components/layout/PageHeader'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ColorPicker } from '@/components/ui/ColorPicker'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { CopyButton } from '@/components/ui/CopyButton'
import { FormAlert } from '@/components/ui/FormAlert'
import { ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { BOOK_COLORS, useScopedBook } from '@/features/books/hooks'
import { formatDate, formatRemaining } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { validateEmail } from '@/lib/validation'
import { useBookStore } from '@/stores/bookStore'

/** 구성원 관리 (/books/:bookId/members) */
export function MembersPage() {
  const book = useScopedBook()
  const isAdmin = book.myRole === 'ADMIN'

  if (book.type === 'PERSONAL') {
    return (
      <>
        <PageHeader title="가계부 설정" description="개인 가계부는 나만 볼 수 있고, 다른 사용자를 초대할 수 없어요." />
        <BookSettingsCard book={book} />
      </>
    )
  }

  return (
    <>
      <PageHeader title="구성원 관리" description={`${book.name} · 구성원 ${book.memberCount}명`} />
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <MembersCard book={book} />
        {isAdmin && <InvitationsCard book={book} />}
        <BookSettingsCard book={book} />
        <DangerZoneCard book={book} />
      </div>
    </>
  )
}

function useInvalidateBook(bookId: number) {
  const queryClient = useQueryClient()
  return () => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.books.all })
    void queryClient.invalidateQueries({ queryKey: queryKeys.books.detail(bookId) })
  }
}

// ---------------------------------------------------------------- 구성원

function MembersCard({ book }: { book: Book }) {
  const invalidate = useInvalidateBook(book.id)
  const isAdmin = book.myRole === 'ADMIN'
  const members = useQuery({ queryKey: queryKeys.books.members(book.id), queryFn: () => booksApi.members(book.id) })
  const [removing, setRemoving] = useState<Member | null>(null)

  const changeRole = useMutation({
    mutationFn: ({ memberId, role }: { memberId: number; role: MemberRole }) => booksApi.changeRole(book.id, memberId, role),
    onSuccess: invalidate,
  })
  const remove = useMutation({
    mutationFn: (memberId: number) => booksApi.removeMember(book.id, memberId),
    onSuccess: () => {
      setRemoving(null)
      invalidate()
    },
  })

  const error = changeRole.error ?? (removing ? null : remove.error)

  return (
    <Card title="구성원">
      {members.isPending && <LoadingState lines={3} />}
      {members.isError && <ErrorState message={toApiError(members.error).message} onRetry={() => void members.refetch()} />}
      {error && <div className="mb-3"><FormAlert>{toApiError(error).message}</FormAlert></div>}

      {members.data && (
        <ul className="divide-y divide-line">
          {members.data.map((m) => (
            <li key={m.memberId} className="flex flex-wrap items-center gap-3 py-3 first:pt-0 last:pb-0">
              <span className="grid size-10 shrink-0 place-items-center rounded-full bg-accent-soft font-bold text-accent-strong">
                {m.nickname.slice(0, 1)}
              </span>
              <div className="min-w-0 flex-1">
                <p className="flex items-center gap-1.5 font-semibold">
                  <span className="truncate">{m.nickname}</span>
                  {m.me && <Badge>나</Badge>}
                </p>
                <p className="text-xs text-ink-subtle">{formatDate(m.joinedAt)} 참여</p>
              </div>
              {isAdmin ? (
                <div className="flex items-center gap-2">
                  <select
                    aria-label={`${m.nickname} 권한`}
                    value={m.role}
                    disabled={changeRole.isPending}
                    onChange={(e) => changeRole.mutate({ memberId: m.memberId, role: e.target.value as MemberRole })}
                    className="h-10 rounded-lg bg-surface px-2 text-base ring-1 ring-line sm:text-sm"
                  >
                    <option value="ADMIN">관리자</option>
                    <option value="MEMBER">구성원</option>
                  </select>
                  {!m.me && (
                    <Button variant="ghost" className="h-10 px-3" onClick={() => setRemoving(m)}>
                      제외
                    </Button>
                  )}
                </div>
              ) : (
                <Badge tone={m.role === 'ADMIN' ? 'brand' : 'muted'}>{m.role === 'ADMIN' ? '관리자' : '구성원'}</Badge>
              )}
            </li>
          ))}
        </ul>
      )}

      <ConfirmDialog
        open={removing != null}
        title={`${removing?.nickname ?? ''}님을 제외할까요?`}
        description="제외된 구성원은 이 가계부를 볼 수 없어요. 함께 기록한 거래와 정산 내역은 그대로 남습니다."
        confirmLabel="제외하기"
        pending={remove.isPending}
        onConfirm={() => removing && remove.mutate(removing.memberId)}
        onClose={() => {
          setRemoving(null)
          remove.reset()
        }}
      >
        {remove.error && <FormAlert>{toApiError(remove.error).message}</FormAlert>}
      </ConfirmDialog>
    </Card>
  )
}

// ---------------------------------------------------------------- 초대 (ADMIN)

const MAX_USES_OPTIONS = [
  { label: '제한 없음', value: '' },
  { label: '1명', value: '1' },
  { label: '5명', value: '5' },
  { label: '10명', value: '10' },
]
const EXPIRES_OPTIONS = [1, 7, 30]

function InvitationsCard({ book }: { book: Book }) {
  const queryClient = useQueryClient()
  const invitations = useQuery({
    queryKey: queryKeys.books.invitations(book.id),
    queryFn: () => booksApi.invitations(book.id),
  })
  const refresh = () => void queryClient.invalidateQueries({ queryKey: queryKeys.books.invitations(book.id) })

  const [maxUses, setMaxUses] = useState('')
  const [expiresInDays, setExpiresInDays] = useState(7)
  const [email, setEmail] = useState('')
  const [emailError, setEmailError] = useState<string>()
  const [created, setCreated] = useState<Invitation | null>(null)

  const createCode = useMutation({
    mutationFn: () =>
      booksApi.createInvitation(book.id, { type: 'CODE', maxUses: maxUses ? Number(maxUses) : null, expiresInDays }),
    onSuccess: (inv) => {
      setCreated(inv)
      refresh()
    },
  })
  const inviteUser = useMutation({
    mutationFn: () => booksApi.createInvitation(book.id, { type: 'USER', email: email.trim(), expiresInDays }),
    onSuccess: () => {
      setEmail('')
      refresh()
    },
    onError: (e) => setEmailError(toApiError(e).message),
  })
  const revoke = useMutation({
    mutationFn: (invitationId: number) => booksApi.revokeInvitation(book.id, invitationId),
    onSuccess: refresh,
  })

  const onInviteUser = (event: FormEvent) => {
    event.preventDefault()
    const invalid = validateEmail(email)
    setEmailError(invalid)
    if (!invalid) inviteUser.mutate()
  }

  return (
    <Card title="구성원 초대">
      <div className="space-y-5">
        <section className="space-y-3">
          <h3 className="text-sm font-semibold">초대 링크 만들기</h3>
          <div className="grid grid-cols-2 gap-3">
            <label className="text-sm">
              <span className="mb-1.5 block font-medium">사용 인원</span>
              <select
                value={maxUses}
                onChange={(e) => setMaxUses(e.target.value)}
                className="h-11 w-full rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
              >
                {MAX_USES_OPTIONS.map((o) => (
                  <option key={o.value} value={o.value}>{o.label}</option>
                ))}
              </select>
            </label>
            <label className="text-sm">
              <span className="mb-1.5 block font-medium">유효 기간</span>
              <select
                value={expiresInDays}
                onChange={(e) => setExpiresInDays(Number(e.target.value))}
                className="h-11 w-full rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
              >
                {EXPIRES_OPTIONS.map((d) => (
                  <option key={d} value={d}>{d}일</option>
                ))}
              </select>
            </label>
          </div>
          <Button onClick={() => createCode.mutate()} disabled={createCode.isPending}>
            {createCode.isPending ? '만드는 중…' : '초대 링크 만들기'}
          </Button>
          {createCode.error && <FormAlert>{toApiError(createCode.error).message}</FormAlert>}
          {created && (
            <div className="space-y-2 rounded-xl bg-accent-soft p-3">
              <p className="text-sm font-semibold text-accent-strong">
                초대 코드 <span className="font-mono tracking-wider">{created.code}</span>
              </p>
              <div className="flex items-center gap-2">
                <input
                  readOnly
                  value={inviteUrl(created.code)}
                  aria-label="초대 링크"
                  onFocus={(e) => e.currentTarget.select()}
                  className="h-11 min-w-0 flex-1 rounded-lg bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
                />
                <CopyButton value={inviteUrl(created.code)} label="링크 복사" />
              </div>
            </div>
          )}
        </section>

        <form noValidate onSubmit={onInviteUser} className="space-y-3 border-t border-line pt-5">
          <h3 className="text-sm font-semibold">가입한 사용자 초대</h3>
          <TextField
            label="이메일"
            type="email"
            inputMode="email"
            value={email}
            onChange={(e) => {
              setEmail(e.target.value)
              setEmailError(undefined)
            }}
            error={emailError}
            hint="초대받은 사용자의 가계부 화면에 초대가 표시돼요."
          />
          <Button type="submit" variant="secondary" disabled={inviteUser.isPending}>
            {inviteUser.isPending ? '보내는 중…' : '초대 보내기'}
          </Button>
        </form>

        <section className="border-t border-line pt-5">
          <h3 className="mb-2 text-sm font-semibold">사용 가능한 초대</h3>
          {invitations.isPending && <LoadingState lines={2} />}
          {invitations.data?.length === 0 && <p className="text-sm text-ink-subtle">아직 만든 초대가 없어요.</p>}
          <ul className="divide-y divide-line">
            {invitations.data?.map((inv) => (
              <li key={inv.id} className="flex items-center gap-3 py-2.5">
                <div className="min-w-0 flex-1 text-sm">
                  <p className="truncate font-medium">
                    {inv.type === 'USER' ? `${inv.inviteeNickname} (${inv.inviteeEmail})` : (
                      <span className="font-mono tracking-wider">{inv.code}</span>
                    )}
                  </p>
                  <p className="text-xs text-ink-subtle">
                    {inv.type === 'CODE' && `${inv.usedCount}${inv.maxUses ? `/${inv.maxUses}` : ''}명 참여 · `}
                    {formatRemaining(inv.expiresAt)}
                  </p>
                </div>
                {inv.type === 'CODE' && <CopyButton value={inviteUrl(inv.code)} label="링크" />}
                <Button variant="ghost" className="px-3" onClick={() => revoke.mutate(inv.id)} disabled={revoke.isPending}>
                  회수
                </Button>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </Card>
  )
}

// ---------------------------------------------------------------- 가계부 설정

function BookSettingsCard({ book }: { book: Book }) {
  const invalidate = useInvalidateBook(book.id)
  const isAdmin = book.myRole === 'ADMIN'
  const [name, setName] = useState(book.name)
  const [description, setDescription] = useState(book.description ?? '')
  const [color, setColor] = useState<string | null>(book.color)
  const [error, setError] = useState<string>()

  const save = useMutation({
    mutationFn: () => booksApi.update(book.id, { name: name.trim(), description: description.trim() || null, color }),
    onSuccess: invalidate,
    onError: (e) => setError(toApiError(e).fieldErrorMap.name ?? toApiError(e).message),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    if (!name.trim()) return setError('가계부 이름을 입력해 주세요.')
    save.mutate()
  }

  return (
    <Card title="가계부 정보">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        <TextField
          label="이름"
          maxLength={50}
          value={name}
          disabled={!isAdmin}
          onChange={(e) => {
            setName(e.target.value)
            setError(undefined)
            save.reset()
          }}
          error={error}
          hint={save.isSuccess ? '저장했어요.' : undefined}
          hintTone="success"
        />
        {book.type === 'SHARED' && (
          <>
            <TextField
              label="설명"
              maxLength={255}
              value={description}
              disabled={!isAdmin}
              onChange={(e) => setDescription(e.target.value)}
            />
            {isAdmin && <ColorPicker label="색상" colors={BOOK_COLORS} value={color} onChange={setColor} />}
          </>
        )}
        {isAdmin ? (
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? '저장 중…' : '저장'}
          </Button>
        ) : (
          <p className="text-sm text-ink-subtle">가계부 정보는 관리자만 바꿀 수 있어요.</p>
        )}
      </form>
    </Card>
  )
}

// ---------------------------------------------------------------- 나가기·삭제

function DangerZoneCard({ book }: { book: Book }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const [dialog, setDialog] = useState<'leave' | 'delete' | null>(null)

  const done = () => {
    setDialog(null)
    setCurrentBookId(null)
    void queryClient.invalidateQueries({ queryKey: queryKeys.books.all })
    navigate('/books', { replace: true })
  }
  const leave = useMutation({ mutationFn: () => booksApi.leave(book.id), onSuccess: done })
  const remove = useMutation({ mutationFn: () => booksApi.remove(book.id), onSuccess: done })
  const active = dialog === 'leave' ? leave : remove

  return (
    <Card title="나가기 · 삭제">
      <div className="flex flex-wrap gap-3">
        <Button variant="secondary" onClick={() => setDialog('leave')}>
          가계부 나가기
        </Button>
        {book.myRole === 'ADMIN' && (
          <Button variant="danger" onClick={() => setDialog('delete')}>
            가계부 삭제
          </Button>
        )}
      </div>
      <p className="mt-3 text-sm text-ink-subtle">
        관리자가 나뿐이라면 다른 구성원에게 관리자 권한을 넘긴 뒤 나갈 수 있어요.
      </p>

      <ConfirmDialog
        open={dialog != null}
        title={dialog === 'delete' ? `'${book.name}'을 삭제할까요?` : `'${book.name}'에서 나갈까요?`}
        description={
          dialog === 'delete'
            ? '모든 구성원이 이 가계부를 더 이상 볼 수 없어요. 남아 있는 초대도 모두 무효가 됩니다.'
            : '나가면 이 가계부를 볼 수 없어요. 다시 참여하려면 새 초대가 필요해요. 마지막 구성원이면 가계부가 삭제됩니다.'
        }
        confirmLabel={dialog === 'delete' ? '삭제하기' : '나가기'}
        pending={active.isPending}
        onConfirm={() => active.mutate()}
        onClose={() => {
          setDialog(null)
          leave.reset()
          remove.reset()
        }}
      >
        {active.error && <FormAlert>{toApiError(active.error).message}</FormAlert>}
      </ConfirmDialog>
    </Card>
  )
}
