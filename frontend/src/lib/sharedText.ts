/**
 * 공유받은 결제 문자 잠시 맡기기 (D-54). 메모리에만 두고 저장소(localStorage 등)에는 쓰지 않는다.
 * 로그인을 거쳐도 같은 페이지 안에서 이동하면 남아 있고, 새로 고침·창 닫기·간편 로그인(페이지 이동)이면 사라진다.
 */
let held: string | null = null

export function holdSharedText(text: string) {
  held = text
}

export function peekSharedText(): string | null {
  return held
}

export function clearSharedText() {
  held = null
}
