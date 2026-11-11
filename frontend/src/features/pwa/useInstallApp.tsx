import { useMemo, useState } from 'react'
import { detectBrowser, isInstalledApp } from '@/lib/pwa'
import { useInstallStore } from '@/stores/installStore'
import { InstallGuideDialog, type InstallGuideKind } from './InstallGuideDialog'

/**
 * 앱 설치 방법 (D-33)
 * - prompt: 크롬·삼성 인터넷·엣지 — 버튼 한 번으로 브라우저 설치 창
 * - ios: 아이폰·아이패드 — 설치 창이 없어 "공유 → 홈 화면에 추가" 안내
 * - inapp: 카카오톡 등 앱 안 브라우저 — 설치 불가, 다른 브라우저로 열기 안내
 * - null: 이미 설치한 앱으로 열었거나, 이 브라우저에서는 설치할 수 없음
 */
export type InstallMode = 'prompt' | InstallGuideKind

export function useInstallApp() {
  const deferredPrompt = useInstallStore((s) => s.deferredPrompt)
  const installed = useInstallStore((s) => s.installed)
  const setDeferredPrompt = useInstallStore((s) => s.setDeferredPrompt)
  const markInstalled = useInstallStore((s) => s.markInstalled)
  const [guide, setGuide] = useState<InstallGuideKind | null>(null)
  const browser = useMemo(() => detectBrowser(), [])

  const alreadyInstalled = installed || isInstalledApp()
  const mode: InstallMode | null = alreadyInstalled
    ? null
    : deferredPrompt
      ? 'prompt'
      : browser.inApp
        ? 'inapp'
        : browser.ios
          ? 'ios'
          : null

  const start = async () => {
    if (mode === 'prompt' && deferredPrompt) {
      await deferredPrompt.prompt()
      const choice = await deferredPrompt.userChoice
      // 이벤트는 한 번만 쓸 수 있다. 취소했다면 브라우저가 나중에 새 이벤트를 다시 보낸다
      if (choice.outcome === 'accepted') markInstalled()
      else setDeferredPrompt(null)
    } else if (mode === 'ios' || mode === 'inapp') {
      setGuide(mode)
    }
  }

  return {
    mode,
    alreadyInstalled,
    start: () => void start(),
    /** 아이폰·앱 안 브라우저용 안내 창 — 버튼과 함께 렌더링한다 */
    guideDialog: <InstallGuideDialog kind={guide} onClose={() => setGuide(null)} />,
  }
}
