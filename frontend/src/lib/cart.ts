import { fmtQty, parseQty } from './format.ts'

/** 고른 품목. available은 출고·폐기에서만(재고에서 고를 때) 안다. lotId는 홈 유통기한 카드에서 폐기로 올 때. */
export interface Picked {
  itemId: number; name: string; sku: string; unit: string; warehouseId?: number; available?: number
  lotTracked?: boolean; lotId?: number; nextExpiresOn?: string | null; expiredQty?: number
}

/**
 * 담은 한 줄. qty는 입력칸 문자열 그대로.
 * 유통기한 관리 품목(lotTracked): 반품은 expiresOn 필수, 폐기는 lotId 선택(없으면 빠른 순).
 */
export interface CartLine {
  itemId: number; name: string; sku: string; unit: string; available?: number; qty: string
  lotTracked?: boolean; expiresOn?: string; lotId?: number; nextExpiresOn?: string | null; expiredQty?: number
}

/** 이미 담긴 품목이면 그대로, 아니면 끝에 빈 수량으로 추가. */
export function addLine(lines: CartLine[], p: Picked): CartLine[] {
  if (lines.some((l) => l.itemId === p.itemId)) return lines
  return [...lines, {
    itemId: p.itemId, name: p.name, sku: p.sku, unit: p.unit, available: p.available, qty: '',
    lotTracked: p.lotTracked, lotId: p.lotId, nextExpiresOn: p.nextExpiresOn, expiredQty: p.expiredQty,
  }]
}

/**
 * 줄의 문제. 재고에서 고르는 업무(출고·폐기)만 가용 초과를, 들어오는 업무(반품)만 유통기한을 본다.
 * excludeExpired(출고): 지난 로트는 나가지 않으므로 가용에서 expiredQty를 뺀 값과 비교.
 */
export function lineError(l: CartLine, fromStock: boolean, excludeExpired = false): string | undefined {
  const n = parseQty(l.qty)
  if (n == null) return '0보다 큰 숫자(소수 3자리까지)'
  if (fromStock && l.available != null) {
    if (excludeExpired && l.expiredQty) {
      const limit = Math.round((l.available - l.expiredQty) * 1000) / 1000
      if (n > limit) return `출고 가능 ${fmtQty(limit)}${l.unit}보다 많습니다 (지난 재고 ${fmtQty(l.expiredQty)}${l.unit} 제외)`
    } else if (n > l.available) return `가용 ${fmtQty(l.available)}${l.unit}보다 많습니다`
  }
  if (!fromStock && l.lotTracked && !l.expiresOn) return '유통기한을 고르세요'
  return undefined
}

export function toBatchLines(lines: CartLine[]): { itemId: number; qty: number; expiresOn?: string; lotId?: number }[] {
  return lines.map((l) => ({
    itemId: l.itemId, qty: parseQty(l.qty) as number,
    ...(l.expiresOn ? { expiresOn: l.expiresOn } : {}),
    ...(l.lotId != null ? { lotId: l.lotId } : {}),
  }))
}
