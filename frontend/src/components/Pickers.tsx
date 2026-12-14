import { useEffect, useState, type ReactNode } from 'react'
import { api, useApi } from '../lib/api'
import type { Item, Page, StockRow } from '../lib/types'
import { ScanButton } from './Scanner'
import { Button, Empty, Input, Loading, Qty } from './ui'

/**
 * 검색칸 + 📷 스캔. Enter(USB·블루투스 스캐너도 끝에 Enter를 친다)나 스캔 결과로 onSubmit을 부른다.
 */
export function SearchBox({ value, onChange, onSubmit, placeholder = '품목 이름·SKU·바코드', autoFocus }: {
  value: string; onChange: (v: string) => void; onSubmit?: (v: string) => void; placeholder?: string; autoFocus?: boolean
}) {
  return (
    <div className="mb-3 flex gap-2">
      <Input type="search" placeholder={placeholder} value={value} autoFocus={autoFocus} aria-label="품목 검색"
        className="min-w-0 flex-1" onChange={(e) => onChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && value.trim()) {
            e.preventDefault()
            onSubmit?.(value.trim())
          }
        }} />
      <ScanButton onCode={(c) => { onChange(c); onSubmit?.(c) }} />
    </div>
  )
}

/** 검색 결과가 정확히 1개면 그 행(바코드 한 번에 고르기), 아니면 undefined. */
async function exactlyOne<T>(url: string, params: Record<string, unknown>) {
  const rows = await api.get<Page<T>>(url, { params: { ...params, size: 2 } }).then((r) => r.data.content)
  return rows.length === 1 ? rows[0] : undefined
}

/** 입력이 멈춘 뒤 300ms에 값을 넘긴다(검색어마다 요청하지 않게). */
export function useDebounced<T>(value: T, ms = 300) {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}

function PickList<T>({ rows, loading, error, render, onPick, keyOf, empty }: {
  rows?: T[]; loading: boolean; error?: string; render: (r: T) => ReactNode; onPick: (r: T) => void
  keyOf: (r: T) => string | number; empty: string
}) {
  if (error) return <Empty>{error}</Empty>
  if (loading && !rows) return <Loading />
  if (!rows?.length) return <Empty>{empty}</Empty>
  return (
    <ul className="grid gap-2">
      {rows.map((r) => (
        <li key={keyOf(r)}>
          <button type="button" onClick={() => onPick(r)}
            className="flex min-h-14 w-full items-center justify-between gap-3 rounded-lg border-2 border-slate-300 bg-white px-3 py-2 text-left hover:border-blue-700">
            {render(r)}
          </button>
        </li>
      ))}
    </ul>
  )
}

/** 창고 재고에서 품목 고르기(출고·폐기·이동). 가용을 함께 보여 준다. */
export function StockPicker({ warehouseId, onPick }: { warehouseId?: number; onPick: (r: StockRow) => void }) {
  const [keyword, setKeyword] = useState('')
  const q = useDebounced(keyword)
  const { data, loading, error } = useApi<Page<StockRow>>(warehouseId ? '/stocks' : null,
    { warehouseId, keyword: q, size: 30 })
  return (
    <div>
      <SearchBox value={keyword} onChange={setKeyword} autoFocus
        onSubmit={(k) => exactlyOne<StockRow>('/stocks', { warehouseId, keyword: k }).then((r) => r && onPick(r)).catch(() => {})} />
      <PickList rows={data?.content} loading={loading} error={error} onPick={onPick}
        keyOf={(r) => r.itemId} empty="이 창고에 재고가 있는 품목이 없습니다."
        render={(r) => (
          <>
            <span><span className="block text-lg font-bold">{r.itemName}</span><span className="text-sm text-slate-700">{r.sku}</span></span>
            <span className="text-right text-sm">가용<br /><Qty value={r.available} unit={r.unit} className="text-lg" /></span>
          </>
        )} />
    </div>
  )
}

/** 품목 목록에서 고르기(고객 반품·초기 재고·발주 줄). */
export function ItemPicker({ onPick }: { onPick: (r: Item) => void }) {
  const [keyword, setKeyword] = useState('')
  const q = useDebounced(keyword)
  const { data, loading, error } = useApi<Page<Item>>('/items', { keyword: q, active: true, size: 30 })
  return (
    <div>
      <SearchBox value={keyword} onChange={setKeyword} autoFocus
        onSubmit={(k) => exactlyOne<Item>('/items', { keyword: k, active: true }).then((r) => r && onPick(r)).catch(() => {})} />
      <PickList rows={data?.content} loading={loading} error={error} onPick={onPick}
        keyOf={(r) => r.id} empty="품목이 없습니다. 품목 화면에서 먼저 등록해 주세요."
        render={(r) => (
          <>
            <span><span className="block text-lg font-bold">{r.name}</span><span className="text-sm text-slate-700">{r.sku}</span></span>
            <span className="text-sm text-slate-700">{r.unit}</span>
          </>
        )} />
    </div>
  )
}

/** 화면 아래에서 올라오는 시트(휴대폰), PC에서는 가운데 창. */
export function Sheet({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  useEffect(() => {
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', esc)
    return () => window.removeEventListener('keydown', esc)
  }, [onClose])
  return (
    <div className="fixed inset-0 z-40 flex items-end justify-center bg-black/60 md:items-center" onClick={onClose}>
      <div role="dialog" aria-modal aria-label={title} onClick={(e) => e.stopPropagation()}
        className="max-h-[90vh] w-full overflow-y-auto rounded-t-2xl bg-white p-4 pb-8 md:max-w-lg md:rounded-2xl md:pb-4">
        <div className="mb-4 flex items-center justify-between gap-2">
          <h2 className="text-xl font-extrabold">{title}</h2>
          <button type="button" onClick={onClose} className="min-h-12 min-w-12 rounded-lg border-2 border-slate-300 font-bold">
            닫기
          </button>
        </div>
        {children}
      </div>
    </div>
  )
}

/** 되돌리기 어려운 작업 전 확인(브라우저 confirm 대신 크게). */
export function ConfirmSheet({ title, text, okLabel, variant = 'primary', busy, onOk, onClose }: {
  title: string; text: ReactNode; okLabel: string; variant?: 'primary' | 'danger' | 'success'; busy?: boolean
  onOk: () => void; onClose: () => void
}) {
  return (
    <Sheet title={title} onClose={onClose}>
      <div className="mb-4 text-lg">{text}</div>
      <div className="grid grid-cols-2 gap-2">
        <Button variant="neutral" size="lg" onClick={onClose}>아니요</Button>
        <Button variant={variant} size="lg" disabled={busy} onClick={onOk}>{okLabel}</Button>
      </div>
    </Sheet>
  )
}
