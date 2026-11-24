import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { categoriesApi } from '@/api/categories'
import { toApiError } from '@/api/client'
import type { Book } from '@/api/books'
import type { Category, TransactionType } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ColorPicker } from '@/components/ui/ColorPicker'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { useScopedBook } from '@/features/books/hooks'
import { useCategories } from '@/features/transactions/hooks'
import { CATEGORY_COLORS, categoryColor } from '@/lib/categoryColor'
import { categoryTree, type CategoryNode } from '@/lib/categoryTree'
import { queryKeys } from '@/lib/queryKeys'

/**
 * 카테고리 관리 (/books/:bookId/categories, D-17·D-40).
 * 직접 만든 카테고리·세부 항목 추가·이름 바꾸기·삭제, 기본 카테고리 숨기기. 관리자(개인 가계부는 본인)만 바꿀 수 있다.
 */
export function CategoriesPage() {
  const book = useScopedBook()
  const canEdit = book.myRole === 'ADMIN'
  const [type, setType] = useState<TransactionType>('EXPENSE')
  const categories = useCategories(book.id)
  const usage = useQuery({ queryKey: queryKeys.books.categoryUsage(book.id), queryFn: () => categoriesApi.usage(book.id) })

  const description = canEdit
    ? `${book.name} · 거래에 고를 카테고리를 정리해요`
    : `${book.name} · 카테고리는 관리자만 바꿀 수 있어요`

  return (
    <>
      <PageHeader title="카테고리" description={description} />
      <div className="space-y-4">
        <SegmentedControl
          label="수입 또는 지출"
          options={[{ value: 'EXPENSE', label: '지출' }, { value: 'INCOME', label: '수입' }] as const}
          value={type}
          onChange={setType}
          className="max-w-xs"
        />
        {(categories.isPending || usage.isPending) && <Card><LoadingState lines={5} /></Card>}
        {(categories.isError || usage.isError) && (
          <Card>
            <ErrorState
              message={toApiError(categories.error ?? usage.error).message}
              onRetry={() => {
                void categories.refetch()
                void usage.refetch()
              }}
            />
          </Card>
        )}
        {categories.data && usage.data && (
          <CategoryManager
            key={type}
            book={book}
            type={type}
            categories={categories.data}
            counts={new Map(usage.data.map((u) => [u.categoryId, u.count]))}
            canEdit={canEdit}
          />
        )}
      </div>
    </>
  )
}

function useInvalidateCategories(bookId: number) {
  const queryClient = useQueryClient()
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.books.categories(bookId) }),
      // 이름·색이 바뀌면 거래·통계·예산 표시도 바뀐다
      queryClient.invalidateQueries({ queryKey: queryKeys.tx.all(bookId) }),
      queryClient.invalidateQueries({ queryKey: ['stats', bookId] }),
      queryClient.invalidateQueries({ queryKey: ['budgets', bookId] }),
      queryClient.invalidateQueries({ queryKey: ['dashboard'] }),
    ])
}

type Editing = { id: number; name: string; color: string | null; child: boolean }

