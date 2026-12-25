import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { useDebounced, ConfirmSheet, ItemPicker, SearchBox, Sheet } from '../../components/Pickers'
import { PackQtyInput } from '../../components/PackQtyInput'
import { Badge, Button, Card, Empty, Field, Input, Loading, Notice, PageTitle, Qty, Table, cx } from '../../components/ui'
import { api, errorMessage, useApi, useKeyedPost, usePaged } from '../../lib/api'
import { countInputAction, countStatus, fmtDateTime, fmtQty } from '../../lib/format'
import type { Item, Pack, Page, StockCountDetail, StockCountLine, StockCountSummary, StockRow } from '../../lib/types'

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
  const lineOf = new Map(d.lines.map((l) => [l.itemId, l]))
  const inStocks = new Set(stocks.rows.map((r) => r.itemId))
  // 현재고 목록에 없는 품목(잔액 행이 없던 품목)도 센 줄이면 보여 준다
  const extra = q ? [] : d.lines.filter((l) => !inStocks.has(l.itemId))
  // 목록에 없는 품목을 골랐는데 아직 저장 전이면 빈 입력 줄로
  const picked = added.filter((it) => !inStocks.has(it.id) && !lineOf.has(it.id))
  const rows = stocks.rows.filter((r) => !onlyLeft || !lineOf.has(r.itemId))
  const diffs = d.lines.filter((l) => l.diff !== 0)

  async function finish(kind: 'complete' | 'cancel') {
    setBusy(true)
    setErr(undefined)
    try {
      const res = kind === 'complete'
        ? await post<StockCountDetail>(`/stock-counts/${d.id}/complete`)
        : await api.post<StockCountDetail>(`/stock-counts/${d.id}/cancel`).then((r) => r.data)
      onChange(res)
      setConfirm(undefined)
    } catch (e) {
      setErr(errorMessage(e))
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
          <span className="font-bold">센 품목 {d.lines.length} · 차이 {diffs.length}</span>
        </div>
      </Card>

      {stocks.error && <Notice kind="error">{stocks.error}</Notice>}
      {stocks.loading && stocks.rows.length === 0 ? <Loading /> : (
        <ul className="grid gap-2">
          {/* 한 배열·같은 key: 고른 품목이 저장돼 센 줄로 옮겨 가도 입력칸이 그대로 남게 */}
          {[
            ...picked.map((it) => <CountRow key={it.id} countId={d.id} itemId={it.id} name={it.name} sku={it.sku} unit={it.unit} pack={it} onHand={null} onSaved={onChange} />),
            ...extra.map((l) => <CountRow key={l.itemId} countId={d.id} itemId={l.itemId} name={l.itemName} sku={l.sku} unit={l.unit} pack={l} onHand={null} line={l} onSaved={onChange} />),
          ]}
          {rows.map((r) => (
            <CountRow key={r.itemId} countId={d.id} itemId={r.itemId} name={r.itemName} sku={r.sku} unit={r.unit}
              pack={r} onHand={r.onHand} line={lineOf.get(r.itemId)} onSaved={onChange} />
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
          text={diffs.length === 0 ? <>센 {d.lines.length}개 품목이 모두 장부와 같습니다. 조정 없이 확정할까요?</> : (
            <>
              <p className="mb-2">아래 {diffs.length}개 품목의 장부를 조정합니다. 확정 후에는 되돌릴 수 없습니다.</p>
              <ul className="max-h-64 overflow-y-auto rounded-lg border-2 border-slate-200">
                {diffs.map((l) => (
                  <li key={l.itemId} className="flex justify-between gap-2 border-b border-slate-200 px-3 py-2 last:border-0">
                    <span className="font-bold">{l.itemName}</span><Qty value={l.diff} unit={l.unit} signed />
                  </li>
                ))}
              </ul>
            </>
          )} />
      )}
      {confirm === 'cancel' && (
        <ConfirmSheet title="실사 취소" okLabel="네, 취소" variant="danger" busy={busy} onClose={() => setConfirm(undefined)} onOk={() => finish('cancel')}
          text="센 수량을 모두 버리고 장부는 그대로 둡니다." />
      )}
    </>
  )
}

function CountRow({ countId, itemId, name, sku, unit, pack, onHand, line, onSaved }: {
  countId: number; itemId: number; name: string; sku: string; unit: string; pack: Pack; onHand: number | null
  line?: StockCountLine; onSaved: (d: StockCountDetail) => void
}) {
  const [value, setValue] = useState(line ? String(line.countedQty) : '')
  const [state, setState] = useState<'idle' | 'saving' | 'error'>('idle')
  const [err, setErr] = useState<string>()
  // 마지막으로 보냈거나 서버에서 받은 값. 지금 칸이 이것과 다르면 아직 안 보낸 입력이라, 늦게 온 응답으로 덮지 않는다
  const synced = useRef(value)
  useEffect(() => {
    if (value !== synced.current) return
    synced.current = line ? String(line.countedQty) : ''
    setValue(synced.current)
  }, [line?.countedQty]) // eslint-disable-line react-hooks/exhaustive-deps

  async function save() {
    const act = countInputAction(value, line?.countedQty)
    if (act.kind === 'skip') return
    if (act.kind === 'invalid') {
      setState('error')
      setErr('0 이상 숫자(소수 셋째 자리까지)로 입력해 주세요. 비우면 이 품목을 실사에서 뺍니다.')
      return
    }
    setState('saving')
    synced.current = value
    const url = `/stock-counts/${countId}/lines/${itemId}`
    try {
      onSaved(await (act.kind === 'delete' ? api.delete<StockCountDetail>(url) : api.put<StockCountDetail>(url, { countedQty: act.qty })).then((r) => r.data))
      setState('idle')
      setErr(undefined)
    } catch (e) {
      setState('error')
      setErr(errorMessage(e))
    }
  }

  return (
    <li className={cx('rounded-xl border-2 bg-white p-3', line ? (line.diff === 0 ? 'border-green-700' : 'border-amber-500') : 'border-slate-300')}>
      <div className={pack.packSize == null ? 'flex items-center justify-between gap-3' : 'grid gap-2 sm:grid-cols-2 sm:items-center'}>
        <span className="min-w-0 flex-1">
          <span className="block text-lg font-bold">{name}</span>
          <span className="text-sm text-slate-700">
            {sku} · 장부 {line ? <>{fmtQty(line.bookQty)}{unit} (셀 때)</> : onHand == null ? '-' : <>{fmtQty(onHand)}{unit}</>}
          </span>
        </span>
        <div className={pack.packSize == null ? 'w-36 shrink-0' : 'min-w-0'}><PackQtyInput value={value} placeholder="센 수량" label={`${name} 센 수량`}
          unit={unit} pack={pack} onChange={setValue} onBlur={save} /></div>
      </div>
      <div className="mt-1 flex min-h-7 items-center justify-end gap-2">
        {state === 'saving' && <span className="text-slate-700">저장 중…</span>}
        {state === 'error' && <span className="font-bold text-red-700">{err}</span>}
        {state === 'idle' && line && (line.diff === 0 ? <Badge tone="ok">일치</Badge> : <>차이 <Qty value={line.diff} unit={unit} signed /></>)}
      </div>
    </li>
  )
}

/** 확정·취소된 실사: 차이 있는 줄을 위로. */
function Result({ lines }: { lines: StockCountLine[] }) {
  const sorted = [...lines].sort((a, b) => Number(b.diff !== 0) - Number(a.diff !== 0))
  if (sorted.length === 0) return <Empty>센 품목이 없습니다.</Empty>
  return (
    <Table head={['품목', '셀 때 장부', '센 수량', '차이', '센 사람']}>
      {sorted.map((l) => (
        <tr key={l.itemId}>
          <td><span className="font-bold">{l.itemName}</span> <span className="text-sm text-slate-700">{l.sku}</span></td>
          <td className="text-right"><Qty value={l.bookQty} unit={l.unit} /></td>
          <td className="text-right"><Qty value={l.countedQty} unit={l.unit} /></td>
          <td className="text-right">{l.diff === 0 ? <Badge tone="ok">일치</Badge> : <Qty value={l.diff} unit={l.unit} signed />}</td>
          <td>{l.countedByName} · {fmtDateTime(l.countedAt)}</td>
        </tr>
      ))}
    </Table>
  )
}
