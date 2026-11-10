import type { Theme } from '@/api/users'

/**
 * 화면 테마. 서버의 사용자 설정(user_settings.theme)이 원본이고, 새로고침 깜빡임을 막기 위해 기기에도 저장한다.
 * index.html 의 인라인 스크립트와 같은 키·값을 사용한다.
 */
const STORAGE_KEY = 'shared-ledger:theme'
const META_COLORS = { light: '#f3f3f3', dark: '#1c1c1c' } as const

export function storedTheme(): Theme {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    return value === 'LIGHT' || value === 'DARK' ? value : 'SYSTEM'
  } catch {
    return 'SYSTEM'
  }
}

/** SYSTEM 이면 data-theme 을 지워 CSS 의 prefers-color-scheme 을 따른다 */
export function applyTheme(theme: Theme) {
  const root = document.documentElement
  if (theme === 'LIGHT') root.dataset.theme = 'light'
  else if (theme === 'DARK') root.dataset.theme = 'dark'
  else delete root.dataset.theme
  try {
    localStorage.setItem(STORAGE_KEY, theme)
  } catch {
    // 저장소를 못 써도 현재 화면에는 적용된다
  }
  syncThemeColorMeta()
}

/** 모바일 브라우저 상단바 색을 현재 테마 배경에 맞춘다 */
export function syncThemeColorMeta() {
  const root = document.documentElement
  const dark = root.dataset.theme === 'dark'
    || (!root.dataset.theme && window.matchMedia('(prefers-color-scheme: dark)').matches)
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', dark ? META_COLORS.dark : META_COLORS.light)
}
