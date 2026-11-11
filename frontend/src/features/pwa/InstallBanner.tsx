import { Button } from '@/components/ui/Button'
import { Icon } from '@/components/ui/Icon'
import { useInstallStore } from '@/stores/installStore'
import { useInstallApp } from './useInstallApp'

/** 대시보드 상단 설치 안내 띠 (D-33). 닫으면 이 기기에서는 다시 보이지 않는다 — 설정 화면에서는 언제든 설치할 수 있다 */
export function InstallBanner() {
  const { mode, start, guideDialog } = useInstallApp()
  const dismissed = useInstallStore((s) => s.bannerDismissed)
  const dismiss = useInstallStore((s) => s.dismissBanner)

  if (!mode || dismissed) return null

  return (
    <div className="mb-4 flex items-center gap-3 rounded-card bg-accent-soft px-4 py-3 ring-1 ring-line">
      <img src="/icons/icon-192.png" alt="" className="size-9 shrink-0 rounded-lg" />
      <p className="min-w-0 flex-1 text-sm text-ink">
        <span className="font-semibold">앱으로 설치하기</span>
        <span className="block text-ink-muted">홈 화면에서 바로 열 수 있어요</span>
      </p>
      <Button onClick={start} className="shrink-0">
        설치
      </Button>
      <button
        type="button"
        onClick={dismiss}
        aria-label="설치 안내 닫기"
        className="-mr-3 flex size-11 shrink-0 items-center justify-center rounded-xl text-ink-muted hover:text-ink"
      >
        <Icon name="close" size={18} />
      </button>
      {guideDialog}
    </div>
  )
}
