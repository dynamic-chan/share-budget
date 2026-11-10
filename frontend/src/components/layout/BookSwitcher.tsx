import { useEffect, useId, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import type { Book } from '@/api/books'
import { Icon } from '@/components/ui/Icon'
import { bookColor, useCurrentBook } from '@/features/books/hooks'
import { cn } from '@/lib/cn'
import { useBookStore } from '@/stores/bookStore'

/**
 * 가계부 전환. 개인 / 공유 가계부를 구분해서 보여준다.
 * 가계부 화면(/books/:id/...)에서 전환하면 같은 메뉴의 다른 가계부로 이동한다.
 */
export function BookSwitcher({ compact = false }: { compact?: boolean }) {
  const [open, setOpen] = useState(false)
  const { book, books } = useCurrentBook()
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const navigate = useNavigate()
  const location = useLocation()
  const rootRef = useRef<HTMLDivElement>(null)
  const menuId = useId()

  useEffect(() => {
    if (!open) return
    const onPointer = (e: PointerEvent) => {
      if (!rootRef.current?.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('pointerdown', onPointer)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('pointerdown', onPointer)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const select = (target: Book) => {
    setCurrentBookId(target.id)
    setOpen(false)
    const match = location.pathname.match(/^\/books\/\d+(?:\/([^/]+))?/)
    if (match) navigate(`/books/${target.id}/${match[1] ?? 'calendar'}`)
    else if (location.pathname === '/books') navigate(`/books/${target.id}/calendar`)
  }

  const personal = books.data?.filter((b) => b.type === 'PERSONAL') ?? []
  const shared = books.data?.filter((b) => b.type === 'SHARED') ?? []

  return (
    <div ref={rootRef} className={cn('relative', compact ? 'min-w-0 flex-1' : 'w-full')}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={menuId}
        className={cn(
          'flex w-full items-center gap-3 rounded-xl text-left transition-colors hover:bg-canvas',
          compact ? 'px-2 py-1.5' : 'px-3 py-2.5 ring-1 ring-line',
        )}
      >
        <span
          className="grid size-8 shrink-0 place-items-center rounded-lg text-white"
          style={{ backgroundColor: book ? bookColor(book) : 'var(--color-ink-subtle)' }}
        >
          <Icon name={book?.type === 'SHARED' ? 'users' : 'book'} size={17} />
        </span>
        <span className="min-w-0 flex-1">
          {!compact && (
            <span className="block text-[11px] font-medium text-ink-subtle">
              {book?.type === 'SHARED' ? '공유 가계부' : '개인 가계부'}
            </span>
          )}
          <span className="block truncate text-sm font-semibold text-ink">
            {books.isPending ? '불러오는 중…' : (book?.name ?? '가계부 선택')}
          </span>
        </span>
        <Icon name="chevronDown" size={16} className={cn('text-ink-subtle transition-transform', open && 'rotate-180')} />
      </button>

      {open && (
        <div
          id={menuId}
          role="menu"
          className="absolute top-full right-0 left-0 z-40 mt-2 max-h-[70dvh] min-w-64 overflow-y-auto rounded-card bg-surface p-2 shadow-xl ring-1 ring-line"
        >
          <BookGroup title="개인" books={personal} currentId={book?.id} onSelect={select} />
          <BookGroup title="공유 가계부" books={shared} currentId={book?.id} onSelect={select} empty="참여 중인 공유 가계부가 없어요" />
          <div className="mt-1 border-t border-line pt-1">
            <Link
              to="/books?create=1"
              role="menuitem"
              onClick={() => setOpen(false)}
              className="flex h-11 items-center gap-2 rounded-lg px-3 text-sm font-semibold text-accent-strong hover:bg-canvas"
            >
              <Icon name="plus" size={18} /> 새 공유 가계부
            </Link>
            <Link
              to="/books"
              role="menuitem"
              onClick={() => setOpen(false)}
              className="flex h-11 items-center gap-2 rounded-lg px-3 text-sm text-ink-muted hover:bg-canvas"
            >
              <Icon name="settings" size={18} /> 가계부 관리 · 초대 코드 입력
            </Link>
          </div>
        </div>
      )}
    </div>
  )
}

function BookGroup({
  title,
  books,
  currentId,
  onSelect,
  empty,
}: {
  title: string
  books: Book[]
  currentId?: number
  onSelect: (book: Book) => void
  empty?: string
}) {
  return (
    <div className="py-1">
      <p className="px-3 py-1.5 text-[11px] font-semibold tracking-wide text-ink-subtle">{title}</p>
      {books.length === 0 && empty && <p className="px-3 pb-2 text-sm text-ink-subtle">{empty}</p>}
      {books.map((b) => (
        <button
          key={b.id}
          type="button"
          role="menuitemradio"
          aria-checked={b.id === currentId}
          onClick={() => onSelect(b)}
          className="flex h-11 w-full items-center gap-3 rounded-lg px-3 text-left hover:bg-canvas"
        >
          <span className="size-2.5 shrink-0 rounded-full" style={{ backgroundColor: bookColor(b) }} />
          <span className="min-w-0 flex-1 truncate text-sm font-medium">{b.name}</span>
          {b.type === 'SHARED' && <span className="text-xs text-ink-subtle">{b.memberCount}명</span>}
          {b.id === currentId && <Icon name="check" size={16} className="text-accent-strong" />}
        </button>
      ))}
    </div>
  )
}
