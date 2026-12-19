import { Link } from 'react-router-dom'
import { useSession } from '../auth/Session'
import { Badge, Card, Notice, Qty, cx } from '../components/ui'
import { useApi } from '../lib/api'
import { expiryLabel, expiryTone, fmtDateTime, itemsLabel, ledgerTypeLabel, poStatus, reasonLabel, todayKst } from '../lib/format'
import type { Picked } from '../lib/cart'
import type { ExpiringLot, LedgerRow, Page, PoSummary, StockRow, TransferSummary } from '../lib/types'

function ActionButton({ to, label, sub, color, count }: { to: string; label: string; sub: string; color: string; count?: number }) {
  return (
    <Link to={to} className={cx('relative flex min-h-24 flex-col justify-center rounded-xl border-2 p-3 text-white shadow-sm', color)}>
      <span className="text-xl font-extrabold">{label}</span>
      <span className="text-sm font-semibold opacity-95">{sub}</span>
      {!!count && (
        <span className="absolute top-2 right-2 rounded-full bg-amber-300 px-2.5 py-0.5 text-lg font-extrabold text-slate-900">
          {count}
        </span>
      )}
    </Link>
  )
}

function StatCard({ to, label, value, tone }: { to: string; label: string; value?: number; tone: 'danger' | 'warn' | 'info' }) {
  const color = { danger: 'border-red-700 text-red-800', warn: 'border-amber-500 text-amber-900', info: 'border-blue-700 text-blue-800' }[tone]
  return (
    <Link to={to} className={cx('rounded-xl border-l-8 bg-white p-4 shadow-sm', color)}>
      <div className="font-bold text-slate-800">{label}</div>
      <div className="text-4xl font-extrabold tabular-nums">{value ?? '…'}</div>
    </Link>
  )
}

