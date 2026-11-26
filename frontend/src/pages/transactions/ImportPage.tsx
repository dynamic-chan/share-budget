import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState, type ChangeEvent, type ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { toApiError } from '@/api/client'
import {
  importsApi,
  MAX_IMPORT_BYTES,
  MAX_IMPORT_ROWS,
  MAX_IMPORT_TEXT,
  type ImportBatch,
  type ImportOptions,
  type ImportPreview,
  type ImportPreviewRow,
  type ImportRowStatus,
  type ImportSource,
} from '@/api/imports'
import type { Category, Visibility } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCategories, useInvalidateTransactions, usePaymentMethods } from '@/features/transactions/hooks'
import { cn } from '@/lib/cn'
import { formatDay } from '@/lib/date'
import { formatDate } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { clearSharedText } from '@/lib/sharedText'
import { categoryOptions } from '@/lib/categoryTree'

const ACCEPT = '.xlsx,.xls,.csv,.txt,.htm,.html'
const SELECTABLE: ImportRowStatus[] = ['READY', 'DUPLICATE', 'CANCELLED']
const STATUS_BADGE: Partial<Record<ImportRowStatus, { label: string; tone: 'muted' | 'danger' }>> = {
  DUPLICATE: { label: '중복 의심', tone: 'danger' },
  CANCELLED: { label: '취소·환불', tone: 'muted' },
  IMPORTED: { label: '이미 가져옴', tone: 'muted' },
  INVALID: { label: '읽지 못함', tone: 'danger' },
}
const selectClass = 'h-11 min-w-0 rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm'

interface Pick {
  selected: boolean
  categoryId: number | null
  visibility: Visibility
}

const SOURCES = [
  { value: 'FILE', label: '명세서 파일' },
  { value: 'TEXT', label: '결제 문자' },
] as const

/** 공유받은 결제 문자 (/share → 이 화면). 주소가 아니라 화면 이동 상태로만 넘긴다 */
export interface ImportLocationState {
  sharedText?: string
}

/**
 * 카드·은행 명세서·결제 문자 가져오기 (/books/:bookId/import, D-35·D-36·D-54).
 * 파일 고르기 또는 문자 붙여넣기 → 서버가 읽은 미리보기 확인(파일은 열 자동 인식, 안 되면 직접 고르기)
 * → 고른 줄만 등록 → 필요하면 통째로 되돌리기.
 * 파일·문자 원문은 서버에 남지 않고, 등록되는 것은 고른 줄의 날짜·내용·금액뿐이다.
 */
