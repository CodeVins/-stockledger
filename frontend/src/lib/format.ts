import type { LedgerReason, LedgerType, CountStatus, Pack, PoStatus, ReorderSuggestion, StockSort, Role, TransferStatus } from './types'

export type Tone = 'danger' | 'warn' | 'info' | 'ok' | 'muted'

const qtyFmt = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 3 })
export const fmtQty = (v: number | null | undefined) => (v == null ? '-' : qtyFmt.format(v))
export const fmtSigned = (v: number) => (v > 0 ? '+' : v < 0 ? '−' : '') + qtyFmt.format(Math.abs(v))

const dt = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false,
})
/** "12/14 18:19" (KST) */
export function fmtDateTime(iso: string | null | undefined) {
  if (!iso) return '-'
  const p = Object.fromEntries(dt.formatToParts(new Date(iso)).map((x) => [x.type, x.value]))
  return `${p.month}/${p.day} ${p.hour}:${p.minute}`
}
/** LocalDate(yyyy-MM-dd)는 그대로 짧게. */
export const fmtDate = (d: string | null | undefined) => (d ? d.slice(5).replace('-', '/') : '-')

export const roleLabel: Record<Role, string> = { OWNER: '사장', MANAGER: '매니저', STAFF: '직원' }

export const poStatus: Record<PoStatus, [string, Tone]> = {
  DRAFT: ['작성 중', 'warn'],
  ORDERED: ['주문함', 'info'],
  PARTIALLY_RECEIVED: ['일부 입고', 'info'],
  RECEIVED: ['입고 완료', 'ok'],
  CLOSED: ['마감', 'muted'],
  CANCELED: ['취소', 'muted'],
}

export const transferStatus: Record<TransferStatus, [string, Tone]> = {
  REQUESTED: ['요청됨', 'warn'],
  SHIPPED: ['이동 중', 'info'],
  RECEIVED: ['도착', 'ok'],
  CANCELED: ['취소', 'muted'],
}

export const ledgerTypeLabel: Record<LedgerType, string> = {
  RECEIPT: '입고',
  ISSUE: '출고',
  RETURN_IN: '고객 반품',
  RETURN_OUT: '공급처 반품',
  DISPOSAL: '폐기',
  TRANSFER_OUT: '이동 출발',
  TRANSFER_IN: '이동 도착',
  ADJUSTMENT: '조정',
}

export const reasonLabel: Record<LedgerReason, string> = {
  OPENING: '초기 재고',
  SALE: '판매',
  USAGE: '매장 사용',
  EXPIRED: '유통기한',
  DAMAGED: '파손',
  OTHER: '기타',
  CORRECTION: '정정',
  TRANSIT_LOSS: '이동 손실',
  COUNT: '실사',
}

