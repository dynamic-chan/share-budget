import { create } from 'zustand'
import { createJSONStorage, persist } from 'zustand/middleware'

interface BookState {
  /** 마지막으로 보던 가계부. 화면 편의용이며 권한 판단에 사용하지 않는다(서버가 검증). */
  currentBookId: number | null
  setCurrentBookId: (bookId: number | null) => void
}

/** localStorage 를 쓸 수 없는 환경(사생활 보호 모드 등)에서도 앱이 동작하도록 메모리로 대체한다. */
const safeStorage = createJSONStorage(() => {
  try {
    const probe = '__shared_ledger_probe__'
    window.localStorage.setItem(probe, probe)
    window.localStorage.removeItem(probe)
    return window.localStorage
  } catch {
    const memory = new Map<string, string>()
    return {
      getItem: (key: string) => memory.get(key) ?? null,
      setItem: (key: string, value: string) => void memory.set(key, value),
      removeItem: (key: string) => void memory.delete(key),
    }
  }
})

export const useBookStore = create<BookState>()(
  persist(
    (set) => ({
      currentBookId: null,
      setCurrentBookId: (bookId) => set({ currentBookId: bookId }),
    }),
    { name: 'shared-ledger:book', storage: safeStorage },
  ),
)
