import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type Dispatch, type FormEvent, type SetStateAction } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router'
import type { Book, Member } from '@/api/books'
import { toApiError } from '@/api/client'
import {
  transactionsApi,
  type Category,
  type PaymentMethod,
  type SaveTransactionBody,
  type ShareType,
  type Transaction,
  type TransactionType,
  type Visibility,
} from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { useScopedBook } from '@/features/books/hooks'
import { BudgetHint } from '@/features/transactions/BudgetHint'
import { useCategories, useInvalidateTransactions, useMembers, usePaymentMethods } from '@/features/transactions/hooks'
import { categoryTree } from '@/lib/categoryTree'
import { cn } from '@/lib/cn'
import { formatDay, isValidDate, todayISO } from '@/lib/date'
import { formatAmount } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { parseWon, previewShares, type ShareRow } from '@/lib/shares'
import { useAuthStore } from '@/stores/authStore'

/** 거래 등록(/transactions/new) · 수정(/transactions/:txId/edit) — 참조 데이터를 모두 불러온 뒤 폼을 그린다 */
export function TransactionFormPage() {
  const book = useScopedBook()
  const { txId } = useParams()
  const editingId = txId ? Number(txId) : null
  const shared = book.type === 'SHARED'

  const categories = useCategories(book.id)
  const methods = usePaymentMethods(book.id)
  const members = useMembers(book.id, shared)
  const existing = useQuery({
    queryKey: queryKeys.tx.detail(book.id, editingId ?? 0),
    queryFn: () => transactionsApi.get(book.id, editingId!),
    enabled: editingId != null,
  })

  const queries = [categories, methods, ...(shared ? [members] : []), ...(editingId ? [existing] : [])]
  const failed = queries.find((q) => q.isError)
  const title = editingId ? '거래 수정' : '거래 등록'

  if (failed) {
    return (
      <>
        <PageHeader title={title} />
        <Card><ErrorState message={toApiError(failed.error).message} onRetry={() => queries.forEach((q) => void q.refetch())} /></Card>
      </>
    )
  }
  if (queries.some((q) => q.isPending)) {
    return (
      <>
        <PageHeader title={title} />
        <Card><LoadingState lines={6} /></Card>
      </>
    )
  }
  if (existing.data && !existing.data.editable) {
    return (
      <>
        <PageHeader title={title} />
        <Card>
          <EmptyState
            title={existing.data.locked ? '정산에 포함된 거래예요' : '수정할 수 없는 거래예요'}
            description={existing.data.locked ? '정산을 취소한 뒤 수정할 수 있어요.' : '작성자 또는 관리자만 수정할 수 있어요.'}
          />
        </Card>
      </>
    )
  }

  return (
    <TransactionForm
      key={existing.data?.id ?? 'new'}
      book={book}
      categories={categories.data!}
      methods={methods.data!}
      members={members.data ?? []}
      existing={existing.data}
    />
  )
}

interface FormState {
  type: TransactionType
  visibility: Visibility
  amount: string
  title: string
  date: string
  categoryId: number | null
  paymentMethodId: number | null
  payerId: number
  shareType: ShareType
  /** 부담자로 선택된 사용자 → 입력값(비율 또는 금액 문자열) */
  shares: Map<number, string>
  memo: string
}

type Errors = Partial<Record<'amount' | 'title' | 'date' | 'shares' | 'form', string>>

function initialState(existing: Transaction | undefined, members: Member[], myId: number, date: string | null): FormState {
  if (existing) {
    return {
      type: existing.type,
      visibility: existing.visibility,
      amount: existing.amount.toLocaleString('ko-KR'),
      title: existing.title,
      date: existing.transactionDate,
      categoryId: existing.category?.id ?? null,
      paymentMethodId: existing.paymentMethod?.id ?? null,
      payerId: existing.payer.userId,
      shareType: existing.shareType ?? 'EQUAL',
      shares: new Map(existing.shares.map((s) => [
        s.userId,
        existing.shareType === 'RATIO' ? String(s.ratio ?? '') : existing.shareType === 'AMOUNT' ? String(s.amount) : '',
      ])),
      memo: existing.memo ?? '',
    }
  }
  return {
    type: 'EXPENSE',
    visibility: 'BOOK',
    amount: '',
    title: '',
    date: date ?? todayISO(),
    categoryId: null,
    paymentMethodId: null,
    payerId: myId,
    shareType: 'EQUAL',
    shares: new Map((members.length ? members : [{ userId: myId }]).map((m) => [m.userId, ''])),
    memo: '',
  }
}