function CategoryManager({
  book,
  type,
  categories,
  counts,
  canEdit,
}: {
  book: Book
  type: TransactionType
  categories: Category[]
  counts: Map<number, number>
  canEdit: boolean
}) {
  const invalidate = useInvalidateCategories(book.id)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [addingChildTo, setAddingChildTo] = useState<number | null>(null)
  const [removing, setRemoving] = useState<Category | null>(null)
  const [cleaning, setCleaning] = useState(false)

  const tree = categoryTree(categories, type)
  const shown = tree.filter((n) => !n.hidden)
  const hidden = tree.filter((n) => n.hidden)
  const countOf = (node: CategoryNode) => (counts.get(node.id) ?? 0) + node.children.reduce((s, c) => s + (counts.get(c.id) ?? 0), 0)
  // 정리 후보: 숨기지 않은 기본 카테고리 중 내가 볼 수 있는 기록이 없고 세부 항목도 없는 것
  const unused = shown.filter((n) => n.system && n.children.length === 0 && countOf(n) === 0)

  const update = useMutation({
    mutationFn: (e: Editing) => categoriesApi.update(book.id, e.id, { name: e.name.trim(), color: e.child ? null : e.color }),
    onSuccess: async () => {
      setEditing(null)
      await invalidate()
    },
  })
  const remove = useMutation({
    mutationFn: (id: number) => categoriesApi.remove(book.id, id),
    onSuccess: async () => {
      setRemoving(null)
      await invalidate()
    },
  })
  const hide = useMutation({
    mutationFn: (ids: number[]) => categoriesApi.hide(book.id, ids),
    onSuccess: async () => {
      setCleaning(false)
      await invalidate()
    },
  })
  const show = useMutation({ mutationFn: (id: number) => categoriesApi.show(book.id, id), onSuccess: invalidate })

  const actionError = update.error ?? (cleaning ? null : hide.error) ?? show.error

  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-[1fr_22rem] lg:items-start">
      <div className="space-y-4">
        <Card
          title={`${type === 'EXPENSE' ? '지출' : '수입'} 카테고리 ${shown.length}개`}
          action={
            canEdit && unused.length > 0 ? (
              <Button variant="secondary" className="h-9 px-3" onClick={() => setCleaning(true)}>
                안 쓴 기본 카테고리 정리
              </Button>
            ) : undefined
          }
        >
          {actionError && <div className="mb-3"><FormAlert>{toApiError(actionError).message}</FormAlert></div>}
          {shown.length === 0 ? (
            <EmptyState title="보이는 카테고리가 없어요" description="숨긴 기본 카테고리를 다시 보이게 하거나 새로 추가해 주세요." />
          ) : (
            <ul className="divide-y divide-line">
              {shown.map((node) => (
                <li key={node.id} className="py-3 first:pt-0 last:pb-0">
                  {editing?.id === node.id ? (
                    <EditForm editing={editing} pending={update.isPending} onChange={setEditing} onSubmit={() => update.mutate(editing)} onCancel={() => setEditing(null)} />
                  ) : (
                    <CategoryRow
                      name={node.name}
                      color={categoryColor(node.name, node.color)}
                      count={countOf(node)}
                      system={node.system}
                      actions={
                        canEdit && (
                          <>
                            <Button variant="ghost" className="h-9 px-2.5" onClick={() => setAddingChildTo(addingChildTo === node.id ? null : node.id)}>
                              세부 추가
                            </Button>
                            {node.system ? (
                              <Button variant="ghost" className="h-9 px-2.5" disabled={hide.isPending} onClick={() => hide.mutate([node.id])}>
                                숨기기
                              </Button>
                            ) : (
                              <>
                                <Button variant="ghost" className="h-9 px-2.5" onClick={() => setEditing({ id: node.id, name: node.name, color: node.color, child: false })}>
                                  수정
                                </Button>
                                <Button variant="ghost" className="h-9 px-2.5" onClick={() => setRemoving(node)}>
                                  삭제
                                </Button>
                              </>
                            )}
                          </>
                        )
                      }
                    />
                  )}

                  {(node.children.length > 0 || addingChildTo === node.id) && (
                    <ul className="mt-2 ml-5 space-y-1 border-l border-line pl-3">
                      {node.children.map((child) => (
                        <li key={child.id}>
                          {editing?.id === child.id ? (
                            <EditForm editing={editing} pending={update.isPending} onChange={setEditing} onSubmit={() => update.mutate(editing)} onCancel={() => setEditing(null)} />
                          ) : (
                            <CategoryRow
                              name={child.name}
                              count={counts.get(child.id) ?? 0}
                              small
                              actions={
                                canEdit && (
                                  <>
                                    <Button variant="ghost" className="h-9 px-2.5" onClick={() => setEditing({ id: child.id, name: child.name, color: null, child: true })}>
                                      수정
                                    </Button>
                                    <Button variant="ghost" className="h-9 px-2.5" onClick={() => setRemoving(child)}>
                                      삭제
                                    </Button>
                                  </>
                                )
                              }
                            />
                          )}
                        </li>
                      ))}
                      {addingChildTo === node.id && (
                        <li>
                          <AddChildForm book={book} parent={node} onDone={() => setAddingChildTo(null)} />
                        </li>
                      )}
                    </ul>
                  )}
                </li>
              ))}
            </ul>
          )}
        </Card>

        {hidden.length > 0 && (
          <Card title={`숨긴 기본 카테고리 ${hidden.length}개`}>
            <p className="mb-3 text-sm text-ink-muted">
              거래를 등록할 때 고르기 목록에서만 빠져요. 이미 기록한 거래·통계는 그대로예요.
            </p>
            <ul className="divide-y divide-line">
              {hidden.map((node) => (
                <li key={node.id} className="py-3 first:pt-0 last:pb-0">
                  <CategoryRow
                    name={node.name}
                    color={categoryColor(node.name, node.color)}
                    count={countOf(node)}
                    system
                    muted
                    actions={
                      canEdit && (
                        <Button variant="ghost" className="h-9 px-2.5" disabled={show.isPending} onClick={() => show.mutate(node.id)}>
                          다시 보이기
                        </Button>
                      )
                    }
                  />
                </li>
              ))}
            </ul>
          </Card>
        )}
      </div>

      {canEdit && <div className="order-first lg:order-none"><AddCategoryCard book={book} type={type} /></div>}

      <ConfirmDialog
        open={removing != null}
        title={`'${removing?.name ?? ''}' 삭제`}
        description={
          removing?.parentId == null && tree.find((n) => n.id === removing?.id)?.children.length
            ? '세부 항목도 함께 삭제돼요. 이미 기록한 거래에는 카테고리 이름이 그대로 남아요.'
            : '이미 기록한 거래에는 카테고리 이름이 그대로 남아요.'
        }
        confirmLabel="삭제"
        pending={remove.isPending}
        onConfirm={() => removing && remove.mutate(removing.id)}
        onClose={() => {
          setRemoving(null)
          remove.reset()
        }}
      >
        {remove.error && <FormAlert>{toApiError(remove.error).message}</FormAlert>}
      </ConfirmDialog>

      <ConfirmDialog
        open={cleaning}
        title="안 쓴 기본 카테고리 정리"
        description="아래 기본 카테고리는 이 가계부에서 기록이 없어요. 고르기 목록에서 숨길까요? 나중에 언제든 다시 보이게 할 수 있어요."
        confirmLabel={`${unused.length}개 숨기기`}
        tone="primary"
        pending={hide.isPending}
        onConfirm={() => hide.mutate(unused.map((n) => n.id))}
        onClose={() => {
          setCleaning(false)
          hide.reset()
        }}
      >
        <div className="flex flex-wrap gap-1.5">
          {unused.map((n) => <Badge key={n.id}>{n.name}</Badge>)}
        </div>
        {book.type === 'SHARED' && (
          <p className="mt-3 text-xs text-ink-subtle">다른 구성원의 &lsquo;나만 보기&rsquo; 거래는 세지 않아요.</p>
        )}
        {hide.error && <div className="mt-3"><FormAlert>{toApiError(hide.error).message}</FormAlert></div>}
      </ConfirmDialog>
    </div>
  )
}

