import { useState } from 'react'
import { ItemPicker, Sheet } from '../../components/Pickers'
import { Button, Empty, Input, QtyInput } from '../../components/ui'
import { useApi } from '../../lib/api'
import { parseQty, suggestionText } from '../../lib/format'
import type { ReorderSuggestion } from '../../lib/types'

export interface EditLine { itemId: number; sku: string; name: string; qty: string; unitPrice: string; unit?: string }

/** 줄 값 검사 후 서버 요청 모양으로. 하나라도 틀리면 null. */
export function toLineRequests(lines: EditLine[]) {
  const out = lines.map((l) => {
    const qty = parseQty(l.qty)
    const price = l.unitPrice.trim() === '' ? null : parseQty(l.unitPrice, true)
    if (qty == null || (l.unitPrice.trim() !== '' && price == null)) return null
    return { itemId: l.itemId, qty, unitPrice: price }
  })
  return lines.length > 0 && out.every(Boolean) ? out : null
}

/** 발주 줄 편집(작성·DRAFT 수정 공용). 같은 품목은 두 번 넣을 수 없다. */
export default function LinesEditor({ lines, onChange, warehouseId, supplierId }: {
  lines: EditLine[]; onChange: (l: EditLine[]) => void; warehouseId?: number; supplierId?: number
}) {
  const [adding, setAdding] = useState(false)
  // 권장 수량: 창고가 정해지고 줄이 있을 때만(공급처가 없으면 정책 공급처의 리드타임)
  const ids = lines.map((l) => l.itemId).join(',')
  const { data: sug } = useApi<ReorderSuggestion[]>(warehouseId && ids ? '/purchase-orders/suggestions' : null,
    { warehouseId, supplierId, itemIds: ids })
  const sugOf = new Map((sug ?? []).map((s) => [s.itemId, s]))
  const fillable = lines.filter((l) => (sugOf.get(l.itemId)?.suggestedQty ?? 0) > 0)
  const fill = () => onChange(lines.map((l) => {
    const q = sugOf.get(l.itemId)?.suggestedQty
    return q != null && q > 0 ? { ...l, qty: String(q) } : l
  }))
  const update = (i: number, patch: Partial<EditLine>) => onChange(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)))

  return (
    <div>
      {fillable.length > 0 && (
        <Button variant="neutral" className="mb-3" onClick={fill}>권장 수량 채우기 ({fillable.length}개 품목)</Button>
      )}
      {lines.length === 0 ? <Empty>품목을 추가해 주세요.</Empty> : (
        <ul className="grid gap-2">
          {lines.map((l, i) => (
            <li key={l.itemId} className="grid gap-2 rounded-lg border-2 border-slate-300 bg-white p-3 sm:grid-cols-[1fr_8rem_8rem_auto] sm:items-end">
              <div><div className="font-bold">{l.name}</div><div className="text-sm text-slate-700">{l.sku}</div></div>
              <label>
                <span className="text-sm font-bold">수량</span>
                <QtyInput value={l.qty} onChange={(e) => update(i, { qty: e.target.value })}
                  aria-invalid={parseQty(l.qty) == null || undefined} className="!text-xl" />
              </label>
              <label>
                <span className="text-sm font-bold">단가 (선택)</span>
                <Input inputMode="decimal" value={l.unitPrice} onChange={(e) => update(i, { unitPrice: e.target.value })} className="text-right" />
              </label>
              <Button variant="neutral" onClick={() => onChange(lines.filter((_, j) => j !== i))}>삭제</Button>
              {sugOf.get(l.itemId) && (
                <p className={'text-sm sm:col-span-4 ' + (sugOf.get(l.itemId)!.suggestedQty == null ? 'text-slate-600' : 'font-bold text-blue-900')}>
                  {suggestionText(sugOf.get(l.itemId)!, l.unit ?? '')}
                </p>
              )}
            </li>
          ))}
        </ul>
      )}
      <Button variant="neutral" className="mt-3" onClick={() => setAdding(true)}>+ 품목 추가</Button>
      {adding && (
        <Sheet title="품목 추가" onClose={() => setAdding(false)}>
          <ItemPicker onPick={(it) => {
            if (!lines.some((l) => l.itemId === it.id)) {
              onChange([...lines, { itemId: it.id, sku: it.sku, name: it.name, qty: '', unitPrice: '', unit: it.unit }])
            }
            setAdding(false)
          }} />
        </Sheet>
      )}
    </div>
  )
}
