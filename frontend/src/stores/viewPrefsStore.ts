import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import { safeStorage } from '@/lib/safeStorage'

interface ViewPrefsState {
  /** 공유 가계부 달력에 내 개인 가계부 거래를 함께 보여 줄지 (D-34) — 이 기기에만 기억한다 */
  calendarShowPersonal: boolean
  setCalendarShowPersonal: (on: boolean) => void
}

/** 화면 보기 설정 (서버에 저장하지 않는 기기별 편의 설정) */
export const useViewPrefsStore = create<ViewPrefsState>()(
  persist(
    (set) => ({
      calendarShowPersonal: false,
      setCalendarShowPersonal: (calendarShowPersonal) => set({ calendarShowPersonal }),
    }),
    { name: 'shared-ledger:view-prefs', storage: safeStorage },
  ),
)