function CategoryRow({
  name,
  color,
  count,
  system,
  small,
  muted,
  actions,
}: {
  name: string
  color?: string
  count: number
  system?: boolean
  small?: boolean
  muted?: boolean
  actions?: ReactNode
}) {
  return (
    <div className="flex min-h-10 items-center gap-3">
      {color ? (
        <span aria-hidden className="size-3 shrink-0 rounded-full" style={{ backgroundColor: color }} />
      ) : (
        <span aria-hidden className="size-1.5 shrink-0 rounded-full bg-ink-subtle" />
      )}
      <div className="min-w-0 flex-1 sm:flex sm:items-center sm:gap-3">
        <p className="flex items-center gap-2">
          <span className={small ? 'truncate text-sm' : muted ? 'truncate font-medium text-ink-muted' : 'truncate font-medium'}>{name}</span>
          {system && <Badge className="shrink-0">기본</Badge>}
        </p>
        <p className="text-xs text-ink-subtle">{count > 0 ? `${count.toLocaleString()}건` : '기록 없음'}</p>
      </div>
      {actions && <div className="flex shrink-0 items-center">{actions}</div>}
    </div>
  )
}

function EditForm({
  editing,
  pending,
  onChange,
  onSubmit,
  onCancel,
}: {
  editing: Editing
  pending: boolean
  onChange: (e: Editing) => void
  onSubmit: () => void
  onCancel: () => void
}) {
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (editing.name.trim()) onSubmit()
  }
  return (
    <form onSubmit={submit} className="space-y-3 rounded-xl bg-canvas p-3">
      <TextField label="이름" maxLength={30} value={editing.name} autoFocus onChange={(e) => onChange({ ...editing, name: e.target.value })} />
      {!editing.child && (
        <ColorPicker label="색" colors={CATEGORY_COLORS} value={editing.color} onChange={(color) => onChange({ ...editing, color })} />
      )}
      <div className="flex justify-end gap-2">
        <Button variant="ghost" onClick={onCancel} disabled={pending}>취소</Button>
        <Button type="submit" disabled={pending || !editing.name.trim()}>{pending ? '저장 중…' : '저장'}</Button>
      </div>
    </form>
  )
}

