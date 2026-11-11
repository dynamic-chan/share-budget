import { useEffect, useId, useRef, type ReactNode } from 'react'
import { Button } from '@/components/ui/Button'
import { CopyButton } from '@/components/ui/CopyButton'
import { Icon } from '@/components/ui/Icon'

export type InstallGuideKind = 'ios' | 'inapp'

/** 브라우저가 설치 창을 띄울 수 없을 때(아이폰, 앱 안 브라우저) 직접 설치하는 순서를 보여 준다 (D-33) */
export function InstallGuideDialog({ kind, onClose }: { kind: InstallGuideKind | null; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (kind && !dialog.open) dialog.showModal()
    if (!kind && dialog.open) dialog.close()
  }, [kind])

  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      className="m-auto w-[min(26rem,calc(100vw-2rem))] rounded-card bg-surface p-6 text-ink shadow-xl backdrop:bg-ink/40"
    >
      <div className="flex items-start justify-between gap-3">
        <h2 id={titleId} className="text-lg font-bold">
          {kind === 'inapp' ? '다른 브라우저에서 설치해 주세요' : '홈 화면에 앱 추가하기'}
        </h2>
        <button
          type="button"
          onClick={onClose}
          aria-label="닫기"
          className="-mt-2.5 -mr-3 flex size-11 shrink-0 items-center justify-center rounded-xl text-ink-muted hover:text-ink"
        >
          <Icon name="close" size={20} />
        </button>
      </div>

      {kind === 'ios' && (
        <>
          <ol className="mt-4 space-y-3 text-[15px]">
            <Step n={1}>
              화면 아래(아이패드는 위)의 공유 버튼
              <span className="mx-1 inline-flex translate-y-1 rounded-md bg-accent-soft p-0.5 text-accent-strong">
                <Icon name="share" size={18} />
              </span>
              을 눌러요
            </Step>
            <Step n={2}>목록에서 <b>홈 화면에 추가</b>를 눌러요. 안 보이면 목록을 위로 밀어 보세요</Step>
            <Step n={3}>오른쪽 위 <b>추가</b>를 누르면 홈 화면에 아이콘이 생겨요</Step>
          </ol>
          <p className="mt-4 text-sm text-ink-muted">Safari에서 가장 잘 돼요. 설치한 앱에서는 처음 한 번 다시 로그인해 주세요.</p>
        </>
      )}

      {kind === 'inapp' && (
        <>
          <p className="mt-3 text-[15px]">
            카카오톡·네이버 같은 앱 안에서 연 화면은 설치할 수 없어요. 오른쪽 위(또는 아래)의 메뉴 <b>⋮</b> 에서{' '}
            <b>다른 브라우저로 열기</b>를 누른 뒤 다시 시도해 주세요.
          </p>
          <p className="mt-3 text-sm text-ink-muted">메뉴가 없다면 주소를 복사해 크롬(아이폰은 Safari)에 붙여 넣어 주세요.</p>
          <div className="mt-3 flex items-center gap-2">
            <code className="min-w-0 flex-1 truncate rounded-lg bg-canvas px-3 py-2 text-sm">{window.location.origin}</code>
            <CopyButton value={window.location.origin} />
          </div>
        </>
      )}

      <div className="mt-6 flex justify-end">
        <Button variant="secondary" onClick={onClose}>
          확인
        </Button>
      </div>
    </dialog>
  )
}

function Step({ n, children }: { n: number; children: ReactNode }) {
  return (
    <li className="flex gap-3">
      <span className="flex size-6 shrink-0 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent">{n}</span>
      <span className="leading-relaxed">{children}</span>
    </li>
  )
}