function TransactionForm({
  book,
  categories,
  methods,
  members,
  existing,
}: {
  book: Book
  categories: Category[]
  methods: PaymentMethod[]
  members: Member[]
  existing?: Transaction
}) {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const myId = useAuthStore((s) => s.user!.id)
  const invalidate = useInvalidateTransactions(book.id)
  const shared = book.type === 'SHARED'
  const queryDate = params.get('date')
  const [form, setForm] = useState<FormState>(() =>
    initialState(existing, members, myId, isValidDate(queryDate) ? queryDate : null),
  )
  const [errors, setErrors] = useState<Errors>({})
  /** "같은 날 계속 등록" 으로 방금 저장한 거래 안내 */
  const [notice, setNotice] = useState<string | null>(null)

  const set =<K extends keyof FormState>(key: K, value: FormState[K]) => {
    setForm((f) => ({ ...f, [key]: value }))
    setErrors((e) => ({ ...e, [key]: undefined, form: undefined }))
  }

  const amount = parseWon(form.amount)
  const showShares = shared && form.visibility === 'BOOK' && form.type === 'EXPENSE'
  const shareRows: ShareRow[] = [...form.shares.entries()].map(([userId, raw]) => ({
    userId,
    ratio: form.shareType === 'RATIO' ? Number(raw || 0) : undefined,
    amount: form.shareType === 'AMOUNT' ? (parseWon(raw) ?? 0) : undefined,
  }))
  const preview = showShares && amount ? previewShares(amount, form.shareType, form.payerId, shareRows) : null
  // 남은 예산 안내용 내 부담액 (공유 지출만, 나눌 수 없는 상태면 null)
  const myShare = !showShares ? null : preview?.ok ? (preview.amounts.get(myId) ?? 0) : null

  const save = useMutation({
    mutationFn: ({ body }: { body: SaveTransactionBody; again: boolean }) =>
      existing ? transactionsApi.update(book.id, existing.id, body) : transactionsApi.create(book.id, body),
    onSuccess: (tx, { again }) => {
      void invalidate()
      if (!again) {
        navigate(`/books/${book.id}/transactions/${tx.id}`, { replace: true })
        return
      }
      // 같은 날 계속 등록: 날짜·구분·카테고리·결제자 등은 그대로 두고 금액·거래명·메모만 비운다
      setForm((f) => ({
        ...f,
        amount: '',
        title: '',
        memo: '',
        shares: f.shareType === 'AMOUNT' ? new Map([...f.shares.keys()].map((id) => [id, ''])) : f.shares,
      }))
      setErrors({})
      setNotice(`‘${tx.title}’ 저장했어요. ${formatDay(tx.transactionDate)} 거래를 이어서 입력하세요.`)
      navigate(`/books/${book.id}/transactions/new?date=${tx.transactionDate}`, { replace: true })
      window.scrollTo({ top: 0 })
      document.getElementById('amount')?.focus()
    },
    onError: (e) => {
      const error = toApiError(e)
      const fields = error.fieldErrorMap
      if (error.code === 'CONCURRENT_MODIFICATION') {
        setErrors({ form: '다른 사람이 먼저 이 거래를 수정했어요. 상세 화면에서 최신 내용을 확인한 뒤 다시 수정해 주세요.' })
      } else if (['SHARE_AMOUNT_MISMATCH', 'SHARE_RATIO_MISMATCH', 'INVALID_SHARES', 'INVALID_PARTICIPANT'].includes(error.code)) {
        setErrors({ shares: error.message })
      } else if (error.code === 'INVALID_AMOUNT') {
        setErrors({ amount: error.message })
      } else {
        setErrors({ title: fields.title, amount: fields.amount, date: fields.transactionDate, form: Object.keys(fields).length ? undefined : error.message })
      }
    },
  })

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    // 어느 버튼으로 제출했는지 (엔터 키 제출은 기본 "등록")
    const again = !existing && (event.nativeEvent as SubmitEvent).submitter?.getAttribute('name') === 'again'
    setNotice(null)
    const next: Errors = {}
    if (!amount || amount < 1 || amount > 1_000_000_000) next.amount = '금액은 1원 이상 10억 원 이하로 입력해 주세요.'
    if (!form.title.trim()) next.title = '거래명을 입력해 주세요.'
    if (!isValidDate(form.date)) next.date = '날짜를 입력해 주세요.'
    if (preview && !preview.ok) next.shares = preview.message
    setErrors(next)
    if (Object.keys(next).length) return

    const body: SaveTransactionBody = {
      type: form.type,
      visibility: shared ? form.visibility : 'PRIVATE',
      title: form.title.trim(),
      amount: amount!,
      transactionDate: form.date,
      categoryId: form.categoryId,
      paymentMethodId: form.paymentMethodId,
      payerId: shared && form.visibility === 'BOOK' ? form.payerId : null,
      memo: form.memo.trim() || null,
      version: existing?.version,
    }
    if (showShares) {
      body.shareType = form.shareType
      body.shares = shareRows.map((r) => ({ userId: r.userId, ratio: r.ratio, amount: r.amount }))
    }
    save.mutate({ body, again })
  }

  // 숨긴 기본 카테고리는 빼되, 지금 고른 값(수정 중인 거래의 기존 카테고리)은 남긴다 (D-40)
  const tree = categoryTree(categories, form.type, { pickable: true, keepId: form.categoryId })
  const selectedTop = tree.find((n) => n.id === form.categoryId || n.children.some((c) => c.id === form.categoryId))
  const cancelHref = existing ? `/books/${book.id}/transactions/${existing.id}` : `/books/${book.id}/transactions`

  return (
    <>
      <PageHeader title={existing ? '거래 수정' : '거래 등록'} description={book.name} />
      <form noValidate onSubmit={onSubmit} className="grid grid-cols-1 gap-4 lg:grid-cols-[1fr_22rem]">
        <Card className="space-y-5">
          {errors.form && <FormAlert>{errors.form}</FormAlert>}
          {notice && <FormAlert tone="info">{notice}</FormAlert>}

          <SegmentedControl
            label="수입 또는 지출"
            options={[{ value: 'EXPENSE', label: '지출' }, { value: 'INCOME', label: '수입' }] as const}
            value={form.type}
            onChange={(type) => setForm((f) => ({ ...f, type, categoryId: null }))}
          />

          <AmountField value={form.amount} onChange={(v) => set('amount', v)} error={errors.amount} type={form.type} />

          <TextField label="거래명" maxLength={100} placeholder="예: 마트 장보기" value={form.title} onChange={(e) => set('title', e.target.value)} error={errors.title} />
          <TextField label="날짜" type="date" value={form.date} onChange={(e) => set('date', e.target.value)} error={errors.date} />

          <fieldset>
            <legend className="mb-2 text-sm font-medium">카테고리</legend>
            <div className="flex flex-wrap gap-2">
              {tree.map((c) => {
                const active = selectedTop?.id === c.id
                return (
                  <button
                    key={c.id}
                    type="button"
                    aria-pressed={active}
                    onClick={() => set('categoryId', active ? null : c.id)}
                    className={cn(
                      'h-10 rounded-full px-3.5 text-sm font-medium ring-1 transition-colors',
                      active ? 'bg-accent text-on-accent ring-accent' : 'bg-surface text-ink ring-line hover:bg-canvas',
                    )}
                  >
                    {c.name}
                  </button>
                )
              })}
            </div>
            {selectedTop && selectedTop.children.length > 0 && (
              <div className="mt-3 rounded-xl bg-canvas p-3">
                <p className="mb-2 text-xs text-ink-muted">{selectedTop.name} 세부 항목 (선택)</p>
                <div className="flex flex-wrap gap-2">
                  {selectedTop.children.map((c) => {
                    const active = form.categoryId === c.id
                    return (
                      <button
                        key={c.id}
                        type="button"
                        aria-pressed={active}
                        onClick={() => set('categoryId', active ? selectedTop.id : c.id)}
                        className={cn(
                          'h-9 rounded-full px-3 text-sm ring-1 transition-colors',
                          active ? 'bg-accent-soft font-medium text-accent-strong ring-accent' : 'bg-surface text-ink ring-line hover:bg-canvas',
                        )}
                      >
                        {c.name}
                      </button>
                    )
                  })}
                </div>
              </div>
            )}
          </fieldset>

          <BudgetHint
            book={book}
            categories={categories}
            type={form.type}
            visibility={shared ? form.visibility : 'BOOK'}
            date={form.date}
            categoryId={form.categoryId}
            amount={amount}
            myShare={myShare}
            myId={myId}
            existing={existing}
          />

          <label className="block text-sm">
            <span className="mb-1.5 block font-medium">결제 수단</span>
            <select
              value={form.paymentMethodId ?? ''}
              onChange={(e) => set('paymentMethodId', e.target.value ? Number(e.target.value) : null)}
              className="h-12 w-full rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
            >
              <option value="">선택 안 함</option>
              {methods.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
            </select>
          </label>

          <label className="block text-sm">
            <span className="mb-1.5 block font-medium">메모</span>
            <textarea
              rows={3}
              maxLength={500}
              value={form.memo}
              onChange={(e) => set('memo', e.target.value)}
              className="w-full rounded-xl bg-surface p-3 text-base ring-1 ring-line sm:text-sm"
            />
          </label>
        </Card>

        <div className="space-y-4">
          {shared && (
            <Card title="공유 설정">
              <SegmentedControl
                label="공개 범위"
                options={[{ value: 'BOOK', label: '함께 보기' }, { value: 'PRIVATE', label: '나만 보기' }] as const}
                value={form.visibility}
                onChange={(v) => set('visibility', v)}
              />
              <p className="mt-2 text-xs text-ink-muted">
                {form.visibility === 'PRIVATE'
                  ? '나만 볼 수 있어요. 다른 구성원의 목록·통계·정산에 포함되지 않아요.'
                  : '이 가계부의 모든 구성원이 볼 수 있어요.'}
              </p>

              {form.visibility === 'BOOK' && (
                <label className="mt-4 block text-sm">
                  <span className="mb-1.5 block font-medium">{form.type === 'INCOME' ? '받은 사람' : '결제한 사람'}</span>
                  <select
                    value={form.payerId}
                    onChange={(e) => set('payerId', Number(e.target.value))}
                    className="h-12 w-full rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
                  >
                    {members.map((m) => <option key={m.userId} value={m.userId}>{m.nickname}{m.me ? ' (나)' : ''}</option>)}
                  </select>
                </label>
              )}
            </Card>
          )}

          {showShares && (
            <SharesEditor
              members={members}
              form={form}
              setForm={setForm}
              preview={preview}
              error={errors.shares}
              clearError={() => setErrors((e) => ({ ...e, shares: undefined }))}
            />
          )}

          <div className="flex gap-2">
            <ButtonLink to={cancelHref} variant="secondary" size="lg" className="flex-1">취소</ButtonLink>
            <Button type="submit" size="lg" className="flex-[2]" disabled={save.isPending}>
              {save.isPending ? '저장 중…' : existing ? '수정 완료' : '등록'}
            </Button>
          </div>
          {!existing && (
            <Button type="submit" name="again" variant="secondary" size="lg" fullWidth disabled={save.isPending}>
              <Icon name="plus" size={18} />
              저장하고 같은 날 계속 등록
            </Button>
          )}
        </div>
      </form>
    </>
  )
}

