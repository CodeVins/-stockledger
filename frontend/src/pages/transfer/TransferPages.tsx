import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { ConfirmSheet, Sheet, StockPicker } from '../../components/Pickers'
import { Badge, Button, Card, Empty, Field, Input, Loading, Notice, PageTitle, Qty, QtyInput, Select, Table, Tabs } from '../../components/ui'
import { errorMessage, useApi, useKeyedPost, usePaged } from '../../lib/api'
import { fmtDateTime, fmtQty, parseQty, transferStatus } from '../../lib/format'
import type { StockRow, TransferDetail, TransferStatus, TransferSummary } from '../../lib/types'

function StatusBadge({ s, loss }: { s: TransferStatus; loss?: boolean | null }) {
  return (
    <span className="flex flex-wrap gap-1">
      <Badge tone={transferStatus[s][1]}>{transferStatus[s][0]}</Badge>
      {loss && <Badge tone="danger">손실 있음</Badge>}
    </span>
  )
}

type Tab = 'arriving' | 'all' | TransferStatus

export function TransfersPage() {
  const { current } = useSession()
  const [sp, setSp] = useSearchParams()
  const tab = (sp.get('tab') ?? 'arriving') as Tab
  const params = tab === 'arriving' ? { status: 'SHIPPED', toWarehouseId: current?.id } : tab === 'all' ? {} : { status: tab }
  const { rows, loading, error, hasMore, more } = usePaged<TransferSummary>('/transfers', params, 20)
  const tabs: [Tab, string][] = [
    ['arriving', `${current?.name ?? ''}로 오는 중`], ['REQUESTED', '요청됨'], ['SHIPPED', '이동 중'],
    ['RECEIVED', '도착'], ['CANCELED', '취소'], ['all', '전체'],
  ]

  return (
    <>
      <PageTitle actions={<Link to="/transfers/new"><Button>+ 이동 요청</Button></Link>}>재고 이동</PageTitle>
      <Tabs value={tab} options={tabs} onChange={(v) => setSp({ tab: v })} />
      {error && <Notice kind="error">{error}</Notice>}
      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? (
        <Empty>{tab === 'arriving' ? '지금 이 창고로 오는 이동이 없습니다.' : '이동 기록이 없습니다.'}</Empty>
      ) : (
        <>
          <ul className="grid gap-2 md:hidden">
            {rows.map((t) => (
              <li key={t.id}>
                <Link to={`/transfers/${t.id}`} className="block rounded-xl border-2 border-slate-300 bg-white p-3">
                  <div className="flex items-start justify-between gap-2">
                    <span className="text-lg font-extrabold">{t.fromWarehouseName} → {t.toWarehouseName}</span>
                    <StatusBadge s={t.status} loss={t.hasLoss} />
                  </div>
                  <div className="text-slate-700">#{t.id} · {t.lineCount}개 품목 · 요청 {fmtDateTime(t.requestedAt)}</div>
                </Link>
              </li>
            ))}
          </ul>
          <div className="hidden md:block">
            <Table head={['번호', '출발', '도착', '품목 수', '상태', '요청']}>
              {rows.map((t) => (
                <tr key={t.id}>
                  <td><Link to={`/transfers/${t.id}`} className="font-bold text-blue-800 underline">#{t.id}</Link></td>
                  <td className="font-bold">{t.fromWarehouseName}</td>
                  <td className="font-bold">{t.toWarehouseName}</td>
                  <td className="text-right tabular-nums">{t.lineCount}</td>
                  <td><StatusBadge s={t.status} loss={t.hasLoss} /></td>
                  <td>{fmtDateTime(t.requestedAt)}</td>
                </tr>
              ))}
            </Table>
          </div>
          {hasMore && <Button variant="neutral" className="mt-4 w-full" onClick={more} disabled={loading}>더 보기</Button>}
        </>
      )}
    </>
  )
}

interface ReqLine { row: StockRow; qty: string }

