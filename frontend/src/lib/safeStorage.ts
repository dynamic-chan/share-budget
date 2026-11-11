import { createJSONStorage } from 'zustand/middleware'

/** localStorage 를 쓸 수 없는 환경(사생활 보호 모드 등)에서도 앱이 동작하도록 메모리로 대체한다. */
export const safeStorage = createJSONStorage(() => {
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
