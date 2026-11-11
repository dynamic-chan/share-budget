import { useInstallStore, type BeforeInstallPromptEvent } from '@/stores/installStore'

/**
 * 설치형 웹앱(PWA, D-33). 설치 조건을 맞추는 최소 서비스 워커만 등록하고, 데이터는 캐시하지 않는다(public/sw.js).
 */

/** 홈 화면에 설치한 앱으로 열렸는지 (안드로이드·데스크톱: display-mode, 아이폰 Safari: navigator.standalone) */
export function isInstalledApp(): boolean {
  if (typeof window === 'undefined') return false
  const iosStandalone = (navigator as Navigator & { standalone?: boolean }).standalone === true
  return iosStandalone || window.matchMedia('(display-mode: standalone)').matches
}

/**
 * 설치 방법을 정하기 위한 브라우저 구분.
 * - ios: 아이폰·아이패드 — 브라우저가 설치 창을 띄우지 못해 "공유 → 홈 화면에 추가" 안내가 필요하다
 * - inApp: 카카오톡·네이버·인스타그램 등 앱 안의 브라우저 — 설치할 수 없어 일반 브라우저로 열어야 한다
 */
export function detectBrowser(ua: string = navigator.userAgent) {
  const ios = /iPhone|iPad|iPod/i.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1)
  const inApp = /KAKAOTALK|NAVER\(inapp|Instagram|FBAN|FBAV|Line\/|DaumApps|everytimeApp|; wv\)/i.test(ua)
  return { ios, inApp }
}

/** 운영 빌드에서만 등록한다 — 개발 서버(HMR)에 서비스 워커가 끼어들지 않게 */
export function registerServiceWorker() {
  if (!import.meta.env.PROD || !('serviceWorker' in navigator)) return
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {
      // 등록에 실패해도 웹 화면은 그대로 쓸 수 있다 (설치만 안 될 뿐)
    })
  })
}

/**
 * 크롬 계열의 설치 이벤트를 앱 시작 때부터 받아 둔다 — 화면이 그려지기 전에 올 수 있다.
 * 브라우저 기본 설치 안내 대신 우리 버튼(대시보드 안내 띠·설정·로그인)에서 설치 창을 띄운다.
 */
export function listenInstallPrompt() {
  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault()
    useInstallStore.getState().setDeferredPrompt(event as BeforeInstallPromptEvent)
  })
  window.addEventListener('appinstalled', () => useInstallStore.getState().markInstalled())
}
