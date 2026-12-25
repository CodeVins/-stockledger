import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { useDebounced, ConfirmSheet, ItemPicker, SearchBox, Sheet } from '../../components/Pickers'
import { PackQtyInput } from '../../components/PackQtyInput'
import { Badge, Button, Card, Empty, Field, Input, Loading, Notice, PageTitle, Qty, Table, cx } from '../../components/ui'
import { api, errorMessage, useApi, useKeyedPost, usePaged } from '../../lib/api'
import { countInputAction, countStatus, expiryLabel, expiryStatus, expiryTone, fmtDateTime, fmtQty, todayKst } from '../../lib/format'
import type { Item, ItemLot, Pack, Page, StockCountDetail, StockCountLine, StockCountSummary, StockRow } from '../../lib/types'

function StatusBadge({ s }: { s: StockCountDetail['status'] }) {
  return <Badge tone={countStatus[s][1]}>{countStatus[s][0]}</Badge>
}

/** 작업 창고의 실사: 진행 중이면 이어서 세기, 아니면 시작. 아래는 지난 실사. */
export function CountListPage() {
  const { current } = useSession()
  const nav = useNavigate()
  const open = useApi<Page<StockCountSummary>>(current ? '/stock-counts' : null, { warehouseId: current?.id, status: 'OPEN', size: 1 })
  const { rows, loading, error, hasMore, more } = usePaged<StockCountSummary>('/stock-counts', { warehouseId: current?.id }, 20)
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState<string>()
  const running = open.data?.content[0]

  async function start() {
    if (!current) return
    setBusy(true)
    setErr(undefined)
    try {
      const d = await api.post<StockCountDetail>('/stock-counts', { warehouseId: current.id, memo }).then((r) => r.data)
      nav(`/counts/${d.id}`)
    } catch (e) {
      setErr(errorMessage(e))
      open.reload()
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageTitle>재고 실사</PageTitle>
      {err && <Notice kind="error">{err}</Notice>}
      <Card className="mb-4">
        {running ? (
          <>
            <p className="mb-3 text-lg"><b>{running.warehouseName}</b>에서 세는 중입니다 ({running.lineCount}개 품목 셈).</p>
            <Link to={`/counts/${running.id}`}><Button size="lg" className="w-full">이어서 세기</Button></Link>
          </>
        ) : (
          <>
            <p className="mb-3 text-slate-800">
              <b>{current?.name}</b>의 실물을 세어 장부와 맞춥니다. 센 품목만 조정되고, 사장·매니저가 확정할 때 반영됩니다.
            </p>
            <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} placeholder="예: 12월 월말 실사" /></Field>
            <Button size="lg" className="w-full" disabled={busy || !current} onClick={start}>{current?.name} 실사 시작</Button>
          </>
        )}
      </Card>

      <h2 className="mb-2 text-lg font-extrabold">지난 실사</h2>
      {error && <Notice kind="error">{error}</Notice>}
      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? <Empty>실사 기록이 없습니다.</Empty> : (
        <ul className="grid gap-2">
          {rows.map((c) => (
            <li key={c.id}>
              <Link to={`/counts/${c.id}`} className="flex items-center justify-between gap-2 rounded-xl border-2 border-slate-300 bg-white p-3">
                <span>
                  <span className="block font-extrabold">#{c.id} {c.warehouseName}</span>
                  <span className="text-sm text-slate-700">{fmtDateTime(c.createdAt)} · {c.lineCount}개 품목 · 차이 {c.diffCount}개</span>
                </span>
                <StatusBadge s={c.status} />
              </Link>
            </li>
          ))}
        </ul>
      )}
      {hasMore && <Button variant="neutral" className="mt-4 w-full" onClick={more} disabled={loading}>더 보기</Button>}
    </>
  )
}

