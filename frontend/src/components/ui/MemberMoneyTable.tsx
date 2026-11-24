import { Amount } from '@/components/ui/Amount'
import { cn } from '@/lib/cn'

interface MemberMoney {
  userId: number
  nickname: string
  paid: number
  burden: number
  /** 결제 − 부담. 양수 = 받을 돈, 음수 = 보낼 돈 */
  balance: number
}

interface MemberMoneyTableProps {
  members: MemberMoney[]
  /** 화면 읽기 프로그램용 표 제목 */
  caption: string
  /** 마지막(차액) 열 제목 */
  balanceLabel: string
  className?: string
}

/**
 * 구성원별 결제·부담·차액 표 (통계 구성원 카드, 정산 잔액).
 * 열 너비를 고정(table-fixed)하고 금액은 칸 너비에 맞춰 글자를 줄여(`fit`) 좁은 화면(320px)에서도 카드를 넘지 않는다.
 */
export function MemberMoneyTable({ members, caption, balanceLabel, className }: MemberMoneyTableProps) {
  const head = 'break-keep py-2 pl-2 text-right align-bottom font-medium'
  return (
    <table className={cn('w-full table-fixed text-xs sm:text-sm', className)}>
      <caption className="sr-only">{caption}</caption>
      <colgroup>
        <col className="w-[22%]" />
        <col />
        <col />
        <col />
      </colgroup>
      <thead>
        <tr className="text-left text-xs text-ink-muted">
          <th scope="col" className="py-2 align-bottom font-medium">구성원</th>
          <th scope="col" className={head}>결제</th>
          <th scope="col" className={head}>부담</th>
          <th scope="col" className={head}>{balanceLabel}</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-line">
        {members.map((m) => (
          <tr key={m.userId}>
            <th scope="row" className="break-keep wrap-anywhere py-2.5 pr-1 text-left font-medium">{m.nickname}</th>
            <td className="py-2.5 pl-2 text-right"><div className="@container"><Amount value={m.paid} fit /></div></td>
            <td className="py-2.5 pl-2 text-right"><div className="@container"><Amount value={m.burden} fit /></div></td>
            <td className="py-2.5 pl-2 text-right"><div className="@container"><Amount value={m.balance} net fit /></div></td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