export function ImportPage() {
  const book = useScopedBook()
  const location = useLocation()
  const navigate = useNavigate()
  const sharedText = (location.state as ImportLocationState | null)?.sharedText ?? null
  const shared = book.type === 'SHARED'
  const categories = useCategories(book.id)
  const paymentMethods = usePaymentMethods(book.id)
  const invalidateTransactions = useInvalidateTransactions(book.id)
  const queryClient = useQueryClient()

  const [source, setSource] = useState<ImportSource>(sharedText ? 'TEXT' : 'FILE')
  const [text, setText] = useState(sharedText ?? '')
  const [previewSource, setPreviewSource] = useState<ImportSource>('FILE')
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState<string | null>(null)
  const [preview, setPreview] = useState<ImportPreview | null>(null)
  const [picks, setPicks] = useState<Record<number, Pick>>({})
  const [paymentMethodId, setPaymentMethodId] = useState<number | null>(null)
  const [mappingOpen, setMappingOpen] = useState(false)
  const [result, setResult] = useState<{ created: number; skipped: number } | null>(null)

  const previewMutation = useMutation({
    mutationFn: ({ target, options }: { target: File; options: ImportOptions }) =>
      importsApi.preview(book.id, target, options),
    onSuccess: (data) => {
      setPreviewSource('FILE')
      setPreview(data)
      setPicks(initialPicks(data.rows, shared))
      setMappingOpen(!data.mapping)
    },
  })

  const textMutation = useMutation({
    mutationFn: (value: string) => importsApi.previewText(book.id, value),
    onSuccess: (data) => {
      setPreviewSource('TEXT')
      setPreview(data)
      setPicks(initialPicks(data.rows, shared))
      setMappingOpen(false)
    },
  })
  const { mutate: readText } = textMutation

  // 공유받은 문자는 바로 읽고, 뒤로 가기·새로 고침 때 다시 읽지 않도록 화면 이동 상태를 지운다
  useEffect(() => {
    if (!sharedText) return
    clearSharedText()
    readText(sharedText)
    navigate(location.pathname, { replace: true, state: null })
  }, [sharedText, readText, navigate, location.pathname])

  const commitMutation = useMutation({
    mutationFn: () => {
      const rows = (preview?.rows ?? []).flatMap((r) => {
        const pick = picks[r.rowNumber]
        if (!pick?.selected || !r.date || r.amount == null) return []
        return [
          {
            rowNumber: r.rowNumber,
            transactionDate: r.date,
            title: r.title,
            amount: r.amount,
            type: r.type,
            occurrence: r.occurrence,
            visibility: shared ? pick.visibility : ('PRIVATE' as const),
            categoryId: pick.categoryId,
          },
        ]
      })
      return importsApi.commit(book.id, {
        source: previewSource,
        fileName: previewSource === 'FILE' ? (preview?.fileName ?? null) : null,
        paymentMethodId,
        rows,
      })
    },
    onSuccess: (data) => {
      setResult({ created: data.created, skipped: data.skipped })
      reset()
      void invalidateTransactions()
      void queryClient.invalidateQueries({ queryKey: queryKeys.imports(book.id) })
    },
  })

  const reset = () => {
    setFile(null)
    setText('')
    setPreview(null)
    setPicks({})
    setMappingOpen(false)
    previewMutation.reset()
    textMutation.reset()
  }

  const changeSource = (next: ImportSource) => {
    setSource(next)
    setResult(null)
    setFileError(null)
    setPreview(null)
    setPicks({})
    setMappingOpen(false)
    previewMutation.reset()
    textMutation.reset()
    commitMutation.reset()
  }

  const showPreview = !!preview && (previewSource === 'TEXT' || (!!preview.mapping && !mappingOpen))

  const onFile = (event: ChangeEvent<HTMLInputElement>) => {
    const chosen = event.target.files?.[0]
    event.target.value = '' // 같은 파일을 다시 골라도 변경으로 인식
    if (!chosen) return
    setResult(null)
    commitMutation.reset()
    if (chosen.size > MAX_IMPORT_BYTES) {
      setFileError('5MB 이하 파일만 가져올 수 있어요. 기간을 나눠서 내려받아 주세요.')
      return
    }
    setFileError(null)
    setFile(chosen)
    setPreview(null)
    previewMutation.mutate({ target: chosen, options: {} })
  }

  const rerun = (options: ImportOptions) => {
    if (file) previewMutation.mutate({ target: file, options })
  }

  const selectedCount = preview?.rows.filter((r) => picks[r.rowNumber]?.selected).length ?? 0

  return (
    <>
      <PageHeader title="내역 가져오기" description="카드사·은행 내역 파일이나 결제 문자를 한 번에 등록해요." />

      <SegmentedControl label="가져올 내용" options={SOURCES} value={source} onChange={changeSource} className="mb-4 sm:w-80" />

      {result && (
        <div className="mb-4">
          <FormAlert tone="info">
            {result.created}건을 가져왔어요.
            {result.skipped > 0 && ` 이미 가져온 ${result.skipped}건은 건너뛰었어요.`}{' '}
            <ButtonLink to={`/books/${book.id}/transactions`} variant="ghost" className="-my-2 h-9 px-2 text-accent-strong">
              거래 내역 보기
            </ButtonLink>
          </FormAlert>
        </div>
      )}

      {source === 'FILE' ? (
        <UploadCard
          file={file}
          pending={previewMutation.isPending}
          error={fileError ?? (previewMutation.isError ? toApiError(previewMutation.error).message : null)}
          onFile={onFile}
        />
      ) : (
        <TextCard
          text={text}
          onChange={setText}
          pending={textMutation.isPending}
          error={textMutation.isError ? toApiError(textMutation.error).message : null}
          onRead={() => {
            setResult(null)
            commitMutation.reset()
            textMutation.mutate(text)
          }}
        />
      )}

      {preview && previewSource === 'FILE' && mappingOpen && (
        <MappingEditor
          key={`${preview.sheet}:${preview.headerRow}`}
          preview={preview}
          pending={previewMutation.isPending}
          onRerun={rerun}
          onCancel={preview.mapping ? () => setMappingOpen(false) : undefined}
        />
      )}

      {preview && showPreview && (
        <PreviewList
          preview={preview}
          unit={previewSource === 'TEXT' ? '문자' : '줄'}
          shared={shared}
          categories={categories.data ?? []}
          picks={picks}
          onPick={(rowNumber, change) =>
            setPicks((prev) => {
              const current = prev[rowNumber]
              return current ? { ...prev, [rowNumber]: { ...current, ...change } } : prev
            })
          }
          onPickAll={(change, filter) =>
            setPicks((prev) => {
              const next = { ...prev }
              for (const r of preview.rows) {
                const current = next[r.rowNumber]
                if (current && filter(r)) next[r.rowNumber] = { ...current, ...change }
              }
              return next
            })
          }
          onEditMapping={previewSource === 'FILE' ? () => setMappingOpen(true) : undefined}
        >
          <label className="flex flex-col gap-1.5 text-sm font-medium sm:flex-row sm:items-center sm:gap-3">
            <span className="shrink-0">결제수단 (모든 줄)</span>
            <select
              value={paymentMethodId ?? ''}
              onChange={(e) => setPaymentMethodId(e.target.value ? Number(e.target.value) : null)}
              className={cn(selectClass, 'w-full sm:w-56')}
            >
              <option value="">선택 안 함</option>
              {paymentMethods.data?.map((p) => (
                <option key={p.id} value={p.id}>{p.name}</option>
              ))}
            </select>
          </label>
        </PreviewList>
      )}

      {showPreview && (
        <div className="sticky bottom-[calc(4.75rem+env(safe-area-inset-bottom))] z-10 mt-4 lg:bottom-4">
          {commitMutation.isError && (
            <div className="mb-2">
              <FormAlert>{toApiError(commitMutation.error).message}</FormAlert>
            </div>
          )}
          <div className="flex items-center gap-3 rounded-card bg-surface p-3 shadow-card ring-1 ring-line">
            <p className="min-w-0 flex-1 text-sm text-ink-muted">
              {selectedCount > MAX_IMPORT_ROWS
                ? `한 번에 ${MAX_IMPORT_ROWS}건까지 가져올 수 있어요.`
                : shared
                  ? '결제자는 나, 공유 거래는 구성원 모두 똑같이 나눠요.'
                  : '고른 줄만 거래로 등록해요.'}
            </p>
            <Button variant="ghost" onClick={reset} disabled={commitMutation.isPending}>
              취소
            </Button>
            <Button
              onClick={() => commitMutation.mutate()}
              disabled={selectedCount === 0 || selectedCount > MAX_IMPORT_ROWS || commitMutation.isPending}
            >
              {commitMutation.isPending ? '가져오는 중…' : `${selectedCount}건 가져오기`}
            </Button>
          </div>
        </div>
      )}

      <HistoryCard bookId={book.id} />
    </>
  )
}

