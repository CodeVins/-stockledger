import { useState } from 'react'
import { ItemPicker, Sheet } from '../../components/Pickers'
import { Button, Empty, Input, QtyInput, Select } from '../../components/ui'
import { useApi } from '../../lib/api'
import { fmtQty, packsFor, packsToQty, parseQty, suggestionText } from '../../lib/format'
import type { Pack, ReorderSuggestion } from '../../lib/types'

/** 발주 줄 입력. byPack이면 qty는 묶음 수·단가는 묶음 가격, 아니면 낱개. */
export interface EditLine extends Pack {
  itemId: number; sku: string; name: string; qty: string; unitPrice: string; unit: string; byPack: boolean
}

/** 입력한 수량을 낱개로. 틀리면 null. */
const baseQty = (l: EditLine) => (l.byPack && l.packSize != null ? packsToQty(l.qty, l.packSize) : parseQty(l.qty))

/** 줄 값 검사 후 서버 요청 모양으로. 하나라도 틀리면 null. */
export function toLineRequests(lines: EditLine[]) {
  const out = lines.map((l) => {
    const qty = baseQty(l)
    const price = l.unitPrice.trim() === '' ? null : parseQty(l.unitPrice, true)
    if (qty == null || (l.unitPrice.trim() !== '' && price == null)) return null
    return { itemId: l.itemId, qty, unitPrice: price, packSize: l.byPack ? l.packSize : null }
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
    if (q == null || q <= 0) return l
    return { ...l, qty: String(l.byPack && l.packSize != null ? packsFor(q, l.packSize) : q) }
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
              <div>
                <div className="font-bold">{l.name}</div>
                <div className="text-sm text-slate-700">{l.sku}{l.packSize != null && ` · 1${l.packName} = ${fmtQty(l.packSize)}${l.unit}`}</div>
                {l.packSize != null && (
                  // 단위를 바꾸면 수량·단가를 비운다: 박스 가격이 낱개 가격으로 저장되지 않게
                  <Select value={l.byPack ? 'pack' : 'unit'} aria-label={`${l.name} 주문 단위`} className="mt-1 sm:max-w-40"
                    onChange={(e) => update(i, { byPack: e.target.value === 'pack', qty: '', unitPrice: '' })}>
                    <option value="pack">{l.packName}(으)로 주문</option>
                    <option value="unit">{l.unit}(으)로 주문</option>
                  </Select>
                )}
              </div>
              <label>
                <span className="text-sm font-bold">수량 ({l.byPack ? l.packName : l.unit}){l.byPack && baseQty(l) != null && <> = {fmtQty(baseQty(l))}{l.unit}</>}</span>
                <QtyInput value={l.qty} onChange={(e) => update(i, { qty: e.target.value })}
                  aria-invalid={baseQty(l) == null || undefined} className="!text-xl" />
              </label>
              <label>
                <span className="text-sm font-bold">단가 ({l.byPack ? `${l.packName}, ` : ''}선택)</span>
                <Input inputMode="decimal" value={l.unitPrice} onChange={(e) => update(i, { unitPrice: e.target.value })} className="text-right" />
              </label>
              <Button variant="neutral" onClick={() => onChange(lines.filter((_, j) => j !== i))}>삭제</Button>
              {sugOf.get(l.itemId) && (
                <p className={'text-sm sm:col-span-4 ' + (sugOf.get(l.itemId)!.suggestedQty == null ? 'text-slate-600' : 'font-bold text-blue-900')}>
                  {suggestionText(sugOf.get(l.itemId)!, l.unit)}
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
              onChange([...lines, { itemId: it.id, sku: it.sku, name: it.name, qty: '', unitPrice: '', unit: it.unit, packName: it.packName, packSize: it.packSize, byPack: it.packSize != null }])
            }
            setAdding(false)
          }} />
        </Sheet>
      )}
    </div>
  )
}
