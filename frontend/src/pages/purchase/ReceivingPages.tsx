import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { PackQtyInput } from '../../components/PackQtyInput'
import { Button, Card, Empty, Field, Input, Loading, Notice, PageTitle } from '../../components/ui'
import { errorMessage, useApi, useKeyedPost } from '../../lib/api'
import { firstDefault, fmtDate, fmtQty, itemsLabel, packText, parseExtras, parseQty } from '../../lib/format'
import type { Page, PoDetail, PoLine, PoSummary } from '../../lib/types'
import { PoBadges } from './PurchaseOrdersPage'

/** 입고 받기: 작업 창고로 오는 주문(주문함·일부 입고). 공급처·품목 이름·도착 예정일로 구분한다. */
export function ReceivingListPage() {
  const { current } = useSession()
  const params = { warehouseId: current?.id, size: 50 }
  const ordered = useApi<Page<PoSummary>>(current ? '/purchase-orders' : null, { ...params, status: 'ORDERED' })
  const partial = useApi<Page<PoSummary>>(current ? '/purchase-orders' : null, { ...params, status: 'PARTIALLY_RECEIVED' })
  const rows = [...(partial.data?.content ?? []), ...(ordered.data?.content ?? [])]
    .sort((a, b) => (a.expectedAt ?? '').localeCompare(b.expectedAt ?? ''))
  const loading = ordered.loading || partial.loading

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>입고 받기 <span className="text-lg text-slate-700">· {current?.name}</span></PageTitle>
      {(ordered.error || partial.error) && <Notice kind="error">{ordered.error ?? partial.error}</Notice>}
      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? (
        <Empty>{current?.name}(으)로 올 주문이 없습니다. 다른 창고라면 위쪽에서 작업 창고를 바꿔 주세요.</Empty>
      ) : (
        <ul className="grid gap-2">
          {rows.map((po) => (
            <li key={po.id}>
              <Link to={`/receiving/${po.id}`} className="block rounded-xl border-2 border-slate-300 bg-white p-4">
                <div className="flex items-start justify-between gap-2">
                  <span className="text-xl font-extrabold">{po.supplierName}</span>
                  <PoBadges po={po} />
                </div>
                <div className="mt-1 text-lg font-semibold">{itemsLabel(po.itemNames)}</div>
                <div className="text-slate-800">도착 예정 <b>{fmtDate(po.expectedAt)}</b> · #{po.id}</div>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** 묶음 줄은 수량이 두 칸이라 좁은 화면에서 날짜 칸을 다음 줄로 내린다. */
const rowCls = (l: PoLine) => (l.packSize == null ? 'flex gap-2' : 'flex flex-col gap-2 sm:flex-row sm:items-start')

/** 발주서 하나 입고. 줄마다 남은 수량이 기본값, 고쳐서 확정. 0이면 그 줄은 보내지 않는다. */
export function ReceiptPage() {
  const id = Number(useParams().id)
  const navigate = useNavigate()
  const { data: po, error } = useApi<PoDetail>(`/purchase-orders/${id}`)
  const [qty, setQty] = useState<Record<number, string>>({})
  const [extra, setExtraState] = useState<Record<number, string[]>>({})
  const [dates, setDates] = useState<Record<number, string[]>>({})
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState<string>()
  const [done, setDone] = useState<string>()
  const post = useKeyedPost()

  if (error) return <Notice kind="error">{error}</Notice>
  if (!po) return <Loading />

  const open = po.lines.filter((l) => l.remaining > 0)
  // 유통기한 관리 품목: 날짜별로 나눠 받는다(같은 줄을 날짜마다 한 번씩 보냄). 첫 칸은 위 수량 칸이고,
  // 직접 고치기 전에는 남은 주문 − 추가 칸 합(빈 추가 칸은 0)
  const extraOf = (lineId: number) => extra[lineId] ?? []
  const datesOf = (lineId: number) => dates[lineId] ?? ['']
  const parsed = open.map((l) => {
    const ex = l.lotTracked ? parseExtras(extraOf(l.lineId)) : []
    const v = qty[l.lineId] ?? String(ex ? firstDefault(l.remaining, ex) : l.remaining)
    const first = parseQty(v, true)
    const parts = first == null || ex == null ? null
      : [first, ...ex].map((n, i) => ({ n, date: datesOf(l.lineId)[i] ?? '' }))
    const n = parts && Math.round(parts.reduce((s, p) => s + p.n, 0) * 1000) / 1000
    const noDate = l.lotTracked && !!parts?.some((p) => p.n > 0 && !p.date)
    return { l, v, n, parts, noDate }
  })
  const invalid = parsed.some((p) => p.n == null || p.n > p.l.remaining || p.noDate)
  const send = parsed.filter((p) => p.n != null && p.n > 0)
  const setDate = (lineId: number, i: number, d: string) => {
    const next = [...datesOf(lineId)]
    next[i] = d
    setDates({ ...dates, [lineId]: next })
  }
  const setExtra = (lineId: number, i: number, q: string) => {
    const next = [...extraOf(lineId)]
    next[i] = q
    setExtraState({ ...extra, [lineId]: next })
  }
  const removeExtra = (lineId: number, i: number) => {
    setExtraState({ ...extra, [lineId]: extraOf(lineId).filter((_, j) => j !== i) })
    setDates({ ...dates, [lineId]: datesOf(lineId).filter((_, j) => j !== i + 1) })
  }

  if (done) {
    return (
      <div className="mx-auto max-w-xl">
        <Notice kind="success">✓ {done}</Notice>
        <div className="grid gap-2">
          <Button size="lg" onClick={() => navigate('/receiving')}>다른 주문 입고</Button>
          <Button size="lg" variant="neutral" onClick={() => navigate('/')}>홈으로</Button>
        </div>
      </div>
    )
  }

  if (po.status !== 'ORDERED' && po.status !== 'PARTIALLY_RECEIVED') {
    return <Notice kind="warn">이 발주서는 지금 입고할 수 없는 상태입니다. <Link to={`/purchase-orders/${id}`} className="underline">발주서 보기</Link></Notice>
  }

  const submit = async () => {
    setBusy(true)
    setErr(undefined)
    try {
      await post(`/purchase-orders/${id}/receipts`, {
        lines: send.flatMap((p) => (p.parts ?? []).filter((x) => x.n > 0)
          .map((x) => ({ lineId: p.l.lineId, qty: x.n, ...(p.l.lotTracked && { expiresOn: x.date }) }))),
        memo: memo.trim() || null,
      })
      setDone(`입고 완료 · ${po.supplierName} ${send.length}개 품목 (${po.warehouseName})`)
    } catch (e) {
      setErr(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>입고 · {po.supplierName}</PageTitle>
      <p className="mb-4 text-lg">#{po.id} · {po.warehouseName} · 도착 예정 {fmtDate(po.expectedAt)}</p>
      {err && <Notice kind="error" onClose={() => setErr(undefined)}>{err}</Notice>}
      <p className="mb-2 font-bold">실제로 받은 수량을 확인해 주세요. 안 온 품목은 0으로.</p>
      <ul className="mb-4 grid gap-2">
        {parsed.map(({ l, v, n, noDate }) => (
          <li key={l.lineId}>
            <Card className="p-3">
              <div className="mb-2 flex items-start justify-between gap-2">
                <div><div className="text-lg font-extrabold">{l.itemName}</div><div className="text-sm text-slate-700">{l.sku}</div></div>
                <div className="text-right">남은 주문<br /><b className="text-xl tabular-nums">{packText(l.remaining, l.unit, l)}</b></div>
              </div>
              <div className={rowCls(l)}>
                <PackQtyInput value={v} unit={l.unit} pack={l} label={`${l.itemName} 받은 수량`} onChange={(q) => setQty({ ...qty, [l.lineId]: q })} />
                {l.lotTracked && (
                  <Input type="date" value={datesOf(l.lineId)[0]} aria-label={`${l.itemName} 유통기한`}
                    onChange={(e) => setDate(l.lineId, 0, e.target.value)} />
                )}
              </div>
              {l.lotTracked && extraOf(l.lineId).map((q, i) => (
                <div key={i} className={'mt-2 ' + rowCls(l)}>
                  <PackQtyInput value={q} placeholder="0" unit={l.unit} pack={l} label={`${l.itemName} 받은 수량 ${i + 2}`}
                    onChange={(v) => setExtra(l.lineId, i, v)} />
                  <Input type="date" value={datesOf(l.lineId)[i + 1] ?? ''} aria-label={`${l.itemName} 유통기한 ${i + 2}`}
                    onChange={(e) => setDate(l.lineId, i + 1, e.target.value)} />
                  <Button variant="neutral" aria-label={`${l.itemName} 날짜 ${i + 2} 지우기`} onClick={() => removeExtra(l.lineId, i)}>✕</Button>
                </div>
              ))}
              {l.lotTracked && (
                <Button variant="neutral" className="mt-2" onClick={() => setExtraState({ ...extra, [l.lineId]: [...extraOf(l.lineId), ''] })}>
                  + 날짜 하나 더
                </Button>
              )}
              {noDate && <p className="mt-1 font-bold text-red-700">유통기한을 골라 주세요.</p>}
              {n == null && <p className="mt-1 font-bold text-red-700">0 이상 숫자를 입력해 주세요.</p>}
              {n != null && n > l.remaining && <p className="mt-1 font-bold text-red-700">남은 주문({fmtQty(l.remaining)})보다 많습니다.</p>}
              {n != null && n > 0 && n < l.remaining && <p className="mt-1 font-bold text-amber-800">일부만 입고 · {fmtQty(l.remaining - n)} 남음</p>}
            </Card>
          </li>
        ))}
      </ul>
      <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
      <Button size="lg" variant="success" className="sticky bottom-20 w-full shadow-lg md:static md:shadow-none" disabled={busy || invalid || send.length === 0} onClick={submit}>
        {busy ? '처리 중…' : `${send.length}개 품목 입고 확정`}
      </Button>
    </div>
  )
}