function AmountField({ value, onChange, error, type }: { value: string; onChange: (v: string) => void; error?: string; type: TransactionType }) {
  return (
    <div>
      <label htmlFor="amount" className="mb-1.5 block text-sm font-medium">금액</label>
      <div className={cn('flex items-center rounded-xl bg-surface px-4 ring-1 focus-within:ring-2', error ? 'ring-expense' : 'ring-line focus-within:ring-accent-strong')}>
        <input
          id="amount"
          inputMode="numeric"
          autoComplete="off"
          placeholder="0"
          value={value}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? 'amount-error' : undefined}
          onChange={(e) => {
            const n = parseWon(e.target.value)
            onChange(n == null ? '' : n.toLocaleString('ko-KR'))
          }}
          className={cn('h-14 w-full bg-transparent text-right text-2xl font-bold tabular-nums outline-none', type === 'INCOME' ? 'text-income' : 'text-expense')}
        />
        <span className="ml-2 text-lg font-semibold text-ink-muted">원</span>
      </div>
      {error && <p id="amount-error" className="mt-1.5 text-[13px] text-expense">{error}</p>}
    </div>
  )
}

const SHARE_TYPE_OPTIONS = [
  { value: 'EQUAL', label: '1/N' },
  { value: 'RATIO', label: '비율' },
  { value: 'AMOUNT', label: '금액' },
] as const