function initialPicks(rows: ImportPreviewRow[], shared: boolean): Record<number, Pick> {
  const picks: Record<number, Pick> = {}
  for (const r of rows) {
    if (!SELECTABLE.includes(r.status)) continue
    picks[r.rowNumber] = {
      selected: r.status === 'READY',
      categoryId: r.suggestedCategoryId,
      visibility: shared ? 'BOOK' : 'PRIVATE',
    }
  }
  return picks
}

function UploadCard({
  file,
  pending,
  error,
  onFile,
}: {
  file: File | null
  pending: boolean
  error: string | null
  onFile: (event: ChangeEvent<HTMLInputElement>) => void
}) {
  const inputRef = useRef<HTMLInputElement>(null)
  return (
    <Card>
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center">
        <span className="grid size-12 shrink-0 place-items-center rounded-full bg-accent-soft text-accent-strong">
          <Icon name="file" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate font-semibold">{file ? file.name : '내역 파일을 골라 주세요'}</p>
          <p className="mt-0.5 text-sm text-ink-muted">
            엑셀(xlsx·xls)·CSV · 5MB · 한 번에 {MAX_IMPORT_ROWS}건까지
          </p>
        </div>
        <input ref={inputRef} type="file" accept={ACCEPT} onChange={onFile} className="sr-only" tabIndex={-1} aria-hidden="true" />
        <Button onClick={() => inputRef.current?.click()} disabled={pending} variant={file ? 'secondary' : 'primary'}>
          <Icon name="upload" size={18} />
          {pending ? '읽는 중…' : file ? '다른 파일' : '파일 고르기'}
        </Button>
      </div>
      <ul className="mt-4 space-y-1 border-t border-line pt-4 text-xs text-ink-muted">
        <li>· 파일은 저장하지 않아요. 내용만 읽고 바로 버려요.</li>
        <li>· 고른 줄의 날짜·내용·금액만 거래로 등록하고, 카드·계좌 번호는 가려요.</li>
        <li>· 비밀번호가 걸린 파일은 엑셀에서 암호를 풀고 다시 저장해 주세요.</li>
      </ul>
      {pending && (
        <div className="mt-4">
          <LoadingState lines={3} label="파일을 읽는 중" />
        </div>
      )}
      {error && (
        <div className="mt-4">
          <FormAlert>{error}</FormAlert>
        </div>
      )}
    </Card>
  )
}