/** 이동 요청: 출발 = 작업 창고. 요청하면 출발 창고 가용이 그만큼 잡힌다(할당). */
export function TransferFormPage() {
  const { current, warehouses } = useSession()
  const navigate = useNavigate()
  const [to, setTo] = useState('')
  const [memo, setMemo] = useState('')
  const [lines, setLines] = useState<ReqLine[]>([])
  const [adding, setAdding] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const post = useKeyedPost()

  const parsed = lines.map((l) => ({ ...l, n: parseQty(l.qty) }))
  const valid = parsed.length > 0 && parsed.every((l) => l.n != null && l.n <= l.row.available) && !!to

  const submit = async () => {
    if (!current || !valid) return
    setBusy(true)
    try {
      const r = await post<TransferDetail>('/transfers', {
        fromWarehouseId: current.id, toWarehouseId: Number(to), memo: memo.trim() || null,
        lines: parsed.map((l) => ({ itemId: l.row.itemId, qty: l.n })),
      })
      navigate(`/transfers/${r.id}`, { replace: true })
    } catch (e) {
      setError(errorMessage(e))
      setBusy(false)
    }
  }

  if (!current) return <Notice kind="warn">창고가 없습니다.</Notice>

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>이동 요청</PageTitle>
      {error && <Notice kind="error" onClose={() => setError(undefined)}>{error}</Notice>}
      <Card className="mb-4">
        <p className="mb-3 text-lg">출발: <b>{current.name}</b> <span className="text-sm text-slate-700">(작업 창고)</span></p>
        <Field label="도착 창고">
          <Select value={to} onChange={(e) => setTo(e.target.value)}>
            <option value="">선택</option>
            {warehouses.filter((w) => w.id !== current.id).map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </Select>
        </Field>
        <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
      </Card>
      <Card className="mb-4">
        <h2 className="mb-3 text-lg font-extrabold">보낼 품목</h2>
        {lines.length === 0 ? <Empty>품목을 추가해 주세요.</Empty> : (
          <ul className="grid gap-2">
            {parsed.map((l, i) => (
              <li key={l.row.itemId} className="rounded-lg border-2 border-slate-300 p-3">
                <div className="mb-2 flex items-start justify-between gap-2">
                  <div><div className="font-bold">{l.row.itemName}</div><div className="text-sm">가용 <Qty value={l.row.available} unit={l.row.unit} /></div></div>
                  <Button variant="neutral" onClick={() => setLines(lines.filter((_, j) => j !== i))}>삭제</Button>
                </div>
                <QtyInput value={l.qty} aria-label={`${l.row.itemName} 수량`}
                  onChange={(e) => setLines(lines.map((x, j) => (j === i ? { ...x, qty: e.target.value } : x)))} />
                {l.qty !== '' && l.n == null && <p className="mt-1 font-bold text-red-700">0보다 큰 숫자를 입력해 주세요.</p>}
                {l.n != null && l.n > l.row.available && <p className="mt-1 font-bold text-red-700">가용({fmtQty(l.row.available)})보다 많습니다.</p>}
              </li>
            ))}
          </ul>
        )}
        <Button variant="neutral" className="mt-3" onClick={() => setAdding(true)}>+ 품목 추가</Button>
      </Card>
      <Button size="lg" className="w-full" disabled={busy || !valid} onClick={submit}>{busy ? '처리 중…' : '이동 요청하기'}</Button>
      {adding && (
        <Sheet title={`${current.name} 재고에서 고르기`} onClose={() => setAdding(false)}>
          <StockPicker warehouseId={current.id} onPick={(r) => {
            if (!lines.some((l) => l.row.itemId === r.itemId)) setLines([...lines, { row: r, qty: '' }])
            setAdding(false)
          }} />
        </Sheet>
      )}
    </div>
  )
}

