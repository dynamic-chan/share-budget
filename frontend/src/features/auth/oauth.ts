import { useQuery } from '@tanstack/react-query'
import { authApi } from '@/api/auth'

/** 간편 로그인 제공자 목록 — 서버에 키가 설정된 것만 온다. 거의 바뀌지 않으므로 오래 캐시한다 (D-37) */
export function useOAuthProviders() {
  return useQuery({ queryKey: ['oauth-providers'], queryFn: authApi.oauthProviders, staleTime: 60 * 60 * 1000, retry: 1 })
}

/** 결과 화면 오류 코드 → 안내 문구 (서버는 /oauth/result 주소에 코드만 싣는다) */
export const OAUTH_ERROR_MESSAGES: Record<string, string> = {
  OAUTH_CANCELLED: '로그인을 취소했어요.',
  OAUTH_STATE_INVALID: '로그인 요청이 만료되었거나 올바르지 않아요. 처음부터 다시 시도해 주세요.',
  OAUTH_PROVIDER_ERROR: '로그인 서비스와 연결하지 못했어요. 잠시 후 다시 시도해 주세요.',
  OAUTH_PROVIDER_DISABLED: '지금은 사용할 수 없는 로그인 방법이에요.',
  OAUTH_EMAIL_IN_USE: '이 이메일로 가입한 계정이 있어요. 이메일로 로그인한 뒤 설정 > 로그인 수단에서 연결해 주세요.',
  OAUTH_ALREADY_LINKED: '이 소셜 계정은 이미 다른 같이가 계정에 연결되어 있어요. 그 계정으로 로그인해 연결을 해제하거나, 그 계정이 필요 없다면 탈퇴한 뒤 다시 연결해 주세요.',
  OAUTH_PROVIDER_ALREADY_LINKED: '같은 서비스의 다른 계정이 이미 연결되어 있어요. 먼저 연결을 해제해 주세요.',
}