const TEXT_PLACEHOLDER =
  '문자 앱에서 결제 문자를 복사해 붙여넣어 주세요. 여러 개를 한꺼번에 붙여넣어도 돼요.\n\n예) 신한카드(1234)승인 홍*동 12,500원(일시불)11/26 13:45 스타벅스'

/** 결제 문자 붙여넣기 (D-54) */
function TextCard({
  text,
  onChange,
  pending,
  error,
  onRead,
}: {
  text: string
  onChange: (value: string) => void
  pending: boolean
  error: string | null
  onRead: () => void
}) {
  const tooLong = text.length > MAX_IMPORT_TEXT
  return (
    <Card>
      <label htmlFor="import-text" className="mb-1.5 block text-sm font-medium text-ink">
        카드 승인·은행 입출금 문자
      </label>
      <textarea
        id="import-text"
        value={text}
        onChange={(e) => onChange(e.target.value)}
        rows={7}
        placeholder={TEXT_PLACEHOLDER}
        className="min-h-40 w-full resize-y rounded-xl bg-surface px-4 py-3 text-base text-ink ring-1 ring-line transition-shadow outline-none placeholder:text-ink-subtle focus:ring-2 focus:ring-accent-strong sm:text-[15px]"
      />
      <div className="mt-3 flex items-center gap-3">
        <p className={cn('min-w-0 flex-1 text-xs', tooLong ? 'text-expense' : 'text-ink-muted')}>
          {text.length.toLocaleString()} / {MAX_IMPORT_TEXT.toLocaleString()}자
        </p>
        <Button onClick={onRead} disabled={pending || text.trim() === '' || tooLong}>
          {pending ? '읽는 중…' : '문자 읽기'}
        </Button>
      </div>
      <ul className="mt-4 space-y-1 border-t border-line pt-4 text-xs text-ink-muted">
        <li>· 문자는 저장하지 않아요. 날짜·가게 이름·금액만 읽고 바로 버려요.</li>
        <li>· 안드로이드에서 앱을 설치했다면 문자 앱의 &lsquo;공유&rsquo;에서 같이가를 골라도 돼요.</li>
        <li>· 승인취소 문자는 빼 두고, 외화 결제는 직접 입력해 주세요.</li>
      </ul>
      {pending && (
        <div className="mt-4">
          <LoadingState lines={2} label="문자를 읽는 중" />
        </div>
      )}
      {error && (
        <div className="mt-4">
          <FormAlert>{error}</FormAlert>
        </div>
      )}
    </Card>
  )
}

