import { fmtQty, parseQty } from './format.ts'

/** 고른 품목. available은 출고·폐기에서만(재고에서 고를 때) 안다. */
export interface Picked { itemId: number; name: string; sku: string; unit: string; warehouseId?: number; available?: number }

/** 담은 한 줄. qty는 입력칸 문자열 그대로. */
export interface CartLine { itemId: number; name: string; sku: string; unit: string; available?: number; qty: string }

/** 이미 담긴 품목이면 그대로, 아니면 끝에 빈 수량으로 추가. */
export function addLine(lines: CartLine[], p: Picked): CartLine[] {
  if (lines.some((l) => l.itemId === p.itemId)) return lines
  return [...lines, { itemId: p.itemId, name: p.name, sku: p.sku, unit: p.unit, available: p.available, qty: '' }]
}

/** 줄의 문제. 재고에서 고르는 업무(출고·폐기)만 가용 초과를 본다. */
export function lineError(l: CartLine, fromStock: boolean): string | undefined {
  const n = parseQty(l.qty)
  if (n == null) return '0보다 큰 숫자(소수 3자리까지)'
  if (fromStock && l.available != null && n > l.available) return `가용 ${fmtQty(l.available)}${l.unit}보다 많습니다`
  return undefined
}

export function toBatchLines(lines: CartLine[]): { itemId: number; qty: number }[] {
  return lines.map((l) => ({ itemId: l.itemId, qty: parseQty(l.qty) as number }))
}