function AddChildForm({ book, parent, onDone }: { book: Book; parent: CategoryNode; onDone: () => void }) {
  const invalidate = useInvalidateCategories(book.id)
  const [name, setName] = useState('')
  const create = useMutation({
    mutationFn: () => categoriesApi.create(book.id, { type: parent.type, name: name.trim(), parentId: parent.id }),
    onSuccess: async () => {
      setName('')
      await invalidate()
    },
  })
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (name.trim()) create.mutate()
  }
  return (
    <form onSubmit={submit} className="space-y-2 rounded-xl bg-canvas p-3">
      <TextField
        label={`${parent.name} 세부 항목`}
        placeholder={parent.type === 'EXPENSE' ? '예: 외식, 배달' : '예: 성과급'}
        maxLength={30}
        autoFocus
        value={name}
        onChange={(e) => setName(e.target.value)}
        error={create.error ? toApiError(create.error).message : undefined}
      />
      <div className="flex justify-end gap-2">
        <Button variant="ghost" onClick={onDone}>닫기</Button>
        <Button type="submit" disabled={create.isPending || !name.trim()}>{create.isPending ? '추가 중…' : '추가'}</Button>
      </div>
    </form>
  )
}

function AddCategoryCard({ book, type }: { book: Book; type: TransactionType }) {
  const invalidate = useInvalidateCategories(book.id)
  const [name, setName] = useState('')
  const [color, setColor] = useState<string>(CATEGORY_COLORS[0])
  const create = useMutation({
    mutationFn: () => categoriesApi.create(book.id, { type, name: name.trim(), color }),
    onSuccess: async () => {
      setName('')
      await invalidate()
    },
  })
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (name.trim()) create.mutate()
  }
  return (
    <Card title={`${type === 'EXPENSE' ? '지출' : '수입'} 카테고리 추가`}>
      <form onSubmit={submit} className="space-y-4">
        <TextField
          label="이름"
          placeholder={type === 'EXPENSE' ? '예: 육아, 반려동물' : '예: 부수입'}
          maxLength={30}
          value={name}
          onChange={(e) => setName(e.target.value)}
          error={create.error ? toApiError(create.error).message : undefined}
        />
        <ColorPicker label="색" colors={CATEGORY_COLORS} value={color} onChange={setColor} />
        <Button type="submit" fullWidth disabled={create.isPending || !name.trim()}>
          {create.isPending ? '추가 중…' : '추가'}
        </Button>
        <p className="text-xs text-ink-subtle">세부 항목은 목록에서 카테고리 옆 &lsquo;세부 추가&rsquo;로 만들어요.</p>
      </form>
    </Card>
  )
}