type AmountMode = 'single' | 'split'
const AMOUNT_MODES = [
  { value: 'single', label: '금액 한 열' },
  { value: 'split', label: '출금·입금 따로' },
] as const
const HEADER_CHOICES = 20

/** 열을 알아보지 못했거나 직접 바꾸고 싶을 때: 시트·머리글 줄·날짜/내용/금액 열 고르기 */
function MappingEditor({
  preview,
  pending,
  onRerun,
  onCancel,
}: {
  preview: ImportPreview
  pending: boolean
  onRerun: (options: ImportOptions) => void
  onCancel?: () => void
}) {
  const m = preview.mapping
  const [mode, setMode] = useState<AmountMode>(m && m.amount == null ? 'split' : 'single')
  const [date, setDate] = useState<number | null>(m?.date ?? null)
  const [title, setTitle] = useState<number | null>(m?.title ?? null)
  const [amount, setAmount] = useState<number | null>(m?.amount ?? null)
  const [withdrawal, setWithdrawal] = useState<number | null>(m?.withdrawal ?? null)
  const [deposit, setDeposit] = useState<number | null>(m?.deposit ?? null)

  const complete = date != null && title != null && (mode === 'single' ? amount != null : withdrawal != null || deposit != null)
  const submit = () =>
    onRerun({
      sheet: preview.sheet,
      headerRow: preview.headerRow,
      date: date ?? undefined,
      title: title ?? undefined,
      ...(mode === 'single'
        ? { amount: amount ?? undefined }
        : { withdrawal: withdrawal ?? undefined, deposit: deposit ?? undefined }),
    })

  const columnSelect = (label: string, value: number | null, onChange: (v: number | null) => void, optional = false) => (
    <label className="flex flex-col gap-1.5 text-sm font-medium">
      {label}
      <select
        value={value ?? ''}
        onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}
        className={selectClass}
      >
        <option value="">{optional ? '없음' : '열 고르기'}</option>
        {preview.columns.map((c) => (
          <option key={c.index} value={c.index}>{c.label}</option>
        ))}
      </select>
    </label>
  )

  return (
    <Card title="열 고르기" className="mt-4">
      {!preview.mapping && (
        <div className="mb-4">
          <FormAlert tone="info">어느 열이 날짜·내용·금액인지 알아보지 못했어요. 아래 예시를 보고 직접 골라 주세요.</FormAlert>
        </div>
      )}

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        {preview.sheets.length > 1 && (
          <label className="flex flex-col gap-1.5 text-sm font-medium">
            시트
            <select
              value={preview.sheet}
              onChange={(e) => onRerun({ sheet: Number(e.target.value) })}
              disabled={pending}
              className={selectClass}
            >
              {preview.sheets.map((s) => (
                <option key={s.index} value={s.index}>{s.name}</option>
              ))}
            </select>
          </label>
        )}
        <label className="flex flex-col gap-1.5 text-sm font-medium">
          열 이름이 있는 줄
          <select
            value={preview.headerRow}
            onChange={(e) => onRerun({ sheet: preview.sheet, headerRow: Number(e.target.value) })}
            disabled={pending}
            className={selectClass}
          >
            <option value={-1}>없음</option>
            {Array.from({ length: Math.max(HEADER_CHOICES, preview.headerRow + 1) }, (_, i) => (
              <option key={i} value={i}>{i + 1}번째 줄</option>
            ))}
          </select>
        </label>
      </div>

      <SamplesTable preview={preview} />

      <div className="mt-4 grid gap-3 sm:grid-cols-2">
        {columnSelect('날짜', date, setDate)}
        {columnSelect('내용 (가맹점·적요)', title, setTitle)}
      </div>
      <SegmentedControl label="금액 열 형식" options={AMOUNT_MODES} value={mode} onChange={setMode} className="mt-4 sm:w-80" />
      <div className="mt-3 grid gap-3 sm:grid-cols-2">
        {mode === 'single' ? (
          columnSelect('금액 (음수는 취소·환불로 봐요)', amount, setAmount)
        ) : (
          <>
            {columnSelect('출금 (지출)', withdrawal, setWithdrawal, true)}
            {columnSelect('입금 (수입)', deposit, setDeposit, true)}
          </>
        )}
      </div>

      <div className="mt-5 flex justify-end gap-2">
        {onCancel && (
          <Button variant="ghost" onClick={onCancel} disabled={pending}>
            취소
          </Button>
        )}
        <Button onClick={submit} disabled={!complete || pending}>
          {pending ? '읽는 중…' : '이 열로 읽기'}
        </Button>
      </div>
    </Card>
  )
}