export default function HomePage() {
  const { current, isManager, me } = useSession()
  const below = useApi<Page<StockRow>>('/stocks', { belowSafety: true, size: 5, warehouseId: isManager ? undefined : current?.id })
  const arriving = useApi<Page<TransferSummary>>(current ? '/transfers' : null, { status: 'SHIPPED', toWarehouseId: current?.id, size: 1 })
  const drafts = useApi<Page<PoSummary>>(isManager ? '/purchase-orders' : null, { status: 'DRAFT', size: 5 })
  const ordered = useApi<Page<PoSummary>>(isManager ? '/purchase-orders' : null, { status: 'ORDERED', size: 1 })
  const partial = useApi<Page<PoSummary>>(isManager ? '/purchase-orders' : null, { status: 'PARTIALLY_RECEIVED', size: 1 })
  const recent = useApi<Page<LedgerRow>>(isManager ? '/ledger' : null, { size: 10 })
  const expiring = useApi<ExpiringLot[]>(current ? '/lots/expiring' : null, { warehouseId: isManager ? undefined : current?.id })
  const today = todayKst()
  const belowCount = below.data?.totalElements ?? 0
  const expected = ordered.data && partial.data ? ordered.data.totalElements + partial.data.totalElements : undefined

  if (!current) {
    return isManager ? (
      <Notice kind="warn">
        먼저 창고(또는 매장)를 등록해 주세요. <Link to="/warehouses" className="underline">창고 등록하러 가기</Link>
      </Notice>
    ) : <Notice kind="warn">등록된 창고가 없습니다. 사장님께 문의해 주세요.</Notice>
  }

  return (
    <>
      <h1 className="mb-4 text-2xl font-extrabold">{me?.name}님, 안녕하세요</h1>

      {belowCount > 0 && (
        <Link to="/stocks" className="mb-4 block rounded-xl bg-red-700 p-4 text-lg font-extrabold text-white">
          ⚠ 안전재고 미달 {belowCount}개 품목 · 확인하기 ›
        </Link>
      )}

      <div className="mb-6 grid grid-cols-2 gap-3 md:grid-cols-3">
        <ActionButton to="/move/issue" label="출고" sub="판매 · 매장 사용" color="bg-blue-700 border-blue-800" />
        <ActionButton to="/move/disposal" label="폐기" sub="유통기한 · 파손" color="bg-red-700 border-red-800" />
        <ActionButton to="/move/return" label="고객 반품" sub="반품 물건 다시 넣기" color="bg-green-700 border-green-800" />
        <ActionButton to="/receiving" label="입고 받기" sub="발주한 물건 도착" color="bg-teal-700 border-teal-800" />
        <ActionButton to="/transfers?tab=arriving" label="이동 받기" sub={`${current.name}로 오는 중`} color="bg-indigo-700 border-indigo-800"
          count={arriving.data?.totalElements} />
        <ActionButton to="/stocks" label="재고 보기" sub="현재고 · 기록" color="bg-slate-700 border-slate-800" />
      </div>

      {!!expiring.data?.length && (
        <Card className="mb-6">
          <h2 className="mb-2 text-lg font-extrabold">유통기한 지남 · 임박 {isManager ? '(모든 창고)' : `(${current.name})`}</h2>
          <ul className="divide-y divide-slate-200">
            {expiring.data.map((t) => {
              const body = (
                <>
                  <span>
                    <span className="font-bold">{t.itemName}</span>{' '}
                    <Badge tone={expiryTone[t.status]}>{expiryLabel(t.expiresOn, today)}</Badge>
                    {isManager && <span className="block text-sm text-slate-700">{t.warehouseName}</span>}
                  </span>
                  <Qty value={t.onHand} unit={t.unit} className="text-lg" />
                </>
              )
              const cls = 'flex min-h-12 items-center justify-between gap-3 py-2'
              // 폐기는 작업 창고에서만 처리한다 → 다른 창고 로트는 글자로만
              return (
                <li key={t.lotId}>
                  {t.warehouseId === current.id ? (
                    <Link to="/move/disposal" className={cls} state={{ picked: {
                      itemId: t.itemId, name: t.itemName, sku: t.sku, unit: t.unit, warehouseId: t.warehouseId,
                      lotTracked: true, lotId: t.lotId,
                    } satisfies Picked }}>{body}</Link>
                  ) : <div className={cls}>{body}</div>}
                </li>
              )
            })}
          </ul>
          <p className="mt-2 text-sm text-slate-700">누르면 그 날짜로 폐기 화면이 열립니다(작업 창고 것만).</p>
        </Card>
      )}

      {isManager && (
        <>
          <div className="mb-4 grid gap-3 sm:grid-cols-3">
            <StatCard to="/stocks" label="안전재고 미달 품목" value={below.data?.totalElements} tone="danger" />
            <StatCard to="/purchase-orders?status=DRAFT" label="확정 대기 발주서" value={drafts.data?.totalElements} tone="warn" />
            <StatCard to="/purchase-orders?status=ORDERED" label="도착 예정 발주서" value={expected} tone="info" />
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <Card>
              <h2 className="mb-3 text-lg font-extrabold">확정 대기 발주서</h2>
              {drafts.data?.content.length ? (
                <ul className="divide-y divide-slate-200">
                  {drafts.data.content.map((po) => (
                    <li key={po.id}>
                      <Link to={`/purchase-orders/${po.id}`} className="flex min-h-12 items-center justify-between gap-2 py-2">
                        <span>
                          <span className="font-bold">#{po.id} {po.supplierName}</span>
                          <span className="block text-sm text-slate-700">{itemsLabel(po.itemNames)} · {po.warehouseName}{po.autoGenerated && ' · 자동 생성'}</span>
                        </span>
                        <Badge tone={poStatus[po.status][1]}>{poStatus[po.status][0]}</Badge>
                      </Link>
                    </li>
                  ))}
                </ul>
              ) : <p className="text-slate-700">확정할 발주서가 없습니다.</p>}
            </Card>
            <Card>
              <h2 className="mb-3 text-lg font-extrabold">안전재고 미달</h2>
              {below.data?.content.length ? (
                <ul className="divide-y divide-slate-200">
                  {below.data.content.map((r) => (
                    <li key={`${r.itemId}-${r.warehouseId}`} className="flex min-h-12 items-center justify-between gap-2 py-2">
                      <span><span className="font-bold">{r.itemName}</span> <span className="text-sm text-slate-700">{r.warehouseName}</span></span>
                      <span className="text-right">
                        <Qty value={r.available} unit={r.unit} className="text-red-700" /> / 안전 <Qty value={r.safetyStock} />
                      </span>
                    </li>
                  ))}
                </ul>
              ) : <p className="text-slate-700">모든 품목이 안전재고 이상입니다.</p>}
              <p className="mt-2 text-sm text-slate-700">매일 03:00에 미달 품목의 발주서 초안이 자동으로 만들어집니다.</p>
            </Card>
          </div>

          <Card className="mt-4">
            <div className="mb-3 flex items-center justify-between gap-2">
              <h2 className="text-lg font-extrabold">최근 처리 내역</h2>
              <Link to="/activity" className="font-bold text-blue-800 underline">전체 보기 ›</Link>
            </div>
            {recent.data?.content.length ? (
              <ul className="divide-y divide-slate-200">
                {recent.data.content.map((r) => (
                  <li key={r.id} className="flex min-h-12 flex-wrap items-center justify-between gap-x-3 gap-y-1 py-2">
                    <span>
                      <span className="font-bold">{r.itemName}</span>{' '}
                      <span className="text-slate-800">{ledgerTypeLabel[r.type]}{r.reason && r.reason !== 'CORRECTION' ? ` · ${reasonLabel[r.reason]}` : ''}</span>
                      {r.reversalOf != null && <> <Badge tone="warn">정정 기록</Badge></>}
                      <span className="block text-sm text-slate-700">{fmtDateTime(r.occurredAt)} · {r.warehouseName} · {r.createdByName}</span>
                    </span>
                    <Qty value={r.qty} unit={r.unit} signed className="text-lg" />
                  </li>
                ))}
              </ul>
            ) : <p className="text-slate-700">아직 처리한 기록이 없습니다.</p>}
          </Card>
        </>
      )}
    </>
  )
}