/** 오늘(KST) 기준 지난달 yyyy-MM. */
export function lastMonth(): string {
  const now = new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Seoul' }))
  now.setDate(1)
  now.setMonth(now.getMonth() - 1)
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

/** 수량 입력값 검사: 0보다 크고 소수 3자리까지. 통과하면 숫자, 아니면 null. allowZero면 0 허용. */
export function parseQty(s: string, allowZero = false): number | null {
  const t = s.replace(/[,\s]/g, '')
  if (!/^\d+(\.\d{1,3})?$/.test(t)) return null
  const n = Number(t)
  return n > 0 || (allowZero && n === 0) ? n : null
}

/** 입고를 날짜별로 나눌 때 추가 칸 수량. 빈칸은 0, 하나라도 형식 오류면 null. */
export function parseExtras(extras: string[]): number[] | null {
  const ns = extras.map((s) => (s.trim() === '' ? 0 : parseQty(s, true)))
  return ns.some((n) => n == null) ? null : (ns as number[])
}

/** 첫 칸(직접 안 고쳤을 때) = 남은 주문 − 추가 칸 합, 0 미만은 0. */
export function firstDefault(remaining: number, extras: number[]): number {
  return Math.max(0, Math.round((remaining - extras.reduce((s, n) => s + n, 0)) * 1000) / 1000)
}

const milli = (n: number) => Math.round(n * 1000)

/** 낱개 수량 → 묶음 수 + 남는 낱개. 소수 3자리까지 정수로 계산해 부동소수 오차를 피한다. */
export function splitPack(total: number, size: number): { packs: number; rest: number } {
  const t = milli(total)
  const s = milli(size)
  return { packs: Math.floor(t / s), rest: (t % s) / 1000 }
}

/** 낱개 수량을 담는 데 필요한 묶음 수(올림). */
export function packsFor(qty: number, size: number): number {
  const { packs, rest } = splitPack(qty, size)
  return rest > 0 ? packs + 1 : packs
}

/** 두 칸(묶음·낱개) 글자 → 낱개 합계 글자. 둘 다 빈칸이면 '', 한 칸만 비면 0, 형식 오류는 'NaN'(parseQty가 거부). */
export function joinPack(packs: string, rest: string, size: number): string {
  if (packs.trim() === '' && rest.trim() === '') return ''
  const p = packs.trim() === '' ? 0 : parseQty(packs, true)
  const r = rest.trim() === '' ? 0 : parseQty(rest, true)
  if (p == null || r == null || !Number.isInteger(p)) return 'NaN'
  return String((p * milli(size) + milli(r)) / 1000)
}

/** 발주용 묶음 수(1 이상 정수) → 낱개 수량. */
export function packsToQty(packs: string, size: number): number | null {
  const p = parseQty(packs)
  return p == null || !Number.isInteger(p) ? null : (p * milli(size)) / 1000
}

/** "2박스 (24팩)", "1박스 + 11팩 (23팩)", 한 묶음이 안 되거나 묶음이 없으면 "5팩". */
export function packText(total: number, unit: string, p: Pack): string {
  const plain = `${fmtQty(total)}${unit}`
  if (p.packSize == null) return plain
  const { packs, rest } = splitPack(total, p.packSize)
  if (packs < 1) return plain
  return `${fmtQty(packs)}${p.packName}${rest > 0 ? ` + ${fmtQty(rest)}${unit}` : ''} (${plain})`
}

export const stockSortLabel: Record<StockSort, string> = {
  NAME: '이름순', SHORTAGE: '부족한 순', AVAILABLE: '가용 적은 순', EXPIRY: '유통기한 빠른 순', SKU: 'SKU순',
}

/** 현재고 화면에서 기기에 기억하는 보기(창고는 작업 창고 규칙이 따로 있어 빼고). */
export type StockView = { category: string | null; uncategorized: boolean; sort: StockSort; below: boolean }

/** 기억값 읽기. 없거나 깨졌거나 모르는 정렬이면 그 칸만 기본값. */
export function readStockView(raw: string | null): StockView {
  const def: StockView = { category: null, uncategorized: false, sort: 'NAME', below: false }
  let v: Partial<Record<keyof StockView, unknown>>
  try {
    v = raw ? JSON.parse(raw) : {}
  } catch {
    return def
  }
  if (!v || typeof v !== 'object') return def
  return {
    category: typeof v.category === 'string' && v.category ? v.category : null,
    uncategorized: v.uncategorized === true,
    sort: typeof v.sort === 'string' && v.sort in stockSortLabel ? (v.sort as StockSort) : 'NAME',
    below: v.below === true,
  }
}

/** 발주서 인쇄는 확정 이후만. 작성 중·취소된 발주서가 주문서로 나가지 않게. */
export const canPrintPo = (s: PoStatus) => s === 'ORDERED' || s === 'PARTIALLY_RECEIVED' || s === 'RECEIVED' || s === 'CLOSED'

const wonFmt =new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 0 })
/** "1,234,567" (원 단위) */
export const fmtWon = (n: number) => wonFmt.format(n)

/**
 * 발주서 금액. 단가 있는 줄만 금액(원 단위 반올림), 합계는 모든 줄에 단가가 있을 때만(아니면 null).
 * 수량 소수 3자리 × 단가 소수 2자리를 정수로 곱해 부동소수 오차를 피한다. 묶음 줄은 묶음 수 × 묶음 단가.
 */
export function poAmounts(lines: { orderedQty: number; unitPrice: number | null; packSize?: number | null }[]): { amounts: (number | null)[]; total: number | null } {
  const amounts = lines.map((l) => {
    if (l.unitPrice == null) return null
    const qty = l.packSize == null ? l.orderedQty : splitPack(l.orderedQty, l.packSize).packs
    const n = milli(qty) * Math.round(l.unitPrice * 100) // 1/100000원
    return Math.floor((n + 50000) / 100000)
  })
  const total = amounts.some((a) => a == null) ? null : amounts.reduce<number>((s, a) => s + (a as number), 0)
  return { amounts, total }
}

