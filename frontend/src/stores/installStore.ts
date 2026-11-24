import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import { safeStorage } from '@/lib/safeStorage'

/** 크롬 계열이 설치 가능할 때 보내는 이벤트 (표준 타입에 아직 없다) */
export interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>
}

interface InstallState {
  /** 브라우저 설치 창을 띄울 수 있는 이벤트. 한 번 쓰면 다시 쓸 수 없다 (기기에 저장하지 않음) */
  deferredPrompt: BeforeInstallPromptEvent | null
  /**
   * 이 기기(브라우저)에 앱을 설치했는지 — 기기에 기억한다 (D-47).
   * 설치를 마쳤거나(appinstalled) 설치한 앱으로 열린 적이 있으면 true. 안드로이드는 설치한 앱과 브라우저가 저장소를 같이 써서
   * 브라우저 탭에서도 설치 안내를 다시 띄우지 않는다. 브라우저가 설치 창 이벤트를 다시 보내면(앱을 지움) false 로 돌린다
   */
  installed: boolean
  /** 대시보드 설치 안내 띠를 닫았는지 — 이 기기에만 기억한다 */
  bannerDismissed: boolean
  setDeferredPrompt: (event: BeforeInstallPromptEvent | null) => void
  markInstalled: () => void
  dismissBanner: () => void
}

/** 앱 설치(PWA, D-33) 화면 상태 */
export const useInstallStore = create<InstallState>()(
  persist(
    (set) => ({
      deferredPrompt: null,
      installed: false,
      bannerDismissed: false,
      // 설치 창 이벤트가 왔다 = 브라우저가 보기에 아직 설치 안 됨 (앱을 지웠을 수도)
      setDeferredPrompt: (deferredPrompt) => set(deferredPrompt ? { deferredPrompt, installed: false } : { deferredPrompt }),
      markInstalled: () => set({ installed: true, deferredPrompt: null }),
      dismissBanner: () => set({ bannerDismissed: true }),
    }),
    {
      name: 'shared-ledger:install',
      storage: safeStorage,
      partialize: (s) => ({ bannerDismissed: s.bannerDismissed, installed: s.installed }),
    },
  ),
)