function SharesEditor({
  members,
  form,
  setForm,
  preview,
  error,
  clearError,
}: {
  members: Member[]
  form: FormState
  setForm: Dispatch<SetStateAction<FormState>>
  preview: ReturnType<typeof previewShares> | null
  error?: string
  clearError: () => void
}) {
  const toggle = (userId: number) => {
    clearError()
    setForm((f) => {
      const shares = new Map(f.shares)
      if (shares.has(userId)) shares.delete(userId)
      else shares.set(userId, '')
      return { ...f, shares }
    })
  }
  const setValue = (userId: number, value: string) => {
    clearError()
    setForm((f) => ({ ...f, shares: new Map(f.shares).set(userId, value) }))
  }

  return (
    <Card title="누가 부담하나요?">
      <SegmentedControl
        label="부담 방식"
        options={SHARE_TYPE_OPTIONS}
        value={form.shareType}
        onChange={(shareType) => {
          clearError()
          setForm((f) => ({ ...f, shareType, shares: new Map([...f.shares.keys()].map((k) => [k, ''])) }))
        }}
      />
      <ul className="mt-3 divide-y divide-line">
        {members.map((m) => {
          const selected = form.shares.has(m.userId)
          const computed = preview?.ok ? preview.amounts.get(m.userId) : undefined
          return (
            <li key={m.userId} className="flex items-center gap-2 py-2">
              <label className="flex min-h-11 min-w-0 flex-1 cursor-pointer items-center gap-2.5">
                <input type="checkbox" checked={selected} onChange={() => toggle(m.userId)} className="size-5 accent-[var(--color-accent-strong)]" />
                <span className="truncate text-sm font-medium">{m.nickname}{m.me ? ' (나)' : ''}</span>
              </label>
              {selected && form.shareType !== 'EQUAL' && (
                <span className="flex items-center gap-1">
                  <input
                    inputMode="decimal"
                    aria-label={`${m.nickname} ${form.shareType === 'RATIO' ? '비율' : '금액'}`}
                    value={form.shares.get(m.userId) ?? ''}
                    onChange={(e) => setValue(m.userId, e.target.value.replace(/[^\d.]/g, ''))}
                    className="h-10 w-24 rounded-lg bg-surface px-2 text-right text-base tabular-nums ring-1 ring-line sm:text-sm"
                  />
                  <span className="text-xs text-ink-muted">{form.shareType === 'RATIO' ? '%' : '원'}</span>
                </span>
              )}
              {selected && computed != null && (
                <span className="w-24 text-right text-sm font-semibold tabular-nums">{formatAmount(computed)}</span>
              )}
            </li>
          )
        })}
      </ul>
      {(error ?? (preview && !preview.ok ? preview.message : null)) && (
        <p role="alert" className="mt-2 text-[13px] text-expense">{error ?? (preview && !preview.ok ? preview.message : '')}</p>
      )}
      <p className="mt-2 text-xs text-ink-subtle">원 단위로 나누고 남는 금액은 결제한 사람이 부담해요.</p>
    </Card>
  )
}