export function CountDetailPage() {
  const id = Number(useParams().id)
  const { data: d, error, setData } = useApi<StockCountDetail>(`/stock-counts/${id}`)
  if (error) return <Notice kind="error">{error}</Notice>
  if (!d) return <Loading />
  return (
    <>
      <PageTitle actions={<StatusBadge s={d.status} />}>실사 #{d.id} {d.warehouseName}</PageTitle>
      <p className="mb-3 text-slate-700">
        시작 {fmtDateTime(d.createdAt)} · {d.createdByName}
        {d.completedAt && <> · {d.status === 'COMPLETED' ? '확정' : '취소'} {fmtDateTime(d.completedAt)} · {d.completedByName}</>}
        {d.memo && <> · {d.memo}</>}
      </p>
      {d.status === 'OPEN' ? <Counting d={d} onChange={setData} /> : <Result lines={d.lines} />}
    </>
  )
}

/**
 * 실사 저장은 한 번에 하나씩 순서대로 보낸다. 응답이 실사 전체라, 여러 칸을 빠르게 이어 치면 늦게 온 옛 응답이
 * 방금 저장한 칸을 비워 보이게 할 수 있다. 확정도 이 줄에 세워 저장 중인 칸이 빠지지 않게 한다.
 */
let tail: Promise<unknown> = Promise.resolve()
function inOrder<T>(send: () => Promise<T>): Promise<T> {
  const p = tail.then(send)
  tail = p.catch(() => {})
  return p
}

/** 칸이 부모에게 알리는 것. key는 "품목id|날짜". */
interface Track {
  /** 저장하지 못한 칸(이름). 남아 있으면 확정을 막는다 — 확정은 되돌릴 수 없어서 */
  failed: Map<string, string>
  /** 입력 중이거나 날짜를 추가하는 중인 칸. "안 센 품목만"에서도 그 품목을 남긴다 */
  hold: (key: string, on: boolean) => void
}
/** 서버 오류가 아니라 화면이 확정을 막은 경우: 문구를 그대로 보여 준다. */
class UnsavedError extends Error {}
const itemKey = (itemId: number, rest?: string) => `${itemId}|${rest ?? ''}`

function useHold(track: Track, key: string, on: boolean) {
  const { hold } = track
  useEffect(() => {
    hold(key, on)
    return () => hold(key, false)
  }, [hold, key, on])
}

/** 센 줄을 품목별로 묶는다(유통기한 관리 품목은 날짜마다 한 줄). */
function groupLines(lines: StockCountLine[]) {
  const m = new Map<number, StockCountLine[]>()
  lines.forEach((l) => m.set(l.itemId, [...(m.get(l.itemId) ?? []), l]))
  return m
}

/** 화면에 나온 유통기한 관리 품목의 장부 로트. 이미 받은 품목은 다시 받지 않고, 한 번에 100개까지. */
function useLots(warehouseId: number, itemIds: number[]) {
  const [lots, setLots] = useState<Record<number, ItemLot[]>>({})
  const [error, setError] = useState<string>()
  const asked = useRef(new Set<number>())
  const [tick, setTick] = useState(0)
  const key = itemIds.join(',')
  useEffect(() => {
    const need = itemIds.filter((id) => !asked.current.has(id))
    for (let i = 0; i < need.length; i += 100) {
      const ids = need.slice(i, i + 100)
      ids.forEach((id) => asked.current.add(id))
      api.get<ItemLot[]>('/lots', { params: { warehouseId, itemIds: ids.join(',') } })
        .then((r) => setLots((prev) => ({ ...prev, ...Object.fromEntries(ids.map((id) => [id, r.data.filter((x) => x.itemId === id)])) })))
        .catch((e) => { ids.forEach((id) => asked.current.delete(id)); setError(errorMessage(e)) })
    }
  }, [key, warehouseId, tick]) // eslint-disable-line react-hooks/exhaustive-deps
  return { lots, error, retry: () => { setError(undefined); setTick((t) => t + 1) } }
}

/** 장부에 있는 날짜 중 아직 안 센 날짜 수. 로트를 아직 못 받았으면 null. */
function uncounted(lots: ItemLot[] | undefined, lines: StockCountLine[] | undefined) {
  return lots ? lots.filter((t) => !lines?.some((l) => l.expiresOn === t.expiresOn)).length : null
}