function SamplesTable({ preview }: { preview: ImportPreview }) {
  if (preview.samples.length === 0) {
    return <p className="mt-4 text-sm text-ink-muted">열 이름 아래에 내용이 없어요. 열 이름이 있는 줄을 바꿔 보세요.</p>
  }
  return (
    <div className="mt-4 overflow-x-auto rounded-xl ring-1 ring-line">
      <table className="min-w-full text-left text-xs">
        <caption className="sr-only">파일 앞부분 예시</caption>
        <thead className="bg-canvas text-ink-muted">
          <tr>
            {preview.columns.map((c) => (
              <th key={c.index} scope="col" className="max-w-40 truncate px-3 py-2 font-semibold whitespace-nowrap">
                {c.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {preview.samples.map((row, i) => (
            <tr key={i}>
              {preview.columns.map((c) => (
                <td key={c.index} className="max-w-40 truncate px-3 py-2 whitespace-nowrap">
                  {row[c.index] ?? ''}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function PreviewList({
  preview,
  unit,
  shared,
  categories,
  picks,
  onPick,
  onPickAll,
  onEditMapping,
  children,
}: {
  preview: ImportPreview
  /** 행을 부르는 이름: 파일은 "줄", 결제 문자는 "문자" */
  unit: string
  shared: boolean
  categories: Category[]
  picks: Record<number, Pick>
  onPick: (rowNumber: number, change: Partial<Pick>) => void
  onPickAll: (change: Partial<Pick>, filter: (row: ImportPreviewRow) => boolean) => void
  /** 파일만: 열 다시 고르기 */
  onEditMapping?: () => void
  children: ReactNode
}) {
  const counts = useMemo(() => {
    const c: Record<ImportRowStatus, number> = { READY: 0, DUPLICATE: 0, CANCELLED: 0, IMPORTED: 0, INVALID: 0 }
    for (const r of preview.rows) c[r.status] += 1
    return c
  }, [preview.rows])
  const ready = preview.rows.filter((r) => r.status === 'READY')
  const allReadySelected = ready.length > 0 && ready.every((r) => picks[r.rowNumber]?.selected)
  const selectable = preview.rows.filter((r) => picks[r.rowNumber])
  const allPrivate = selectable.length > 0 && selectable.every((r) => picks[r.rowNumber]?.visibility === 'PRIVATE')

  const summary = [
    `새 내역 ${counts.READY}건`,
    counts.DUPLICATE > 0 && `중복 의심 ${counts.DUPLICATE}건`,
    counts.CANCELLED > 0 && `취소·환불 ${counts.CANCELLED}건`,
    counts.IMPORTED > 0 && `이미 가져옴 ${counts.IMPORTED}건`,
    counts.INVALID > 0 && `읽지 못함 ${counts.INVALID}건`,
  ].filter(Boolean)

  return (
    <Card
      className="mt-4 p-3 sm:p-5"
      title={<span className="px-2 sm:px-0">미리보기</span>}
      action={
        onEditMapping && (
          <Button variant="ghost" onClick={onEditMapping} className="h-9 px-3">
            열 다시 고르기
          </Button>
        )
      }
    >
      <div className="space-y-3 px-2 sm:px-0">
        <p className="text-sm text-ink-muted">{summary.join(' · ')}</p>
        {counts.DUPLICATE > 0 && (
          <FormAlert tone="info">
            같은 날짜·금액·내용의 거래가 이미 있는 줄은 ‘중복 의심’으로 빼 두었어요. 따로 쓴 거래가 맞으면 체크해서 함께 가져오세요.
          </FormAlert>
        )}
        {children}
        {preview.rows.length > 0 && (
          <div className="flex flex-wrap gap-x-5 gap-y-2 text-sm">
            <label className="flex min-h-11 items-center gap-2">
              <input
                type="checkbox"
                checked={allReadySelected}
                disabled={ready.length === 0}
                onChange={(e) => onPickAll({ selected: e.target.checked }, (r) => r.status === 'READY')}
                className="size-5 accent-accent"
              />
              새 내역 모두 선택
            </label>
            {shared && (
              <label className="flex min-h-11 items-center gap-2">
                <input
                  type="checkbox"
                  checked={allPrivate}
                  disabled={selectable.length === 0}
                  onChange={(e) => onPickAll({ visibility: e.target.checked ? 'PRIVATE' : 'BOOK' }, () => true)}
                  className="size-5 accent-accent"
                />
                모두 나만 보기
              </label>
            )}
          </div>
        )}
      </div>

      {preview.rows.length === 0 ? (
        <EmptyState
          title="가져올 내역이 없어요"
          description={onEditMapping ? '고른 열이 맞는지 확인해 보세요.' : '결제 문자를 그대로 붙여넣었는지 확인해 보세요.'}
        />
      ) : (
        <ul className="mt-2 divide-y divide-line">
          {preview.rows.map((row) => (
            <PreviewRowItem
              key={row.rowNumber}
              row={row}
              unit={unit}
              shared={shared}
              categories={categories}
              pick={picks[row.rowNumber]}
              onPick={(change) => onPick(row.rowNumber, change)}
            />
          ))}
        </ul>
      )}
    </Card>
  )
}

function PreviewRowItem({
  row,
  unit,
  shared,
  categories,
  pick,
  onPick,
}: {
  row: ImportPreviewRow
  unit: string
  shared: boolean
  categories: Category[]
  pick: Pick | undefined
  onPick: (change: Partial<Pick>) => void
}) {
  const badge = STATUS_BADGE[row.status]
  const options = categoryOptions(categories, row.type, pick?.categoryId)
  const dimmed = !pick?.selected
  const checkboxId = `import-row-${row.rowNumber}`

  return (
    <li className="flex gap-3 px-2 py-3">
      <input
        id={checkboxId}
        type="checkbox"
        checked={!!pick?.selected}
        disabled={!pick}
        onChange={(e) => onPick({ selected: e.target.checked })}
        className="mt-1 size-5 shrink-0 accent-accent disabled:opacity-40"
        aria-label={`${row.rowNumber}번째 ${unit} 가져오기`}
      />
      <div className={cn('min-w-0 flex-1 space-y-2', dimmed && 'opacity-60')}>
        <label htmlFor={checkboxId} className="flex items-start gap-3">
          <span className="min-w-0 flex-1">
            <span className="flex flex-wrap items-center gap-1.5">
              <span className="truncate font-medium">{row.title}</span>
              {badge && <Badge tone={badge.tone}>{badge.label}</Badge>}
            </span>
            <span className="block text-xs text-ink-muted">
              {row.date ? formatDay(row.date) : '날짜 없음'} · {row.rowNumber}번째 {unit}
            </span>
          </span>
          {row.amount != null && <Amount value={row.amount} type={row.type} className="shrink-0 text-[15px]" />}
        </label>
        {row.message && row.status !== 'CANCELLED' && <p className="text-xs text-expense">{row.message}</p>}
        {pick && (
          <div className="flex flex-wrap gap-2">
            <select
              aria-label={`${row.rowNumber}번째 ${unit} 카테고리`}
              value={pick.categoryId ?? ''}
              onChange={(e) => onPick({ categoryId: e.target.value ? Number(e.target.value) : null })}
              className={cn(selectClass, 'h-10 flex-1 sm:max-w-56 sm:flex-none')}
            >
              <option value="">미분류</option>
              {options.map((c) => (
                <option key={c.id} value={c.id}>{c.label}</option>
              ))}
            </select>
            {shared && (
              <SegmentedControl
                label={`${row.rowNumber}번째 ${unit} 공개 범위`}
                options={[
                  { value: 'BOOK', label: '공유' },
                  { value: 'PRIVATE', label: '나만 보기' },
                ]}
                value={pick.visibility}
                onChange={(v) => onPick({ visibility: v })}
                className="w-44 shrink-0 [&>button]:h-8"
              />
            )}
          </div>
        )}
      </div>
    </li>
  )
}

function HistoryCard({ bookId }: { bookId: number }) {
  const history = useQuery({ queryKey: queryKeys.imports(bookId), queryFn: () => importsApi.history(bookId) })
  const invalidateTransactions = useInvalidateTransactions(bookId)
  const queryClient = useQueryClient()
  const [target, setTarget] = useState<ImportBatch | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const revert = useMutation({
    mutationFn: (batch: ImportBatch) => importsApi.revert(bookId, batch.id),
    onSuccess: (data) => {
      setTarget(null)
      setNotice(
        data.keptLocked > 0
          ? `${data.deleted}건을 지웠어요. 정산에 들어간 ${data.keptLocked}건은 남겨 두었어요.`
          : `${data.deleted}건을 지웠어요.`,
      )
      void invalidateTransactions()
      void queryClient.invalidateQueries({ queryKey: queryKeys.imports(bookId) })
    },
  })

  return (
    <Card title="내가 가져온 기록" className="mt-6">
      {notice && (
        <div className="mb-3">
          <FormAlert tone="info">{notice}</FormAlert>
        </div>
      )}
      {history.isPending && <LoadingState lines={2} />}
      {history.isError && <ErrorState message={toApiError(history.error).message} onRetry={() => void history.refetch()} />}
      {history.isSuccess && history.data.length === 0 && (
        <EmptyState title="아직 가져온 기록이 없어요" description="가져온 뒤에도 여기서 한 번에 되돌릴 수 있어요." />
      )}
      {history.isSuccess && history.data.length > 0 && (
        <ul className="divide-y divide-line">
          {history.data.map((batch) => (
            <li key={batch.id} className="flex flex-wrap items-center gap-3 py-3 first:pt-0 last:pb-0">
              <div className="min-w-0 flex-1">
                <p className="truncate font-medium">{batch.fileName ?? (batch.source === 'TEXT' ? '문자 붙여넣기' : '파일')}</p>
                <p className="text-xs text-ink-muted">
                  {formatDate(batch.createdAt)} · {batch.rowCount}건
                  {batch.revertedAt
                    ? ` · 되돌림${batch.remaining > 0 ? ` (정산 포함 ${batch.remaining}건 남음)` : ''}`
                    : batch.remaining < batch.rowCount
                      ? ` · 남은 ${batch.remaining}건`
                      : ''}
                </p>
              </div>
              {batch.revertedAt ? (
                <Badge tone="muted">되돌림</Badge>
              ) : (
                <Button
                  variant="secondary"
                  className="h-9 px-3"
                  onClick={() => {
                    revert.reset()
                    setTarget(batch)
                  }}
                  disabled={batch.remaining === 0}
                >
                  되돌리기
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}

      <ConfirmDialog
        open={!!target}
        title="가져온 거래를 지울까요?"
        description={
          target && (
            <>
              이때 가져온 거래 {target.remaining}건을 지워요.
              {target.locked > 0 && ` 정산에 들어간 ${target.locked}건은 지우지 않아요.`} 직접 고친 거래도 함께 지워져요.
            </>
          )
        }
        confirmLabel="되돌리기"
        pending={revert.isPending}
        onConfirm={() => target && revert.mutate(target)}
        onClose={() => setTarget(null)}
      >
        {revert.isError && <FormAlert>{toApiError(revert.error).message}</FormAlert>}
      </ConfirmDialog>
    </Card>
  )
}
