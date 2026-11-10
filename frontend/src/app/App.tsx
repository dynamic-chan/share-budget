import { QueryClientProvider, useQuery } from '@tanstack/react-query'
import { useEffect } from 'react'
import { RouterProvider } from 'react-router'
import { restoreSession } from '@/api/session'
import { usersApi } from '@/api/users'
import { applyTheme, syncThemeColorMeta } from '@/lib/theme'
import { useAuthStore } from '@/stores/authStore'
import { queryClient } from './queryClient'
import { router } from './router'

export function App() {
  // 새로고침 후 HttpOnly Refresh 쿠키로 로그인 상태를 복구한다 (StrictMode 중복 호출은 single-flight 로 1회)
  useEffect(() => {
    void restoreSession()
  }, [])

  return (
    <QueryClientProvider client={queryClient}>
      <ThemeSync />
      <RouterProvider router={router} />
    </QueryClientProvider>
  )
}

/** 로그인하면 서버에 저장된 테마를 적용하고, 시스템 테마가 바뀌면 브라우저 상단바 색을 맞춘다 */
function ThemeSync() {
  const authenticated = useAuthStore((s) => s.status === 'authenticated')
  const settings = useQuery({ queryKey: ['settings'], queryFn: usersApi.settings, enabled: authenticated, staleTime: Infinity })

  useEffect(() => {
    if (settings.data) applyTheme(settings.data.theme)
  }, [settings.data])

  useEffect(() => {
    syncThemeColorMeta()
    const media = window.matchMedia('(prefers-color-scheme: dark)')
    media.addEventListener('change', syncThemeColorMeta)
    return () => media.removeEventListener('change', syncThemeColorMeta)
  }, [])

  return null
}
