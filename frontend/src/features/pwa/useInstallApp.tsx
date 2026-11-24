import { useMemo, useState } from 'react'
import { detectBrowser, isInstalledApp } from '@/lib/pwa'
import { useInstallStore } from '@/stores/installStore'
import { InstallGuideDialog, type InstallGuideKind } from './InstallGuideDialog'

/**
 * 앱 설치 방법 (D-33·D-47)
 * - prompt: 크롬·삼성 인터넷·엣지가 설치 창 이벤트를 보냈을 때 — 버튼 한 번으로 브라우저 설치 창
 * - ios: 아이폰·아이패드 — 설치 창이 없어 "공유 → 홈 화면에 추가" 안내 (Safari·다른 브라우저 따로)
 * - android: 안드로이드인데 설치 창 이벤트가 안 옴(삼성 인터넷·이미 한 번 닫음·조건 미충족 등) — 브라우저 메뉴로 추가하는 안내
 * - inapp: 카카오톡·네이버 등 앱 안 브라우저 — 설치 불가, 기본 브라우저로 열기 버튼 + 안내
 * - null: 이미 설치한 앱으로 열었거나, 이 브라우저(PC 사파리·파이어폭스 등)에서는 설치할 수 없음
 */
export type InstallMode = 'prompt' | InstallGuideKind

export function useInstallApp() {
  const deferredPrompt = useInstallStore((s) => s.deferredPrompt)
  const installed = useInstallStore((s) => s.installed)
  const setDeferredPrompt = useInstallStore((s) => s.setDeferredPrompt)
  const markInstalled = useInstallStore((s) => s.markInstalled)
  const [guide, setGuide] = useState<InstallGuideKind | null>(null)
  const browser = useMemo(() => detectBrowser(), [])

  const standalone = isInstalledApp()
  /** 이 기기에서 쓸 수 있는 설치 방법 (설치 여부와 무관) — 설정의 "다시 설치"에도 쓴다 */
  const available: InstallMode | null = standalone
    ? null
    : deferredPrompt
      ? 'prompt'
      : browser.inApp
        ? 'inapp'
        : browser.ios
          ? 'ios'
          : browser.android
            ? 'android'
            : null
  // 이 기기에 설치했다고 기억하면 안내 띠·로그인 링크에서는 숨긴다
  const mode = installed ? null : available

  const start = async () => {
    if (available === 'prompt' && deferredPrompt) {
      await deferredPrompt.prompt()
      const choice = await deferredPrompt.userChoice
      // 이벤트는 한 번만 쓸 수 있다. 취소했다면 브라우저가 나중에 새 이벤트를 다시 보낸다
      if (choice.outcome === 'accepted') markInstalled()
      else setDeferredPrompt(null)
    } else if (available && available !== 'prompt') {
      setGuide(available)
    }
  }

  return {
    mode,
    /** 설치한 앱으로 열었거나, 이 기기에 설치했다고 기억함 */
    alreadyInstalled: standalone || installed,
    /** 지금은 브라우저로 열었지만 이 기기에 설치한 적이 있음 — 아이콘을 지웠다면 다시 설치할 수 있게 */
    canReinstall: !standalone && installed && available != null,
    /** 설치 창 또는 안내 창. 설치했다고 기억해도 다시 설치할 수 있다 */
    start: () => void start(),
    /** 설치 창을 띄울 수 없을 때의 안내 창 — 버튼과 함께 렌더링한다 */
    guideDialog: <InstallGuideDialog kind={guide} browser={browser} onClose={() => setGuide(null)} />,
  }
}
