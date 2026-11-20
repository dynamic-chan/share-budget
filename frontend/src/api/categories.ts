import { request } from './client'
import type { Category, TransactionType } from './transactions'

const base = (bookId: number) => `/books/${bookId}/categories`

export interface CategoryUsage {
  categoryId: number
  count: number
}

export interface SaveCategoryBody {
  name: string
  color?: string | null
  sortOrder?: number | null
}

/** 카테고리 관리 (D-17, D-40). 목록 조회는 referenceApi.categories */
export const categoriesApi = {
  /** 카테고리별 거래 수 (내가 볼 수 있는 거래 기준) */
  usage: (bookId: number) => request<CategoryUsage[]>({ method: 'GET', url: `${base(bookId)}/usage` }),
  create: (bookId: number, body: SaveCategoryBody & { type: TransactionType; parentId?: number | null }) =>
    request<Category>({ method: 'POST', url: base(bookId), data: body }),
  update: (bookId: number, id: number, body: SaveCategoryBody) =>
    request<Category>({ method: 'PATCH', url: `${base(bookId)}/${id}`, data: body }),
  remove: (bookId: number, id: number) => request<null>({ method: 'DELETE', url: `${base(bookId)}/${id}` }),
  hide: (bookId: number, categoryIds: number[]) =>
    request<null>({ method: 'POST', url: `${base(bookId)}/hidden`, data: { categoryIds } }),
  show: (bookId: number, id: number) => request<null>({ method: 'DELETE', url: `${base(bookId)}/hidden/${id}` }),
}
