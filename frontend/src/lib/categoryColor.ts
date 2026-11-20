/**
 * 카테고리 색. 카테고리에 색이 지정돼 있으면 그 색, 없으면 이름으로 고정된 색을 고른다(같은 이름 = 항상 같은 색).
 * 흰 글자가 읽히고 라이트·다크 배경 모두에서 구분되는 중간 톤만 사용한다.
 * 지출(빨강)과 혼동되지 않게 빨강 계열과, 디자인 규칙상 보라 계열은 넣지 않는다.
 */
export const CATEGORY_COLORS = ['#2F855A', '#2B6CB0', '#C05621', '#B83280', '#2C7A7B', '#975A16', '#4A5568', '#5A7D1A'] as const

export function categoryColor(name: string | null | undefined, explicit?: string | null): string {
  if (explicit) return explicit
  if (!name) return '#4A5568'
  let hash = 0
  for (const ch of name) hash = (hash * 31 + ch.codePointAt(0)!) >>> 0
  return CATEGORY_COLORS[hash % CATEGORY_COLORS.length]!
}

/** 거래·통계에 붙은 카테고리 색 — 세부 항목은 상위 이름·색을 따른다 */
export function categoryTone(ref: { name: string; color: string | null; parentName?: string | null } | null | undefined): string {
  if (!ref) return 'var(--color-ink-subtle)'
  return categoryColor(ref.parentName ?? ref.name, ref.color)
}

/** 표시 이름 — 세부 항목은 "상위 › 세부" */
export function categoryLabel(ref: { name: string; parentName?: string | null } | null | undefined, empty = '미분류'): string {
  if (!ref) return empty
  return ref.parentName ? `${ref.parentName} › ${ref.name}` : ref.name
}
