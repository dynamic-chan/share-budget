import { useEffect } from 'react'
import { Navigate, useNavigate, useSearchParams } from 'react-router'
import { FullScreenLoader } from '@/components/ui/FullScreenLoader'
import { holdSharedText, peekSharedText } from '@/lib/sharedText'
import { useAuthStore } from '@/stores/authStore'
import type { ImportLocationState } from './ImportPage'

/**
 * 결제 문자 공유받기 (/share, D-54). 안드로이드 문자 앱의 ‘공유’ → 설치한 같이가 → 이 주소(?text=).
 * ① 문자를 메모리에 맡기고 주소를 `/share` 로 바꿔 치운다(방문 기록·로그인 화면 주소에 남지 않게). 서버 접속 기록은 nginx 에서 끈다.
 * ② 로그인 전이면 로그인 화면(`redirect=/share`)으로, 로그인 후 돌아오면
 * ③ 마지막으로 기록한 가계부(없으면 개인 가계부)의 가져오기 화면에 화면 이동 상태로 넘긴다. 가져오기 화면이 읽고 지운다.
 */
export function ShareTargetPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const status = useAuthStore((s) => s.status)
  const user = useAuthStore((s) => s.user)
  const incoming = [params.get('title'), params.get('text')].filter((v): v is string => !!v?.trim()).join('\n')
  const hasParams = params.has('text') || params.has('title')

  useEffect(() => {
    if (!hasParams) return
    if (incoming) holdSharedText(incoming)
    navigate('/share', { replace: true })
  }, [hasParams, incoming, navigate])

  if (hasParams || status === 'unknown') return <FullScreenLoader />
  if (status === 'anonymous') return <Navigate to={`/login?redirect=${encodeURIComponent('/share')}`} replace />

  const bookId = user?.lastUsedBookId ?? user?.personalBookId
  if (!bookId) return <Navigate to="/books" replace />
  const text = peekSharedText()
  const state: ImportLocationState | undefined = text ? { sharedText: text } : undefined
  return <Navigate to={`/books/${bookId}/import`} replace state={state} />
}