/** 세는 화면: 작업 창고 현재고 줄마다 센 수량 입력(입력칸을 벗어나거나 Enter면 저장). */
function Counting({ d, onChange }: { d: StockCountDetail; onChange: (d: StockCountDetail) => void }) {
  const { isManager } = useSession()
  const post = useKeyedPost()
  const [keyword, setKeyword] = useState('')
  const q = useDebounced(keyword)
  const [onlyLeft, setOnlyLeft] = useState(false)
  const [picking, setPicking] = useState(false)
  const [added, setAdded] = useState<Item[]>([])
  const [confirm, setConfirm] = useState<'complete' | 'cancel'>()
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState<string>()
  const stocks = usePaged<StockRow>('/stocks', { warehouseId: d.warehouseId, keyword: q }, 100)
  const linesOf = groupLines(d.lines)
  const inStocks = new Set(stocks.rows.map((r) => r.itemId))
  // 현재고 목록에 없는 품목(잔액 행이 없던 품목)도 센 줄이면 보여 준다
  const extra = q ? [] : [...linesOf.values()].map((ls) => ls[0]).filter((l) => !inStocks.has(l.itemId))
  // 목록에 없는 품목을 골랐는데 아직 저장 전이면 빈 입력 줄로
  const picked = added.filter((it) => !inStocks.has(it.id) && !linesOf.has(it.id))
  const { lots, error: lotError, retry } = useLots(d.warehouseId, [
    ...stocks.rows.filter((r) => r.lotTracked).map((r) => r.itemId),
    ...extra.filter((l) => l.lotTracked).map((l) => l.itemId),
    ...picked.filter((it) => it.lotTracked).map((it) => it.id),
  ])
  // 유통기한 관리 품목은 장부의 모든 날짜를 세야 "센 품목"
  const [held, setHeld] = useState<ReadonlySet<string>>(new Set())
  const failed = useRef(new Map<string, string>()).current
  const hold = useCallback((key: string, on: boolean) => setHeld((prev) => {
    if (prev.has(key) === on) return prev
    const next = new Set(prev)
    if (on) next.add(key)
    else next.delete(key)
    return next
  }), [])
  const track = useMemo<Track>(() => ({ failed, hold }), [failed, hold])
  const heldItems = new Set([...held].map((k) => Number(k.split('|')[0])))
  const left = (r: StockRow) => !linesOf.has(r.itemId) || heldItems.has(r.itemId)
    || (r.lotTracked && uncounted(lots[r.itemId], linesOf.get(r.itemId)) !== 0)
  const rows = stocks.rows.filter((r) => !onlyLeft || left(r))
  const diffs = d.lines.filter((l) => l.diff !== 0)
  const diffItems = groupLines(diffs).size
  const partial = [...linesOf].filter(([itemId, ls]) => ls[0].lotTracked && (uncounted(lots[itemId], ls) ?? 0) > 0)

  async function finish(kind: 'complete' | 'cancel') {
    setBusy(true)
    setErr(undefined)
    try {
      const res = kind === 'complete'
        ? await inOrder(() => {
          if (failed.size > 0) throw new UnsavedError(`저장되지 않은 칸이 있습니다: ${[...failed.values()].join(', ')}. 다시 입력한 뒤 확정해 주세요.`)
          return post<StockCountDetail>(`/stock-counts/${d.id}/complete`)
        })
        : await api.post<StockCountDetail>(`/stock-counts/${d.id}/cancel`).then((r) => r.data)
      onChange(res)
      setConfirm(undefined)
    } catch (e) {
      setErr(e instanceof UnsavedError ? e.message : errorMessage(e))
      setConfirm(undefined)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <Notice kind="warn">세는 동안 그 품목은 출고·입고하지 마세요. 센 순간의 장부와 비교해 차이만 조정합니다.</Notice>
      {err && <Notice kind="error" onClose={() => setErr(undefined)}>{err}</Notice>}
      <Card className="mb-3 grid gap-2">
        <SearchBox value={keyword} onChange={setKeyword} />
        <div className="flex flex-wrap items-center justify-between gap-2">
          <label className="flex min-h-12 items-center gap-2 font-bold">
            <input type="checkbox" className="size-6" checked={onlyLeft} onChange={(e) => setOnlyLeft(e.target.checked)} />
            안 센 품목만
          </label>
          <span className="font-bold">센 품목 {linesOf.size} · 차이 {diffItems}</span>
        </div>
      </Card>

      {stocks.error && <Notice kind="error">{stocks.error}</Notice>}
      {lotError && <Notice kind="error">{lotError} <button type="button" className="min-h-12 font-bold underline" onClick={retry}>유통기한 다시 불러오기</button></Notice>}
      {stocks.loading && stocks.rows.length === 0 ? <Loading /> : (
        <ul className="grid gap-2">
          {/* 한 배열·같은 key: 고른 품목이 저장돼 센 줄로 옮겨 가도 입력칸이 그대로 남게 */}
          {[
            ...picked.map((it) => <CountRow key={it.id} countId={d.id} itemId={it.id} name={it.name} sku={it.sku} unit={it.unit} pack={it} tracked={it.lotTracked} lots={lots[it.id]} onHand={null} track={track} onSaved={onChange} />),
            ...extra.map((l) => <CountRow key={l.itemId} countId={d.id} itemId={l.itemId} name={l.itemName} sku={l.sku} unit={l.unit} pack={l} tracked={l.lotTracked} lots={lots[l.itemId]} onHand={null} lines={linesOf.get(l.itemId)} track={track} onSaved={onChange} />),
          ]}
          {rows.map((r) => (
            <CountRow key={r.itemId} countId={d.id} itemId={r.itemId} name={r.itemName} sku={r.sku} unit={r.unit}
              pack={r} tracked={r.lotTracked} lots={lots[r.itemId]} onHand={r.onHand} lines={linesOf.get(r.itemId)} track={track} onSaved={onChange} />
          ))}
          {rows.length === 0 && extra.length === 0 && picked.length === 0 && <Empty>{onlyLeft ? '모든 품목을 셌습니다.' : '품목이 없습니다.'}</Empty>}
        </ul>
      )}
      {stocks.hasMore && <Button variant="neutral" className="mt-3 w-full" onClick={stocks.more}>더 보기</Button>}
      <Button variant="neutral" className="mt-3 w-full" onClick={() => setPicking(true)}>+ 목록에 없는 품목 세기</Button>

      {isManager ? (
        <div className="sticky bottom-20 mt-4 grid grid-cols-3 gap-2 md:static">
          <Button variant="neutral" size="lg" onClick={() => setConfirm('cancel')}>실사 취소</Button>
          <Button variant="success" size="lg" className="col-span-2" disabled={d.lines.length === 0} onClick={() => setConfirm('complete')}>
            실사 확정
          </Button>
        </div>
      ) : (
        <p className="mt-4 text-slate-700">다 세면 사장님·매니저에게 확정을 요청해 주세요.</p>
      )}

      {picking && (
        <Sheet title="셀 품목 고르기" onClose={() => setPicking(false)}>
          <ItemPicker onPick={(it) => { setPicking(false); setAdded((a) => [it, ...a]) }} />
        </Sheet>
      )}
      {confirm === 'complete' && (
        <ConfirmSheet title="실사 확정" okLabel="네, 확정" variant="success" busy={busy} onClose={() => setConfirm(undefined)} onOk={() => finish('complete')}
          text={<>
            {partial.length > 0 && <p className="mb-2 font-bold text-amber-800">유통기한 일부만 센 품목이 {partial.length}개 있습니다. 세지 않은 날짜는 그대로 둡니다.</p>}
            {diffs.length === 0 ? <>센 {linesOf.size}개 품목이 모두 장부와 같습니다. 조정 없이 확정할까요?</> : (
            <>
              <p className="mb-2">아래 {diffItems}개 품목의 장부를 조정합니다. 확정 후에는 되돌릴 수 없습니다.</p>
              <ul className="max-h-64 overflow-y-auto rounded-lg border-2 border-slate-200">
                {diffs.map((l) => (
                  <li key={`${l.itemId}|${l.expiresOn}`} className="flex justify-between gap-2 border-b border-slate-200 px-3 py-2 last:border-0">
                    <span><span className="font-bold">{l.itemName}</span>{l.expiresOn && <span className="text-sm text-slate-700"> {l.expiresOn}</span>}</span><Qty value={l.diff} unit={l.unit} signed />
                  </li>
                ))}
              </ul>
            </>
          )}</>} />
      )}
      {confirm === 'cancel' && (
        <ConfirmSheet title="실사 취소" okLabel="네, 취소" variant="danger" busy={busy} onClose={() => setConfirm(undefined)} onOk={() => finish('cancel')}
          text="센 수량을 모두 버리고 장부는 그대로 둡니다." />
      )}
    </>
  )
}

/** 품목 한 장: 보통은 입력칸 하나, 유통기한 관리 품목은 날짜마다 하나. */
function CountRow({ countId, itemId, name, sku, unit, pack, tracked, lots, onHand, lines = [], track, onSaved }: {
  countId: number; itemId: number; name: string; sku: string; unit: string; pack: Pack; tracked: boolean
  lots?: ItemLot[]; onHand: number | null; lines?: StockCountLine[]; track: Track; onSaved: (d: StockCountDetail) => void
}) {
  const done = lines.length > 0 && (!tracked || uncounted(lots, lines) === 0)
  const common = { countId, itemId, unit, pack, track, onSaved }
  // 센 뒤에 유통기한 관리 설정이 바뀐 줄: 어느 날짜의 수량인지 알 수 없어 지우고 다시 센다
  const outdated = lines.filter((l) => tracked !== (l.expiresOn != null))
  const single = lines.find((l) => l.expiresOn == null)
  return (
    <li className={cx('rounded-xl border-2 bg-white p-3', lines.some((l) => l.diff !== 0) ? 'border-amber-500' : done ? 'border-green-700' : 'border-slate-300')}>
      {outdated.map((l) => <OutdatedLine key={l.expiresOn ?? ''} countId={countId} line={l} onSaved={onSaved} />)}
      {tracked ? (
        <>
          <span className="block text-lg font-bold">{name}</span>
          <span className="text-sm text-slate-700">{sku}{lots && lots.length > 1 && <> · 날짜 {lots.length}개 중 {lots.length - uncounted(lots, lines)!}개 셈</>}</span>
          {lots ? <LotInputs {...common} name={name} lots={lots} lines={lines.filter((l) => l.expiresOn != null)} />
            : <p className="mt-2 text-slate-700">유통기한을 불러오는 중…</p>}
        </>
      ) : (
        <CountInput {...common} label={`${name} 센 수량`} line={single}
          head={<>
            <span className="block text-lg font-bold">{name}</span>
            <span className="text-sm text-slate-700">
              {sku} · 장부 {single ? <>{fmtQty(single.bookQty)}{unit} (셀 때)</> : onHand == null ? '-' : <>{fmtQty(onHand)}{unit}</>}
            </span>
          </>} />
      )}
    </li>
  )
}

function OutdatedLine({ countId, line, onSaved }: { countId: number; line: StockCountLine; onSaved: (d: StockCountDetail) => void }) {
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState<string>()
  async function remove() {
    setBusy(true)
    setErr(undefined)
    try {
      onSaved(await inOrder(() => api.delete<StockCountDetail>(lineUrl(countId, line.itemId, line.expiresOn))).then((r) => r.data))
    } catch (e) {
      setErr(errorMessage(e))
      setBusy(false)
    }
  }
  return (
    <Notice kind="warn">
      유통기한 관리 설정이 바뀌었습니다. 센 수량 {fmtQty(line.countedQty)}{line.unit}{line.expiresOn && ` (${line.expiresOn})`}을 지우고 다시 세어 주세요.
      {err && <span className="block text-red-700">{err}</span>}
      <Button variant="neutral" className="mt-2 w-full" disabled={busy} onClick={remove}>센 수량 지우기</Button>
    </Notice>
  )
}

/** 날짜별 입력: 장부에 있는 날짜 + 센 날짜 + 방금 추가한 날짜, 유통기한 순. */
function LotInputs({ name, lots, lines, ...common }: {
  countId: number; itemId: number; unit: string; pack: Pack; name: string; lots: ItemLot[]; lines: StockCountLine[]
  track: Track; onSaved: (d: StockCountDetail) => void
}) {
  const [added, setAdded] = useState<string[]>([])
  const [adding, setAdding] = useState<string>()
  useHold(common.track, itemKey(common.itemId, 'add'), adding != null || added.some((x) => !lines.some((l) => l.expiresOn === x)))
  const today = todayKst()
  // 한 번 나온 날짜는 센 수량을 비워도 남긴다(다시 치는 중에 칸이 사라지지 않게)
  const seen = useRef(new Set<string>())
  ;[...lots.map((t) => t.expiresOn), ...lines.map((l) => l.expiresOn!), ...added].forEach((x) => seen.current.add(x))
  const dates = [...seen.current].sort()
  const dup = !!adding && seen.current.has(adding)
  return (
    <div className="mt-2 grid gap-2">
      {dates.map((date) => {
        const line = lines.find((l) => l.expiresOn === date)
        const book = line ? line.bookQty : lots.find((t) => t.expiresOn === date)?.onHand ?? 0
        const status = expiryStatus(date, today)
        return (
          <div key={date} className="border-t border-slate-200 pt-2">
            <CountInput {...common} expiresOn={date} label={`${name} ${date} 센 수량`} line={line}
              head={<>
                {status === 'OK' ? <b>{expiryLabel(date, today)}</b> : <Badge tone={expiryTone[status]}>{expiryLabel(date, today)}</Badge>}
                <span className="block text-sm text-slate-700">장부 {fmtQty(book)}{common.unit}{line && ' (셀 때)'}</span>
              </>} />
          </div>
        )
      })}
      {adding == null ? (
        <Button variant="neutral" className="justify-self-start" onClick={() => setAdding('')}>+ 날짜 추가</Button>
      ) : (
        <div>
          <div className="flex items-center gap-2">
            <div className="min-w-0 flex-1"><Input type="date" value={adding} aria-label={`${name} 추가할 유통기한`} onChange={(e) => setAdding(e.target.value)} /></div>
            <Button className="shrink-0" disabled={!adding || dup} onClick={() => { setAdded([...added, adding]); setAdding(undefined) }}>추가</Button>
            <Button variant="neutral" className="shrink-0" aria-label="날짜 추가 취소" onClick={() => setAdding(undefined)}>✕</Button>
          </div>
          {dup && <p className="mt-1 font-bold text-red-700">이미 있는 날짜입니다.</p>}
        </div>
      )}
    </div>
  )
}

const lineUrl = (countId: number, itemId: number, expiresOn?: string | null) =>
  `/stock-counts/${countId}/lines/${itemId}${expiresOn ? `?expiresOn=${expiresOn}` : ''}`

/** 센 수량 입력 한 칸(묶음이면 두 칸). 칸을 벗어나면 저장, 비우면 그 줄을 뺀다. */
function CountInput({ countId, itemId, expiresOn, unit, pack, label, head, line, track, onSaved }: {
  countId: number; itemId: number; expiresOn?: string; unit: string; pack: Pack; label: string; head: ReactNode
  line?: StockCountLine; track: Track; onSaved: (d: StockCountDetail) => void
}) {
  const [value, setValue] = useState(line ? String(line.countedQty) : '')
  const [state, setState] = useState<'idle' | 'saving' | 'error'>('idle')
  const [err, setErr] = useState<string>()
  // 마지막으로 보냈거나 서버에서 받은 값. 지금 칸이 이것과 다르면 아직 안 보낸 입력이라, 늦게 온 응답으로 덮지 않는다
  const synced = useRef(value)
  // 응답을 기다리는 저장 수와 마지막으로 보낸 수량. 기다리는 동안은 서버 값이 아니라 보낸 값이 기준이다
  const pending = useRef(0)
  const sent = useRef<number>(undefined)
  // 가장 최근 입력의 번호: 먼저 보낸 저장의 결과가 나중 입력의 상태(오류·실패 표시)를 지우지 않게
  const latest = useRef(0)
  const key = itemKey(itemId, expiresOn)
  useHold(track, key, state !== 'idle' || countInputAction(value, line?.countedQty).kind !== 'skip')
  useEffect(() => () => { track.failed.delete(key) }, [track, key])
  useEffect(() => {
    if (pending.current > 0 || value !== synced.current) return
    synced.current = line ? String(line.countedQty) : ''
    setValue(synced.current)
  }, [line?.countedQty]) // eslint-disable-line react-hooks/exhaustive-deps

  async function save() {
    const act = countInputAction(value, pending.current > 0 ? sent.current : line?.countedQty)
    if (act.kind === 'skip') {
      track.failed.delete(key)
      setErr(undefined)
      setState(pending.current > 0 ? 'saving' : 'idle')
      return
    }
    const seq = ++latest.current
    if (act.kind === 'invalid') {
      track.failed.set(key, label.replace(' 센 수량', ''))
      setState('error')
      setErr(`0 이상 숫자(소수 셋째 자리까지)로 입력해 주세요. 비우면 이 ${expiresOn ? '날짜를' : '품목을'} 실사에서 뺍니다.`)
      return
    }
    setState('saving')
    synced.current = value
    sent.current = act.kind === 'save' ? act.qty : undefined
    pending.current++
    try {
      const saved = await inOrder(async () => {
        try {
          const r = await (act.kind === 'delete'
            ? api.delete<StockCountDetail>(lineUrl(countId, itemId, expiresOn))
            : api.put<StockCountDetail>(lineUrl(countId, itemId), { countedQty: act.qty, ...(expiresOn && { expiresOn }) }))
          if (seq === latest.current) track.failed.delete(key)
          return r.data
        } catch (e) {
          if (seq === latest.current) track.failed.set(key, label.replace(' 센 수량', '')) // 뒤에 선 확정이 이 칸을 빼고 나가지 않게
          throw e
        } finally {
          pending.current--
        }
      })
      onSaved(saved)
      if (seq !== latest.current) return
      setState('idle')
      setErr(undefined)
    } catch (e) {
      if (seq !== latest.current) return
      setState('error')
      setErr(errorMessage(e))
    }
  }

  return (
    <>
      <div className={pack.packSize == null ? 'flex items-center justify-between gap-3' : 'grid gap-2 sm:grid-cols-2 sm:items-center'}>
        <span className="min-w-0 flex-1">{head}</span>
        <div className={pack.packSize == null ? 'w-36 shrink-0' : 'min-w-0'}><PackQtyInput value={value} placeholder="센 수량" label={label}
          unit={unit} pack={pack} onChange={setValue} onBlur={save} /></div>
      </div>
      <div className="mt-1 flex min-h-7 items-center justify-end gap-2">
        {state === 'saving' && <span className="text-slate-700">저장 중…</span>}
        {state === 'error' && <span className="font-bold text-red-700">{err}</span>}
        {state === 'idle' && line && (line.diff === 0 ? <Badge tone="ok">일치</Badge> : <>차이 <Qty value={line.diff} unit={unit} signed /></>)}
      </div>
    </>
  )
}

/** 확정·취소된 실사: 차이 있는 줄을 위로. */
function Result({ lines }: { lines: StockCountLine[] }) {
  const sorted = [...lines].sort((a, b) => Number(b.diff !== 0) - Number(a.diff !== 0))
  if (sorted.length === 0) return <Empty>센 품목이 없습니다.</Empty>
  return (
    <Table head={['품목', '셀 때 장부', '센 수량', '차이', '센 사람']}>
      {sorted.map((l) => (
        <tr key={`${l.itemId}|${l.expiresOn}`}>
          <td>
            <span className="font-bold">{l.itemName}</span> <span className="text-sm text-slate-700">{l.sku}</span>
            {l.expiresOn && <span className="block text-sm font-semibold">유통기한 {l.expiresOn}</span>}
          </td>
          <td className="text-right"><Qty value={l.bookQty} unit={l.unit} /></td>
          <td className="text-right"><Qty value={l.countedQty} unit={l.unit} /></td>
          <td className="text-right">{l.diff === 0 ? <Badge tone="ok">일치</Badge> : <Qty value={l.diff} unit={l.unit} signed />}</td>
          <td>{l.countedByName} · {fmtDateTime(l.countedAt)}</td>
        </tr>
      ))}
    </Table>
  )
}
