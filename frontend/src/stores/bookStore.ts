import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import { safeStorage } from '@/lib/safeStorage'

interface BookState {
  /** 마지막으로 보던 가계부. 화면 편의용이며 권한 판단에 사용하지 않는다(서버가 검증). */
  currentBookId: number | null
  setCurrentBookId: (bookId: number | null) => void
}

export const useBookStore = create<BookState>()(
  persist(
    (set) => ({
      currentBookId: null,
      setCurrentBookId: (bookId) => set({ currentBookId: bookId }),
    }),
    { name: 'shared-ledger:book', storage: safeStorage },
  ),
)
