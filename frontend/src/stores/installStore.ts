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
  /** 이번 방문 중에 설치를 마쳤는지 (기기에 저장하지 않음) */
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
      setDeferredPrompt: (deferredPrompt) => set({ deferredPrompt }),
      markInstalled: () => set({ installed: true, deferredPrompt: null }),
      dismissBanner: () => set({ bannerDismissed: true }),
    }),
    {
      name: 'shared-ledger:install',
      storage: safeStorage,
      partialize: (s) => ({ bannerDismissed: s.bannerDismissed }),
    },
  ),
)
