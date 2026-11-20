import type { Category, TransactionType } from '@/api/transactions'

export interface CategoryNode extends Category {
  children: Category[]
}

/**
 * 최상위 카테고리 + 세부 항목 트리 (서버 정렬 순서 유지).
 * pickable 이면 이 가계부에서 숨긴 기본 카테고리를 뺀다 — 단 keepId(지금 고른 값)가 들어 있는 항목은 남긴다.
 */
export function categoryTree(
  categories: Category[],
  type?: TransactionType,
  options: { pickable?: boolean; keepId?: number | null } = {},
): CategoryNode[] {
  const { pickable = false, keepId = null } = options
  const visible = (c: Category) => !pickable || !c.hidden || c.id === keepId
  const tops = categories.filter((c) => c.parentId == null && (!type || c.type === type))
  return tops
    .map((top) => ({
      ...top,
      children: categories.filter((c) => c.parentId === top.id && visible(c)),
    }))
    .filter((node) => visible(node) || node.children.length > 0)
}

/** <select> 용 평평한 목록. 세부 항목은 "상위 › 세부" */
export function categoryOptions(
  categories: Category[],
  type?: TransactionType,
  keepId?: number | null,
): { id: number; label: string; child: boolean }[] {
  return categoryTree(categories, type, { pickable: true, keepId }).flatMap((node) => [
    { id: node.id, label: node.name, child: false },
    ...node.children.map((c) => ({ id: c.id, label: `${node.name} › ${c.name}`, child: true })),
  ])
}
