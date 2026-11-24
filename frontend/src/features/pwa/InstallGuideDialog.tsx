import { useEffect, useId, useRef, type ReactNode } from 'react'
import { Button } from '@/components/ui/Button'
import { CopyButton } from '@/components/ui/CopyButton'
import { Icon } from '@/components/ui/Icon'
import { externalBrowserUrl, type BrowserInfo } from '@/lib/pwa'

export type InstallGuideKind = 'ios' | 'android' | 'inapp'

const TITLE: Record<InstallGuideKind, string> = {
  ios: '홈 화면에 앱 추가하기',
  android: '홈 화면에 앱 추가하기',
  inapp: '기본 브라우저에서 설치해 주세요',
}

/**
 * 브라우저가 설치 창을 띄울 수 없을 때 직접 설치하는 순서를 보여 준다 (D-33·D-47)
 * - ios: Safari(iOS 26 은 공유 버튼이 ⋯ 메뉴 안) / 크롬 등 다른 브라우저(주소창 공유 버튼)
 * - android: 삼성 인터넷(메뉴 ≡ → 현재 페이지 추가) / 크롬 등(⋮ → 홈 화면에 추가)
 * - inapp: 카카오톡·네이버 앱 안 — 기본 브라우저로 여는 버튼(안드로이드, 카카오톡) + 메뉴 안내 + 주소 복사
 */
export function InstallGuideDialog({ kind, browser, onClose }: { kind: InstallGuideKind | null; browser: BrowserInfo; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (kind && !dialog.open) dialog.showModal()
    if (!kind && dialog.open) dialog.close()
  }, [kind])

  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      className="m-auto w-[min(26rem,calc(100vw-2rem))] rounded-card bg-surface p-6 text-left text-ink shadow-xl backdrop:bg-ink/40"
    >
      <div className="flex items-start justify-between gap-3">
        <h2 id={titleId} className="text-lg font-bold">
          {kind && TITLE[kind]}
        </h2>
        <button
          type="button"
          onClick={onClose}
          aria-label="닫기"
          className="-mt-2.5 -mr-3 flex size-11 shrink-0 items-center justify-center rounded-xl text-ink-muted hover:text-ink"
        >
          <Icon name="close" size={20} />
        </button>
      </div>

      {kind === 'ios' && <IosSteps safari={browser.iosSafari} />}
      {kind === 'android' && <AndroidSteps samsung={browser.samsung} />}
      {kind === 'inapp' && <InAppSteps browser={browser} />}

      <div className="mt-6 flex justify-end">
        <Button variant="secondary" onClick={onClose}>
          확인
        </Button>
      </div>
    </dialog>
  )
}

function Step({ n, children }: { n: number; children: ReactNode }) {
  return (
    <li className="flex gap-3">
      <span className="flex size-6 shrink-0 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent">{n}</span>
      <span className="leading-relaxed">{children}</span>
    </li>
  )
}

function ShareIcon() {
  return (
    <span className="mx-1 inline-flex translate-y-1 rounded-md bg-accent-soft p-0.5 text-accent-strong">
      <Icon name="share" size={18} />
    </span>
  )
}

function MenuMark({ children }: { children: ReactNode }) {
  return <b className="mx-0.5 inline-flex min-w-6 justify-center rounded-md bg-accent-soft px-1 text-accent-strong">{children}</b>
}

function IosSteps({ safari }: { safari: boolean }) {
  return (
    <>
      <ol className="mt-4 space-y-3 text-[15px]">
        {safari ? (
          <Step n={1}>
            공유 버튼<ShareIcon />을 눌러요. 화면 아래에 없으면 주소창 옆 <MenuMark>⋯</MenuMark> 을 누른 뒤 <b>공유</b>를 눌러요
          </Step>
        ) : (
          <Step n={1}>
            주소창 오른쪽(또는 메뉴 안)의 공유 버튼<ShareIcon />을 눌러요
          </Step>
        )}
        <Step n={2}>
          목록에서 <b>홈 화면에 추가</b>를 눌러요. 안 보이면 목록을 위로 밀거나 <b>더 보기</b>를 눌러 보세요
        </Step>
        <Step n={3}>
          <b>웹 앱으로 열기</b>가 보이면 켠 채로 두고, 오른쪽 위 <b>추가</b>를 누르면 홈 화면에 아이콘이 생겨요
        </Step>
      </ol>
      <p className="mt-4 text-sm text-ink-muted">
        {safari ? '' : '목록에 홈 화면에 추가가 없으면 Safari로 열어 주세요. '}설치한 앱에서는 처음 한 번 다시 로그인해 주세요.
      </p>
    </>
  )
}

function AndroidSteps({ samsung }: { samsung: boolean }) {
  return (
    <>
      <ol className="mt-4 space-y-3 text-[15px]">
        {samsung ? (
          <>
            <Step n={1}>
              화면 아래 메뉴 <MenuMark>≡</MenuMark> 를 눌러요
            </Step>
            <Step n={2}>
              <b>현재 페이지 추가</b>(또는 <b>페이지 추가</b>)를 누르고 <b>홈 화면</b>을 골라요
            </Step>
            <Step n={3}>
              <b>추가</b>를 누르면 홈 화면에 아이콘이 생겨요
            </Step>
          </>
        ) : (
          <>
            <Step n={1}>
              주소창 오른쪽 메뉴 <MenuMark>⋮</MenuMark> 를 눌러요
            </Step>
            <Step n={2}>
              <b>홈 화면에 추가</b> 또는 <b>앱 설치</b>를 눌러요
            </Step>
            <Step n={3}>
              <b>설치</b>(또는 <b>추가</b>)를 누르면 홈 화면에 아이콘이 생겨요
            </Step>
          </>
        )}
      </ol>
      <p className="mt-4 text-sm text-ink-muted">
        {samsung ? '주소창에 설치 아이콘이 보이면 그걸 눌러도 돼요. ' : ''}설치한 앱에서는 처음 한 번 다시 로그인해 주세요.
      </p>
    </>
  )
}

function InAppSteps({ browser }: { browser: BrowserInfo }) {
  const openUrl = externalBrowserUrl(browser)
  const origin = window.location.origin
  return (
    <>
      <p className="mt-3 text-[15px]">카카오톡·네이버 같은 앱 안에서 연 화면은 설치할 수 없어요. 휴대폰의 기본 브라우저로 열어 주세요.</p>
      {openUrl && (
        <a
          href={openUrl}
          className="mt-4 flex h-12 items-center justify-center gap-2 rounded-xl bg-accent font-semibold whitespace-nowrap text-on-accent"
        >
          <Icon name="external" size={18} />
          기본 브라우저로 열기
        </a>
      )}
      <p className="mt-4 text-sm text-ink-muted">
        {openUrl ? '안 열리면 ' : ''}화면 위나 아래의 메뉴 <MenuMark>⋯</MenuMark> 또는 <MenuMark>⋮</MenuMark> 에서{' '}
        <b>{browser.ios ? 'Safari로 열기' : '다른 브라우저로 열기'}</b>를 눌러 주세요. 메뉴가 없다면 주소를 복사해{' '}
        {browser.ios ? 'Safari' : '크롬이나 삼성 인터넷'}에 붙여 넣어 주세요.
      </p>
      <div className="mt-3 flex items-center gap-2">
        <code className="min-w-0 flex-1 truncate rounded-lg bg-canvas px-3 py-2 text-sm">{origin}</code>
        <CopyButton value={origin} />
      </div>
    </>
  )
}
