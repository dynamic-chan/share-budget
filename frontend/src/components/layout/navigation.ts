import { useBookStore } from '@/stores/bookStore'
import type { IconName } from '@/components/ui/Icon'

export interface NavItem {
  key: string
  label: string
  icon: IconName
  to: string
  /** true 면 경로가 정확히 일치할 때만 활성 표시 */
  end?: boolean
}

/**
 * 현재 가계부 기준 내비게이션 경로.
 * 가계부를 아직 선택하지 않았으면 가계부 메뉴는 가계부 선택 화면(/books)으로 보낸다.
 */
export function useNavItems() {
  const bookId = useBookStore((s) => s.currentBookId)
  const bookPath = (sub: string) => (bookId ? `/books/${bookId}/${sub}` : '/books')

  const home: NavItem = { key: 'home', label: '홈', icon: 'home', to: '/', end: true }
  const calendar: NavItem = { key: 'calendar', label: '달력', icon: 'calendar', to: bookPath('calendar') }
  const transactions: NavItem = { key: 'transactions', label: '거래 내역', icon: 'list', to: bookPath('transactions') }
  const newTransaction: NavItem = { key: 'new', label: '거래 등록', icon: 'plus', to: bookPath('transactions/new') }
  const importStatement: NavItem = { key: 'import', label: '명세서 가져오기', icon: 'upload', to: bookPath('import') }
  const stats: NavItem ={ key: 'stats', label: '통계', icon: 'chart', to: bookPath('stats') }
  const budgets: NavItem = { key: 'budgets', label: '예산', icon: 'wallet', to: bookPath('budgets') }
  const settlements: NavItem = { key: 'settlements', label: '정산', icon: 'swap', to: bookPath('settlements') }
  const members: NavItem = { key: 'members', label: '구성원', icon: 'users', to: bookPath('members') }
  const categories: NavItem = { key: 'categories', label: '카테고리', icon: 'tag', to: bookPath('categories') }
  const settings: NavItem = { key: 'settings', label: '설정', icon: 'settings', to: '/settings' }
  const more: NavItem = { key: 'more', label: '더보기', icon: 'more', to: '/more' }

  return {
    /** PC 사이드바 (설정·로그아웃은 하단 UserMenu) */
    sidebar: [home, calendar, transactions, importStatement, stats, budgets, settlements, members, categories],
    /** 모바일 하단 탭 (가운데 = 거래 등록) */
    bottom: { left: [home, calendar], center: newTransaction, right: [stats, more] },
    /** 모바일 더보기 화면 */
    more: [transactions, importStatement, budgets, settlements, members, categories, settings],
  }
}
