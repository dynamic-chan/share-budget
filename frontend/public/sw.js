// Shared Ledger 서비스 워커 (D-33) — 앱 설치(PWA)를 위한 최소 구성.
// 아무것도 캐시하지 않는다: 가계부 데이터·화면을 기기에 남기지 않고(공용·분실 기기 대비), 항상 서버의 최신 상태를 보여 준다.
// fetch 핸들러를 두지 않으므로 모든 요청은 서비스 워커를 거치지 않고 그대로 네트워크로 간다.

self.addEventListener('install', () => {
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim())
})
