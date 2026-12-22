import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { Sheet, useDebounced } from '../../components/Pickers'
import { Badge, Button, Card, Empty, Input, Loading, Notice, PageTitle, Qty, Select, Table } from '../../components/ui'
import { useApi, usePaged } from '../../lib/api'
import { expiryLabel, expiryStatus, expiryTone, readStockView, stockSortLabel, todayKst, type StockView } from '../../lib/format'
import type { CategoryCount, StockRow, StockSort } from '../../lib/types'
import type { Picked } from './MovementPage'

const VIEW_KEY = 'stocks.view'

/** 분류 칩. 고른 칩은 진한 배경 + ✓ 글자(색만으로 구분하지 않음). */
function Chip({ on, onClick, children }: { on: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button type="button" onClick={onClick} aria-pressed={on}
      className={on
        ? 'min-h-11 shrink-0 rounded-full border-2 border-blue-800 bg-blue-800 px-4 font-bold whitespace-nowrap text-white'
        : 'min-h-11 shrink-0 rounded-full border-2 border-slate-400 bg-white px-4 font-bold whitespace-nowrap text-slate-900 hover:border-blue-700'}>
      {on && '✓ '}{children}
    </button>
  )
}

const isBelow = (r: StockRow) => r.safetyStock != null && r.available < r.safetyStock

function StockState({ r }: { r: StockRow }) {
  if (isBelow(r)) return <Badge tone="danger">미달</Badge>
  if (r.safetyStock == null) return <span className="text-sm text-slate-600">기준 없음</span>
  return <Badge tone="ok">정상</Badge>
}