/** "원두 B, 컵 12oz 외 1" — 발주서를 품목으로 알아보게. */
export function itemsLabel(names: string[], max = 2) {
  if (names.length === 0) return ''
  const head = names.slice(0, max).join(', ')
  return names.length > max ? `${head} 외 ${names.length - max}` : head
}

export const countStatus: Record<CountStatus, [string, Tone]> = {
  OPEN: ['세는 중', 'warn'],
  COMPLETED: ['확정', 'ok'],
  CANCELED: ['취소', 'muted'],
}

/** 권장 발주 수량과 근거 한 줄. 보유 = 가용 + 오는 중(이동), 진행 중 발주는 따로 적는다. */
export function suggestionText(s: ReorderSuggestion, unit: string): string {
  if (s.suggestedQty == null) return '사용 기록 부족 (최근 28일 출고 없음)'
  const have = s.available + s.inTransit
  const onOrder = s.onOrder > 0 ? ` − 주문 중 ${fmtQty(s.onOrder)}` : ''
  // 서버가 묶음 배수로 올려 준다
  const qty = `${fmtQty(s.suggestedQty)}${unit}`
  const amount = s.packSize == null ? qty : `${fmtQty(splitPack(s.suggestedQty, s.packSize).packs)}${s.packName}(${qty})`
  const head = s.suggestedQty === 0 ? '주문 안 해도 됨' : `권장 ${amount}`
  return `${head} (하루 ${fmtQty(s.dailyUsage)} × ${s.leadTimeDays + 7}일 + 안전 ${fmtQty(s.safetyStock)} − 보유 ${fmtQty(have)}${onOrder})`
}

export type CountInputAction = { kind: 'skip' } | { kind: 'delete' } | { kind: 'invalid' } | { kind: 'save'; qty: number }

/** 실사 센 수량 칸을 벗어날 때 할 일. 저장된 줄을 비우면 삭제(잘못 센 품목 빼기). */
export function countInputAction(value: string, saved: number | undefined): CountInputAction {
  if (value.trim() === '') return saved == null ? { kind: 'skip' } : { kind: 'delete' }
  const qty = parseQty(value, true)
  if (qty == null) return { kind: 'invalid' }
  return qty === saved ? { kind: 'skip' } : { kind: 'save', qty }
}

/** 오늘(KST) yyyy-MM-dd. 유통기한 비교의 기준(서버와 같은 날짜). */
export function todayKst(): string {
  return new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' })
}

export const SOON_DAYS = 3

const dayNo = (d: string) => Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10)) / 86_400_000

/** 서버(LotQueryService)와 같은 경계: 오늘 이전 지남, 오늘~3일 뒤 임박. */
export function expiryStatus(expiresOn: string, today: string): 'EXPIRED' | 'SOON' | 'OK' {
  const left = dayNo(expiresOn) - dayNo(today)
  return left < 0 ? 'EXPIRED' : left <= SOON_DAYS ? 'SOON' : 'OK'
}

/** 지금 나가면 어느 날짜에서 얼마씩인지: 지난 로트를 빼고 유통기한 빠른 순. 모자라면 null. */
export function pickLots(lots: { expiresOn: string; onHand: number }[], qty: number, today: string) {
  let left = Math.round(qty * 1000)
  const out: { expiresOn: string; qty: number }[] = []
  for (const l of lots.filter((x) => x.expiresOn >= today).sort((a, b) => a.expiresOn.localeCompare(b.expiresOn))) {
    const part = Math.min(left, Math.round(l.onHand * 1000))
    if (part <= 0) continue
    out.push({ expiresOn: l.expiresOn, qty: part / 1000 })
    left -= part
  }
  return left > 0 ? null : out
}

/** "지남 12/18", "D-2 12/21", "12/30". */
export function expiryLabel(expiresOn: string, today: string): string {
  const s = expiryStatus(expiresOn, today)
  const md = fmtDate(expiresOn)
  return s === 'EXPIRED' ? `지남 ${md}` : s === 'SOON' ? `D-${dayNo(expiresOn) - dayNo(today)} ${md}` : md
}

export const expiryTone = { EXPIRED: 'danger', SOON: 'warn', OK: 'muted' } as const satisfies Record<string, Tone>
