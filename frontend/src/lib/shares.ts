import type { ShareType } from '@/api/transactions'

/**
 * 부담액 미리보기 — 백엔드 ShareCalculator 와 같은 규칙 (최종 계산은 서버).
 * 원 단위 내림 분배, 나머지는 결제자(없으면 첫 부담자)에게.
 */
export interface ShareRow {
  userId: number
  ratio?: number
  amount?: number
}

export type SharePreview = { ok: true; amounts: Map<number, number> } | { ok: false; message: string }

export function previewShares(total: number, type: ShareType, payerId: number, rows: ShareRow[]): SharePreview {
  if (!Number.isInteger(total) || total <= 0) return { ok: false, message: '금액을 먼저 입력해 주세요.' }
  if (rows.length === 0) return { ok: false, message: '부담할 사람을 한 명 이상 선택해 주세요.' }

  const amounts = new Map<number, number>()
  if (type === 'AMOUNT') {
    let sum = 0
    for (const r of rows) {
      const a = r.amount ?? 0
      if (!Number.isInteger(a) || a < 0) return { ok: false, message: '부담 금액은 0원 이상의 원 단위로 입력해 주세요.' }
      amounts.set(r.userId, a)
      sum += a
    }
    if (sum !== total) return { ok: false, message: `부담 금액 합계가 ${(total - sum).toLocaleString('ko-KR')}원 ${sum < total ? '부족해요' : '많아요'}.` }
    return { ok: true, amounts }
  }

  if (type === 'EQUAL') {
    const each = Math.floor(total / rows.length)
    rows.forEach((r) => amounts.set(r.userId, each))
  } else {
    // 비율은 소수 4자리까지 → 정수 연산으로 부동소수점 오차 방지
    const scaled = rows.map((r) => Math.round((r.ratio ?? 0) * 10_000))
    if (scaled.some((s) => s < 0 || s > 1_000_000)) return { ok: false, message: '비율은 0~100 사이로 입력해 주세요.' }
    const sum = scaled.reduce((a, b) => a + b, 0)
    if (sum !== 1_000_000) return { ok: false, message: `비율 합계가 ${sum / 10_000}%예요. 100%가 되도록 맞춰 주세요.` }
    rows.forEach((r, i) => amounts.set(r.userId, Math.floor((total * scaled[i]!) / 1_000_000)))
  }

  const allocated = [...amounts.values()].reduce((a, b) => a + b, 0)
  const target = rows.some((r) => r.userId === payerId) ? payerId : rows[0]!.userId
  amounts.set(target, (amounts.get(target) ?? 0) + (total - allocated))
  return { ok: true, amounts }
}

/** "12,345" 같은 입력 → 12345. 숫자가 아니면 null */
export function parseWon(input: string): number | null {
  const digits = input.replace(/[^\d]/g, '')
  if (!digits) return null
  const n = Number(digits)
  return Number.isSafeInteger(n) ? n : null
}
