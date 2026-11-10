import { useMutation } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { logout } from '@/api/session'

/** 로그아웃: 서버의 Refresh Token 폐기 → 로컬 세션·캐시 정리 → 로그인 화면 */
export function useLogout() {
  const navigate = useNavigate()
  return useMutation({
    mutationFn: logout,
    onSettled: () => navigate('/login', { replace: true }),
  })
}