export function TransferDetailPage() {
  const id = Number(useParams().id)
  const { isManager, current, setCurrent, warehouses } = useSession()
  const { data: t, error, setData } = useApi<TransferDetail>(`/transfers/${id}`)
  const [recv, setRecv] = useState<Record<number, string>>({})
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const [ask, setAsk] = useState<'ship' | 'cancel'>()
  const post = useKeyedPost()

  if (error) return <Notice kind="error">{error}</Notice>
  if (!t) return <Loading />

  const run = async (label: string, path: string, body?: unknown) => {
    setBusy(true)
    try {
      setData(await post<TransferDetail>(`/transfers/${id}/${path}`, body))
      setMsg({ kind: 'success', text: `${label} 완료` })
    } catch (e) {
      setMsg({ kind: 'error', text: errorMessage(e) })
    } finally {
      setBusy(false)
      setAsk(undefined)
    }
  }

  const recvRows = t.lines.map((l) => {
    const v = recv[l.lineId] ?? String(l.qty)
    return { l, v, n: parseQty(v, true) }
  })
  const recvInvalid = recvRows.some((r) => r.n == null || r.n > r.l.qty)

  return (
    <div className="mx-auto max-w-3xl">
      <PageTitle actions={<StatusBadge s={t.status} />}>이동 #{t.id}</PageTitle>
      {msg && <Notice kind={msg.kind} onClose={() => setMsg(undefined)}>{msg.text}</Notice>}
      <Card className="mb-4">
        <p className="mb-2 text-xl font-extrabold">{t.fromWarehouseName} → {t.toWarehouseName}</p>
        <ul className="grid gap-1 text-slate-800">
          <li>요청 {fmtDateTime(t.requestedAt)} · {t.requestedByName ?? '-'}</li>
          {t.shippedAt && <li>출발 {fmtDateTime(t.shippedAt)} · {t.shippedByName ?? '-'}</li>}
          {t.receivedAt && <li>도착 {fmtDateTime(t.receivedAt)} · {t.receivedByName ?? '-'}</li>}
          {t.canceledAt && <li>취소 {fmtDateTime(t.canceledAt)} · {t.canceledByName ?? '-'}</li>}
          {t.memo && <li>메모: {t.memo}</li>}
        </ul>
      </Card>

      {t.status === 'SHIPPED' && current?.id !== t.toWarehouseId && (
        <Notice kind="warn">
          도착 확인은 {t.toWarehouseName}에서 합니다. 지금 작업 창고는 {current?.name}입니다.
          {warehouses.some((w) => w.id === t.toWarehouseId) && (
            <Button variant="neutral" className="mt-2 w-full" onClick={() => setCurrent(t.toWarehouseId)}>
              저는 {t.toWarehouseName}에 있어요 (작업 창고 바꾸기)
            </Button>
          )}
        </Notice>
      )}
      {t.status === 'SHIPPED' && current?.id === t.toWarehouseId ? (
        <>
          <p className="mb-2 font-bold">도착한 수량을 확인해 주세요. 모자라면 차이가 이동 손실로 기록됩니다.</p>
          <ul className="mb-4 grid gap-2">
            {recvRows.map(({ l, v, n }) => (
              <li key={l.lineId}>
                <Card className="p-3">
                  <div className="mb-2 flex items-start justify-between gap-2">
                    <div><div className="text-lg font-extrabold">{l.itemName}</div><div className="text-sm text-slate-700">{l.sku}</div></div>
                    <div className="text-right">보낸 수량<br /><Qty value={l.qty} className="text-xl" /></div>
                  </div>
                  <QtyInput value={v} aria-label={`${l.itemName} 받은 수량`} onChange={(e) => setRecv({ ...recv, [l.lineId]: e.target.value })} />
                  {n == null && <p className="mt-1 font-bold text-red-700">0 이상 숫자를 입력해 주세요.</p>}
                  {n != null && n > l.qty && <p className="mt-1 font-bold text-red-700">보낸 수량보다 많습니다.</p>}
                  {n != null && n < l.qty && <p className="mt-1 font-bold text-red-700">{fmtQty(l.qty - n)}만큼 이동 손실로 기록됩니다.</p>}
                </Card>
              </li>
            ))}
          </ul>
          <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
          <Button size="lg" variant="success" className="w-full" disabled={busy || recvInvalid}
            onClick={() => run('도착 확정', 'receive', {
              lines: recvRows.map((r) => ({ lineId: r.l.lineId, receivedQty: r.n })), memo: memo.trim() || null,
            })}>
            {busy ? '처리 중…' : `${t.toWarehouseName} 도착 확정`}
          </Button>
        </>
      ) : (
        <div className="mb-4">
          <Table head={['품목', '보낸 수량', '받은 수량', '손실']}>
            {t.lines.map((l) => (
              <tr key={l.lineId}>
                <td><span className="font-bold">{l.itemName}</span> <span className="text-sm text-slate-700">{l.sku}</span></td>
                <td className="text-right text-lg"><Qty value={l.qty} /></td>
                <td className="text-right">{l.receivedQty == null ? '-' : <Qty value={l.receivedQty} />}</td>
                <td className="text-right">{l.lostQty ? <Qty value={l.lostQty} className="text-red-700" /> : '-'}</td>
              </tr>
            ))}
          </Table>
        </div>
      )}

      {t.status === 'REQUESTED' && (
        <div className="grid gap-2 sm:grid-cols-2">
          <Button size="lg" disabled={busy} onClick={() => setAsk('ship')}>{t.fromWarehouseName}에서 출발</Button>
          {isManager && <Button size="lg" variant="neutral" disabled={busy} onClick={() => setAsk('cancel')}>요청 취소</Button>}
        </div>
      )}
      {ask === 'ship' && (
        <ConfirmSheet title="출발 처리" okLabel="네, 출발" busy={busy} onClose={() => setAsk(undefined)} onOk={() => run('출발', 'ship')}
          text={<>{t.fromWarehouseName} 재고에서 빠지고 {t.toWarehouseName}에 "오는 중"으로 표시됩니다. 물건을 실었나요?</>} />
      )}
      {ask === 'cancel' && (
        <ConfirmSheet title="요청 취소" okLabel="네, 취소" variant="danger" busy={busy} onClose={() => setAsk(undefined)}
          onOk={() => run('취소', 'cancel')} text="이동 요청을 취소하고 잡아 둔 재고를 풀까요?" />
      )}
    </div>
  )
}
