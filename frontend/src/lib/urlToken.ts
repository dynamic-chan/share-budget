/**
 * 메일 링크(#token=...)의 토큰을 읽는다. `#` 뒤 값은 서버 로그·외부 요청의 Referer 에 실리지 않는다.
 * 비밀번호 재설정(D-31)·이메일 인증(D-50) 링크가 같이 쓴다.
 */
export function readTokenFromHash(): string | null {
  return new URLSearchParams(window.location.hash.slice(1)).get('token')
}

/** 토큰을 읽은 뒤 주소창·방문 기록에서 지운다 */
export function clearHashFromUrl() {
  if (window.location.hash) {
    window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search)
  }
}
