import type { CSSProperties } from 'react'

/**
 * 금액 글자 폭(em) — 앱 금액 서체(font-num = Manrope, semibold, tracking-tight, tabular-nums)로 잰 값.
 * 숫자 0.616 · 쉼표 0.247 · + 0.62 · − 0.565 · 원 0.839 (2026-11-12 측정)
 */
const GLYPH_EM: Record<string, number> = { ',': 0.25, '+': 0.62, '−': 0.57, '원': 0.84 }
const DIGIT_EM = 0.62

/**
 * 좁은 칸에서 금액이 잘리지 않게 할 최대 글자 크기를 CSS 변수 `--fit` 으로 돌려준다.
 * 가장 가까운 `@container`(container-type: inline-size) 의 너비(100cqi)를 글자 폭 합계로 나눈 값이다.
 * 사용: `style={fitFontVar(text)}` + `text-[length:min(<상한>,var(--fit))]`
 */
export function fitFontVar(text: string): CSSProperties {
  const em = [...text].reduce((width, ch) => width + (GLYPH_EM[ch] ?? DIGIT_EM), 0) * 1.03
  return { '--fit': `calc(100cqi / ${em.toFixed(3)})` } as CSSProperties
}
