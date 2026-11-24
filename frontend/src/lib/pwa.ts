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

export interface BrowserInfo {
  /** 아이폰·아이패드 — 브라우저가 설치 창을 띄우지 못해 "공유 → 홈 화면에 추가" 안내가 필요하다 */
  ios: boolean
  /** 아이폰의 Safari (크롬·엣지 등 다른 브라우저는 공유 버튼 위치가 다르다) */
  iosSafari: boolean
  android: boolean
  /** 삼성 인터넷 — 설치 창 이벤트가 오지 않으면 메뉴의 "현재 페이지 추가"로 안내 */
  samsung: boolean
  /** 카카오톡·네이버·인스타그램 등 앱 안의 브라우저 — 설치할 수 없어 일반 브라우저로 열어야 한다 */
  inApp: boolean
  /** 카카오톡 안 브라우저 — 카카오가 제공하는 "기본 브라우저로 열기" 주소를 쓸 수 있다 */
  kakao: boolean
}

/** 설치 방법을 정하기 위한 브라우저 구분 (D-33·D-47) */
export function detectBrowser(ua: string = navigator.userAgent, touchPoints: number = navigator.maxTouchPoints): BrowserInfo {
  const ios = /iPhone|iPad|iPod/i.test(ua) || (/Macintosh/.test(ua) && touchPoints > 1)
  const android = !ios && /Android/i.test(ua)
  const kakao = /KAKAOTALK/i.test(ua)
  const inApp = kakao || /NAVER\(inapp|Instagram|FBAN|FBAV|Line\/|DaumApps|everytimeApp|; wv\)/i.test(ua)
  const iosSafari = ios && !inApp && /Safari\//.test(ua) && !/CriOS|FxiOS|EdgiOS|OPiOS|OPT\/|YaBrowser|Whale|GSA\//.test(ua)
  const samsung = android && !inApp && /SamsungBrowser/i.test(ua)
  return { ios, iosSafari, android, samsung, inApp, kakao }
}

/**
 * 앱 안 브라우저에서 이 화면을 휴대폰 기본 브라우저로 여는 주소. 열 방법이 없으면 null (아이폰의 카카오톡 외 앱 — 메뉴 안내만)
 * - 카카오톡: 카카오가 제공하는 `kakaotalk://web/openExternal` (안드로이드·아이폰 모두)
 * - 그 밖의 안드로이드 앱(네이버 등): 안드로이드 intent 주소 — 패키지를 정하지 않아 기본 브라우저(삼성 인터넷·크롬 등)가 연다
 */
export function externalBrowserUrl(browser: BrowserInfo, href: string = window.location.href): string | null {
  if (!browser.inApp) return null
  if (browser.kakao) return `kakaotalk://web/openExternal?url=${encodeURIComponent(href)}`
  if (!browser.android) return null
  const url = new URL(href)
  return `intent://${url.host}${url.pathname}${url.search}#Intent;scheme=${url.protocol.replace(':', '')};action=android.intent.action.VIEW;category=android.intent.category.BROWSABLE;end`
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
  // 설치한 앱으로 열렸으면 이 기기에 설치했다고 기억한다 → 같은 기기 브라우저 탭에서 설치 안내를 다시 띄우지 않는다
  if (isInstalledApp()) useInstallStore.getState().markInstalled()
  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault()
    useInstallStore.getState().setDeferredPrompt(event as BeforeInstallPromptEvent)
  })
  window.addEventListener('appinstalled', () => useInstallStore.getState().markInstalled())
}
