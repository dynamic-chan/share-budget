import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import { safeStorage } from '@/lib/safeStorage'

interface PrefsState {
  /**
   * 공유 가계부 통계·홈 공유 카드 합계에 내 ‘나만 보기’ 거래를 더할지 (D-42). 이 기기의 화면 설정일 뿐이며,
   * 서버는 요청자 본인의 나만 보기 거래만 더한다(남의 거래는 어떤 경우에도 제외).
   */
  includeMyPrivate: boolean
  setIncludeMyPrivate: (value: boolean) => void
}

export const usePrefsStore = create<PrefsState>()(
  persist(
    (set) => ({
      includeMyPrivate: false,
      setIncludeMyPrivate: (includeMyPrivate) => set({ includeMyPrivate }),
    }),
    { name: 'shared-ledger:prefs', storage: safeStorage },
  ),
)