export default function StocksPage() {
  const { warehouses, current, isManager, setCurrent } = useSession()
  const navigate = useNavigate()
  const [warehouseId, setWarehouseId] = useState<string>(() => (isManager ? '' : String(current?.id ?? '')))
  const [keyword, setKeyword] = useState('')
  const [view, setViewState] = useState<StockView>(() => {
    try { return readStockView(localStorage.getItem(VIEW_KEY)) } catch { return readStockView(null) }
  })
  const setView = (p: Partial<StockView>) => {
    const next = { ...view, ...p }
    setViewState(next)
    try { localStorage.setItem(VIEW_KEY, JSON.stringify(next)) } catch { /* 저장 못 해도 화면은 그대로 */ }
  }
  const { category, uncategorized, sort, below } = view
  const [sheet, setSheet] = useState<StockRow>()
  const q = useDebounced(keyword)
  const base = { warehouseId, keyword: q, belowSafety: below || undefined }
  const { rows, loading, error, total, hasMore, more } = usePaged<StockRow>('/stocks',
    { ...base, sort, category: category ?? undefined, uncategorized: uncategorized || undefined })
  const cats = useApi<CategoryCount[]>('/stocks/categories', base)
  const allCount = cats.data?.reduce((s, c) => s + c.count, 0)
  const filtered = category != null || uncategorized

  // 화면을 열 때 기억된 분류가 칩 목록에 없으면(분류 변경 등) 전체로 — 0건 화면에 갇히지 않게.
  // 처음 한 번만: 검색어를 치는 중에 고른 분류가 몰래 풀리면 안 되므로
  const checked = useRef(false)
  useEffect(() => {
    if (!cats.data || checked.current) return
    checked.current = true
    if (!filtered) return
    const exists = uncategorized ? cats.data.some((c) => c.category == null) : cats.data.some((c) => c.category === category)
    if (!exists) setView({ category: null, uncategorized: false })
  }, [cats.data]) // eslint-disable-line react-hooks/exhaustive-deps

  /** PC 표 머리: 누르면 그 기준으로 정렬, 지금 기준이면 ▲ */
  const sortHead = (label: string, s: StockSort) => (
    <button type="button" className="font-bold underline-offset-4 hover:underline" onClick={() => setView({ sort: s })}
      aria-label={`${label} 기준 정렬`}>
      {label}{sort === s && ' ▲'}
    </button>
  )

  const go = (path: string, r: StockRow) => {
    const picked: Picked = {
      itemId: r.itemId, name: r.itemName, sku: r.sku, unit: r.unit, warehouseId: r.warehouseId, available: r.available,
      lotTracked: r.lotTracked, nextExpiresOn: r.nextExpiresOn, expiredQty: r.expiredQty,
    }
    if (r.warehouseId !== current?.id) setCurrent(r.warehouseId) // 고른 줄의 창고로 작업 창고를 맞춘다
    navigate(path, { state: { picked } })
  }

  return (
    <>
      <PageTitle actions={isManager && <Link to="/stocks/opening"><Button variant="neutral">초기 재고 등록</Button></Link>}>
        현재고
      </PageTitle>

      <Card className="mb-4 grid gap-3">
        <div className="grid gap-3 md:grid-cols-[2fr_1fr_auto] md:items-center">
          <Input type="search" placeholder="품목 이름·SKU·바코드" value={keyword} onChange={(e) => setKeyword(e.target.value)} aria-label="검색" />
          <Select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} aria-label="창고">
            <option value="">전체 창고</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </Select>
          <label className="flex min-h-12 items-center gap-2 font-bold">
            <input type="checkbox" className="size-6" checked={below} onChange={(e) => setView({ below: e.target.checked })} />
            미달만 보기
          </label>
        </div>
        {/* 분류 칩: 휴대폰에서는 이 줄만 가로로 밀어 본다 */}
        <div className="-mx-1 flex gap-2 overflow-x-auto px-1 pb-1" role="group" aria-label="분류">
          <Chip on={!filtered} onClick={() => setView({ category: null, uncategorized: false })}>전체{allCount != null && ` ${allCount}`}</Chip>
          {cats.data?.map((c) => c.category == null ? (
            <Chip key="none" on={uncategorized} onClick={() => setView({ category: null, uncategorized: true })}>분류 없음 {c.count}</Chip>
          ) : (
            <Chip key={c.category} on={category === c.category} onClick={() => setView({ category: c.category, uncategorized: false })}>
              {c.category} {c.count}
            </Chip>
          ))}
        </div>
        <label className="flex items-center gap-2 font-bold">
          정렬
          <Select value={sort} onChange={(e) => setView({ sort: e.target.value as StockSort })} aria-label="정렬" className="md:w-56">
            {(Object.keys(stockSortLabel) as StockSort[]).map((s) => <option key={s} value={s}>{stockSortLabel[s]}</option>)}
          </Select>
        </label>
      </Card>

      {error && <Notice kind="error">{error}</Notice>}
      <p className="mb-2 font-bold text-slate-700">{total}건 · 줄을 누르면 출고·폐기·반품</p>

      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? (
        <Empty>{filtered ? '이 분류에 재고가 없습니다.' : below ? '안전재고 미달 품목이 없습니다.' : '재고 기록이 없습니다. 초기 재고를 등록하거나 입고를 받아 주세요.'}</Empty>
      ) : (
        <>
          {/* 휴대폰: 카드 */}
          <ul className="grid gap-2 md:hidden">
            {rows.map((r) => (
              <li key={`${r.itemId}-${r.warehouseId}`}>
                <button type="button" onClick={() => setSheet(r)}
                  className={`w-full rounded-xl border-2 bg-white p-3 text-left ${isBelow(r) ? 'border-red-700' : 'border-slate-300'}`}>
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="text-lg font-extrabold">{r.itemName}</div>
                      <div className="text-sm text-slate-700">{r.sku} · {r.warehouseName}</div>
                    </div>
                    <div className="flex flex-col items-end gap-1"><StockState r={r} /><ExpiryBadge r={r} /></div>
                  </div>
                  <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1">
                    <span>가용 <Qty value={r.available} unit={r.unit} className="text-2xl" /></span>
                    {r.safetyStock != null && <span className="self-end text-slate-700">안전 <Qty value={r.safetyStock} /></span>}
                    {r.inTransit > 0 && <span className="self-end text-blue-800">오는 중 <Qty value={r.inTransit} /></span>}
                  </div>
                </button>
              </li>
            ))}
          </ul>

          {/* PC: 표 */}
          <div className="hidden md:block">
            <Table head={[sortHead('품목', 'NAME'), sortHead('SKU', 'SKU'), '창고', '실재고', '할당', sortHead('가용', 'AVAILABLE'),
              '오는 중', sortHead('안전재고', 'SHORTAGE'), sortHead('상태', 'SHORTAGE'), '']}>
              {rows.map((r) => (
                <tr key={`${r.itemId}-${r.warehouseId}`} className={isBelow(r) ? '!bg-red-50' : ''}>
                  <td className="font-bold">{r.itemName}</td>
                  <td>{r.sku}</td>
                  <td>{r.warehouseName}</td>
                  <td className="text-right"><Qty value={r.onHand} /></td>
                  <td className="text-right"><Qty value={r.allocated} /></td>
                  <td className="text-right text-lg"><Qty value={r.available} unit={r.unit} /></td>
                  <td className="text-right"><Qty value={r.inTransit} /></td>
                  <td className="text-right">{r.safetyStock == null ? '-' : <Qty value={r.safetyStock} />}</td>
                  <td><div className="flex flex-wrap gap-1"><StockState r={r} /><ExpiryBadge r={r} /></div></td>
                  <td><Button variant="neutral" onClick={() => setSheet(r)}>처리</Button></td>
                </tr>
              ))}
            </Table>
          </div>
          {hasMore && <Button variant="neutral" className="mt-4 w-full" onClick={more} disabled={loading}>더 보기</Button>}
        </>
      )}

      {sheet && (
        <Sheet title={`${sheet.itemName} · ${sheet.warehouseName}`} onClose={() => setSheet(undefined)}>
          <p className="mb-4 text-lg">가용 <Qty value={sheet.available} unit={sheet.unit} className="text-2xl" /></p>
          {sheet.warehouseId !== current?.id && (
            <Notice kind="warn">처리하면 작업 창고가 {current?.name} → {sheet.warehouseName}(으)로 바뀝니다.</Notice>
          )}
          <div className="grid gap-2">
            <Button size="lg" onClick={() => go('/move/issue', sheet)}>출고</Button>
            <Button size="lg" variant="danger" onClick={() => go('/move/disposal', sheet)}>폐기</Button>
            <Button size="lg" variant="success" onClick={() => go('/move/return', sheet)}>고객 반품</Button>
            <Button size="lg" variant="neutral" onClick={() => navigate(`/stocks/${sheet.itemId}/ledger?warehouseId=${sheet.warehouseId}`)}>
              기록(원장) 보기
            </Button>
          </div>
        </Sheet>
      )}
    </>
  )
}

/** 유통기한 관리 품목의 가장 빠른 날짜. 임박·지남만 색, 그 밖은 날짜 글자. */
function ExpiryBadge({ r }: { r: StockRow }) {
  if (!r.lotTracked || !r.nextExpiresOn) return null
  const today = todayKst()
  const s = expiryStatus(r.nextExpiresOn, today)
  return s === 'OK'
    ? <span className="text-sm text-slate-700">유통 {expiryLabel(r.nextExpiresOn, today)}</span>
    : <Badge tone={expiryTone[s]}>{expiryLabel(r.nextExpiresOn, today)}</Badge>
}
