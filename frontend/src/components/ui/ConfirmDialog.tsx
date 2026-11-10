import { useEffect, useId, useRef, type ReactNode } from 'react'
import { Button } from './Button'

interface ConfirmDialogProps {
  open: boolean
  title: string
  description?: ReactNode
  confirmLabel: string
  tone?: 'danger' | 'primary'
  pending?: boolean
  /** 실패 메시지 등 추가 내용 */
  children?: ReactNode
  onConfirm: () => void
  onClose: () => void
}

/** 되돌리기 어려운 작업 확인. 네이티브 <dialog> 로 포커스 가두기·Esc 닫기를 기본 제공한다. */
export function ConfirmDialog({
  open,
  title,
  description,
  confirmLabel,
  tone = 'danger',
  pending,
  children,
  onConfirm,
  onClose,
}: ConfirmDialogProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (open && !dialog.open) dialog.showModal()
    if (!open && dialog.open) dialog.close()
  }, [open])

  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      className="m-auto w-[min(26rem,calc(100vw-2rem))] rounded-card bg-surface p-6 text-ink shadow-xl backdrop:bg-ink/40"
    >
      <h2 id={titleId} className="text-lg font-bold">
        {title}
      </h2>
      {description && <div className="mt-2 text-sm text-ink-muted">{description}</div>}
      {children && <div className="mt-4">{children}</div>}
      <div className="mt-6 flex justify-end gap-2">
        <Button variant="ghost" onClick={onClose} disabled={pending}>
          취소
        </Button>
        <Button variant={tone === 'danger' ? 'danger' : 'primary'} onClick={onConfirm} disabled={pending}>
          {pending ? '처리 중…' : confirmLabel}
        </Button>
      </div>
    </dialog>
  )
}
