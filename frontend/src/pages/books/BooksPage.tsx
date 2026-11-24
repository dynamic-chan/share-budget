import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { booksApi, invitationsApi, type Book } from '@/api/books'
import { toApiError } from '@/api/client'
import { PageHeader } from '@/components/layout/PageHeader'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ColorPicker } from '@/components/ui/ColorPicker'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { BOOK_COLORS, bookColor, useBooks } from '@/features/books/hooks'
import { formatRemaining } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { useBookStore } from '@/stores/bookStore'

/** 가계부 선택·관리: 내 가계부, 받은 초대, 새 공유 가계부, 초대 코드로 참여 */
export function BooksPage() {
  const [params] = useSearchParams()

  return (
    <>
      <PageHeader title="가계부" description="개인 가계부와 함께 쓰는 공유 가계부를 관리하세요." />
      <div className="space-y-4">
        <ReceivedInvitations />
        <BookList />
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          <CreateBookCard autoFocus={params.get('create') === '1'} />
          <JoinByCodeCard />
        </div>
      </div>
    </>
  )
}

function BookList() {
  const books = useBooks()
  const navigate = useNavigate()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)

  if (books.isPending) return <Card><LoadingState lines={3} /></Card>
  if (books.isError) return <Card><ErrorState message={toApiError(books.error).message} onRetry={() => void books.refetch()} /></Card>

  const open = (book: Book) => {
    setCurrentBookId(book.id)
    navigate(`/books/${book.id}/calendar`)
  }

  return (
    <Card title="내 가계부">
      <ul className="grid grid-cols-1 gap-2 sm:grid-cols-2">
        {books.data.map((book) => (
          <li key={book.id}>
            <button
              type="button"
              onClick={() => open(book)}
              className="lift flex w-full items-center gap-3 rounded-xl bg-surface p-3 text-left ring-1 ring-line"
            >
              <span
                className="grid size-10 shrink-0 place-items-center rounded-xl text-white"
                style={{ backgroundColor: bookColor(book) }}
              >
                <Icon name={book.type === 'SHARED' ? 'users' : 'book'} size={20} />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block truncate font-semibold">{book.name}</span>
                <span className="mt-0.5 flex items-center gap-1.5 text-xs text-ink-muted">
                  {book.type === 'PERSONAL' ? (
                    <Badge tone="personal">개인</Badge>
                  ) : (
                    <>
                      <Badge tone={book.myRole === 'ADMIN' ? 'brand' : 'muted'}>
                        {book.myRole === 'ADMIN' ? '관리자' : '구성원'}
                      </Badge>
                      <span>{book.memberCount}명</span>
                    </>
                  )}
                </span>
              </span>
              <Icon name="chevronDown" size={16} className="-rotate-90 text-ink-subtle" />
            </button>
          </li>
        ))}
      </ul>
    </Card>
  )
}

function ReceivedInvitations() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const received = useQuery({ queryKey: queryKeys.invitations.received(), queryFn: invitationsApi.received })

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.invitations.received() })
    void queryClient.invalidateQueries({ queryKey: queryKeys.books.all })
  }
  const accept = useMutation({
    mutationFn: invitationsApi.accept,
    onSuccess: (book) => {
      refresh()
      setCurrentBookId(book.id)
      navigate(`/books/${book.id}/calendar`)
    },
  })
  const decline = useMutation({ mutationFn: invitationsApi.decline, onSuccess: refresh })

  if (!received.data?.length) return null
  const error = accept.error ?? decline.error

  return (
    <Card title="받은 초대">
      {error && <div className="mb-3"><FormAlert>{toApiError(error).message}</FormAlert></div>}
      <ul className="divide-y divide-line">
        {received.data.map((inv) => (
          <li key={inv.id} className="flex flex-wrap items-center gap-3 py-3 first:pt-0 last:pb-0">
            <div className="min-w-0 flex-1">
              <p className="font-semibold">{inv.bookName}</p>
              <p className="text-sm text-ink-muted">
                {inv.inviterNickname}님의 초대 · {formatRemaining(inv.expiresAt)}
              </p>
            </div>
            <div className="flex gap-2">
              <Button variant="ghost" onClick={() => decline.mutate(inv.code)} disabled={decline.isPending || accept.isPending}>
                거절
              </Button>
              <Button onClick={() => accept.mutate(inv.code)} disabled={decline.isPending || accept.isPending}>
                참여하기
              </Button>
            </div>
          </li>
        ))}
      </ul>
    </Card>
  )
}

function CreateBookCard({ autoFocus }: { autoFocus: boolean }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [color, setColor] = useState<string>(BOOK_COLORS[0])
  const [error, setError] = useState<string>()

  const create = useMutation({
    mutationFn: booksApi.create,
    onSuccess: (book) => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.books.all })
      setCurrentBookId(book.id)
      // 만든 뒤 바로 구성원을 초대할 수 있게 구성원 화면으로
      navigate(`/books/${book.id}/members`)
    },
    onError: (e) => setError(toApiError(e).fieldErrorMap.name ?? toApiError(e).message),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    if (!name.trim()) return setError('가계부 이름을 입력해 주세요.')
    if (name.trim().length > 50) return setError('가계부 이름은 50자 이하로 입력해 주세요.')
    create.mutate({ name: name.trim(), description: description.trim() || null, color })
  }

  return (
    <Card title="새 공유 가계부">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        <TextField
          label="이름"
          placeholder="예: 우리집 생활비, 제주 여행"
          maxLength={50}
          autoFocus={autoFocus}
          value={name}
          onChange={(e) => {
            setName(e.target.value)
            setError(undefined)
          }}
          error={error}
        />
        <TextField
          label="설명 (선택)"
          maxLength={255}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
        <ColorPicker label="색상" colors={BOOK_COLORS} value={color} onChange={setColor} />
        <Button type="submit" disabled={create.isPending}>
          {create.isPending ? '만드는 중…' : '만들고 구성원 초대하기'}
        </Button>
      </form>
    </Card>
  )
}

function JoinByCodeCard() {
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [error, setError] = useState<string>()

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const normalized = code.replace(/[\s-]/g, '').toUpperCase()
    if (normalized.length < 6) return setError('초대 코드를 확인해 주세요.')
    navigate(`/invite/${normalized}`)
  }

  return (
    <Card title="초대 코드로 참여">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        <p className="text-sm text-ink-muted">받은 초대 링크를 열거나, 초대 코드를 입력하세요.</p>
        <TextField
          label="초대 코드"
          placeholder="예: ABCD2345EF"
          autoCapitalize="characters"
          autoComplete="off"
          value={code}
          onChange={(e) => {
            setCode(e.target.value)
            setError(undefined)
          }}
          error={error}
        />
        <Button type="submit" variant="secondary">
          초대 확인하기
        </Button>
      </form>
      <p className="mt-4 text-xs text-ink-subtle">
        개인 가계부는 나만 볼 수 있어요. 함께 쓰려면 <Link to="/books?create=1" className="underline">공유 가계부</Link>를 만드세요.
      </p>
    </Card>
  )
}
