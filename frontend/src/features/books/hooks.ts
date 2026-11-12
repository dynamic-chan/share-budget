import { useQuery } from '@tanstack/react-query'
import { useEffect } from 'react'
import { useOutletContext } from 'react-router'
import { booksApi, type Book } from '@/api/books'
import { queryKeys } from '@/lib/queryKeys'
import { useBookStore } from '@/stores/bookStore'

export function useBooks() {
  return useQuery({ queryKey: queryKeys.books.list(), queryFn: booksApi.list })
}

/**
 * 현재 선택된 가계부. 저장된 가계부가 목록에 없으면(삭제·나가기) 개인 가계부로 되돌린다.
 */
export function useCurrentBook() {
  const currentBookId = useBookStore((s) => s.currentBookId)
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const books = useBooks()

  const book =
    books.data?.find((b) => b.id === currentBookId) ?? books.data?.find((b) => b.type === 'PERSONAL') ?? null

  useEffect(() => {
    if (book && book.id !== currentBookId) setCurrentBookId(book.id)
  }, [book, currentBookId, setCurrentBookId])

  return { book, books }
}

/** 내 개인 가계부 (사용자당 1개) */
export function usePersonalBook() {
  return useBooks().data?.find((b) => b.type === 'PERSONAL') ?? null
}

/** /books/:bookId 하위 화면에서 BookScope 가 검증한 가계부를 받는다. */
export function useScopedBook() {
  return useOutletContext<Book>()
}

/** 가계부 표시 색상 (개인 가계부는 개인 영역 색) */
export function bookColor(book: Pick<Book, 'type' | 'color'>) {
  if (book.type === 'PERSONAL') return 'var(--color-personal)'
  return book.color ?? 'var(--color-shared)'
}

export const BOOK_COLORS = ['#0C7364', '#2563EB', '#D97706', '#DB2777', '#0891B2', '#65A30D', '#475569'] as const
