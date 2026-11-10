import { useEffect, type ReactNode } from 'react'
import { Link } from 'react-router'
import { LEGAL_EFFECTIVE_DATE, OPERATOR, PRIVACY, TERMS, type LegalSection } from './legalContent'

/** 이용약관·개인정보처리방침 (D-32). 로그인 없이 볼 수 있다 */
function LegalLayout({ title, sections, children }: { title: string; sections: LegalSection[]; children?: ReactNode }) {
  useEffect(() => {
    document.title = `${title} · Shared Ledger`
    return () => {
      document.title = 'Shared Ledger'
    }
  }, [title])

  return (
    <div className="min-h-dvh px-4 pt-[max(2.5rem,env(safe-area-inset-top))] pb-16">
      <div className="mx-auto max-w-2xl">
        <Link to="/" className="inline-flex items-center gap-2" aria-label="Shared Ledger 홈">
          <img src="/favicon.svg" alt="" className="size-7" />
          <span className="font-bold tracking-tight">Shared Ledger</span>
        </Link>

        <main className="mt-8 rounded-card bg-surface p-6 shadow-card ring-1 ring-line sm:p-10">
          <h1 className="text-2xl font-bold tracking-tight">{title}</h1>
          <p className="mt-2 text-sm text-ink-muted">시행일 {LEGAL_EFFECTIVE_DATE}</p>

          <div className="mt-8 space-y-8">
            {sections.map((section) => (
              <section key={section.title}>
                <h2 className="text-base font-semibold">{section.title}</h2>
                {section.paragraphs?.map((p) => (
                  <p key={p} className="mt-2 text-[15px] leading-relaxed text-ink">{p}</p>
                ))}
                {section.items && (
                  <ul className="mt-2 list-disc space-y-1.5 pl-5 text-[15px] leading-relaxed text-ink">
                    {section.items.map((item) => <li key={item}>{item}</li>)}
                  </ul>
                )}
              </section>
            ))}
            {children}
          </div>
        </main>

        <nav className="mt-6 flex justify-center gap-4 text-sm text-ink-muted" aria-label="약관">
          <Link to="/terms" className="hover:text-ink">이용약관</Link>
          <Link to="/privacy" className="hover:text-ink">개인정보처리방침</Link>
        </nav>
      </div>
    </div>
  )
}

export function TermsPage() {
  return <LegalLayout title="이용약관" sections={TERMS} />
}

export function PrivacyPage() {
  return (
    <LegalLayout title="개인정보처리방침" sections={PRIVACY}>
      <section>
        <h2 className="text-base font-semibold">9. 개인정보 보호책임자와 문의</h2>
        <ul className="mt-2 space-y-1.5 text-[15px] leading-relaxed text-ink">
          <li>개인정보 보호책임자: {OPERATOR.name}</li>
          <li>
            문의:{' '}
            <a href={`mailto:${OPERATOR.email}`} className="font-medium text-accent-strong underline underline-offset-4">
              {OPERATOR.email}
            </a>
          </li>
        </ul>
        <p className="mt-3 text-[15px] leading-relaxed text-ink">
          개인정보 침해에 대한 신고·상담은 개인정보침해신고센터(국번 없이 118)와 개인정보분쟁조정위원회(1833-6972)에도 할 수 있습니다.
        </p>
      </section>
    </LegalLayout>
  )
}
