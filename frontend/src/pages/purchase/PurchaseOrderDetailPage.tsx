import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { ConfirmSheet, Sheet } from '../../components/Pickers'
import { Button, Card, Field, Input, Loading, Notice, PageTitle, Qty, QtyInput, Select, Table } from '../../components/ui'
import { api, errorMessage, useApi, useKeyedPost } from '../../lib/api'
import { canPrintPo, fmtDate, fmtDateTime, fmtQty, packText, parseQty, splitPack } from '../../lib/format'
import type { PoDetail } from '../../lib/types'
import LinesEditor, { toLineRequests, type EditLine } from './LinesEditor'
import { PoBadges } from './PurchaseOrdersPage'

const returnable = (l: PoDetail['lines'][number]) => l.receivedQty - l.returnedQty

export default function PurchaseOrderDetailPage() {
  const id = Number(useParams().id)
  const { isManager } = useSession()
  const { data: po, error, reload, setData } = useApi<PoDetail>(`/purchase-orders/${id}`)
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const [busy, setBusy] = useState(false)
  const [editing, setEditing] = useState<EditLine[]>()
  const [ret, setRet] = useState<{ lineId: string; qty: string; memo: string }>()
  const post = useKeyedPost()
  const [ask, setAsk] = useState<{ text: string; label: string; run: () => void }>()

  if (error) return <Notice kind="error">{error}</Notice>
  if (!po) return <Loading />

  const act = async (label: string, fn: () => Promise<PoDetail | unknown>) => {
    setBusy(true)
    try {
      const r = await fn()
      if (r && typeof r === 'object' && 'lines' in r) setData(r as PoDetail)
      else reload()
      setMsg({ kind: 'success', text: `${label} 완료` })
      return true
    } catch (e) {
      setMsg({ kind: 'error', text: errorMessage(e) })
      return false
    } finally {
      setBusy(false)
    }
  }
  const transition = (path: string, label: string, confirmText: string) =>
    setAsk({ text: confirmText, label, run: () => act(label, () => api.post<PoDetail>(`/purchase-orders/${id}/${path}`).then((r) => r.data)) })

  const editReq = editing && toLineRequests(editing)
  const saveLines = async () => {
    if (!editReq) return
    if (await act('줄 수정', () => api.put<PoDetail>(`/purchase-orders/${id}/lines`, { lines: editReq }).then((r) => r.data))) {
      setEditing(undefined)
    }
  }

  const retLine = ret && po.lines.find((l) => String(l.lineId) === ret.lineId)
  const retQty = ret ? parseQty(ret.qty) : null
  const submitReturn = async () => {
    if (!ret || !retLine || retQty == null) return
    if (await act('공급처 반품', () => post(`/purchase-orders/${id}/returns`, { lineId: retLine.lineId, qty: retQty, memo: ret.memo.trim() }))) {
      setRet(undefined)
    }
  }

  const s = po.status
  const canReceive = s === 'ORDERED' || s === 'PARTIALLY_RECEIVED'
  const canReturn = (s === 'PARTIALLY_RECEIVED' || s === 'RECEIVED' || s === 'CLOSED') && po.lines.some((l) => returnable(l) > 0)

  return (
    <>
      <PageTitle actions={<PoBadges po={po} />}>발주서 #{po.id}</PageTitle>
      {msg && <Notice kind={msg.kind} onClose={() => setMsg(undefined)}>{msg.text}</Notice>}

      <Card className="mb-4">
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 sm:grid-cols-[auto_1fr_auto_1fr]">
          <dt className="font-bold">공급처</dt><dd>{po.supplierName}</dd>
          <dt className="font-bold">입고 창고</dt><dd>{po.warehouseName}</dd>
          <dt className="font-bold">주문</dt><dd>{fmtDateTime(po.orderedAt)}</dd>
          <dt className="font-bold">도착 예정</dt><dd>{fmtDate(po.expectedAt)}</dd>
          {po.memo && <><dt className="font-bold">메모</dt><dd className="sm:col-span-3">{po.memo}</dd></>}
        </dl>
      </Card>

      <div className="mb-4 flex flex-wrap gap-2">
        {canReceive && <Link to={`/receiving/${po.id}`}><Button variant="success" size="lg">입고 받기</Button></Link>}
        {isManager && s === 'DRAFT' && !editing && (
          <>
            <Button size="lg" disabled={busy} onClick={() => transition('confirm', '확정', '이 발주서를 확정(주문)할까요?')}>확정(주문)</Button>
            <Button variant="neutral" size="lg" onClick={() => setEditing(po.lines.map((l) => ({
              itemId: l.itemId, sku: l.sku, name: l.itemName, unitPrice: l.unitPrice == null ? '' : String(l.unitPrice), unit: l.unit,
              qty: String(l.packSize == null ? l.orderedQty : splitPack(l.orderedQty, l.packSize).packs),
              packName: l.packName, packSize: l.packSize, byPack: l.packSize != null,
            })))}>줄 수정</Button>
          </>
        )}
        {isManager && s === 'PARTIALLY_RECEIVED' && (
          <Button variant="neutral" size="lg" disabled={busy}
            onClick={() => transition('close', '마감', '남은 수량을 더 받지 않고 마감할까요?')}>남은 수량 마감</Button>
        )}
        {canReturn && <Button variant="danger" size="lg" onClick={() => setRet({ lineId: '', qty: '', memo: '' })}>공급처 반품</Button>}
        {isManager && canPrintPo(s) && (
          <Link to={`/purchase-orders/${po.id}/print`}><Button variant="neutral" size="lg">발주서 인쇄</Button></Link>
        )}
        {isManager && (s === 'DRAFT' || s === 'ORDERED') && !editing && (
          <Button variant="neutral" size="lg" disabled={busy} onClick={() => transition('cancel', '취소', '발주서를 취소할까요?')}>발주 취소</Button>
        )}
      </div>

      {editing ? (
        <Card className="mb-4">
          <h2 className="mb-3 text-lg font-extrabold">줄 수정</h2>
          <LinesEditor lines={editing} onChange={setEditing} warehouseId={po.warehouseId} supplierId={po.supplierId} />
          <div className="mt-4 flex gap-2">
            <Button disabled={busy || !editReq} onClick={saveLines}>저장</Button>
            <Button variant="neutral" onClick={() => setEditing(undefined)}>취소</Button>
          </div>
        </Card>
      ) : (
        <div className="mb-6">
          <Table head={['품목', '주문', '입고', '반품', '남음', '단가']}>
            {po.lines.map((l) => (
              <tr key={l.lineId}>
                <td><span className="font-bold">{l.itemName}</span> <span className="text-sm text-slate-700">{l.sku}</span></td>
                <td className="text-right">{l.packSize == null ? <Qty value={l.orderedQty} /> : <b className="tabular-nums">{packText(l.orderedQty, l.unit, l)}</b>}</td>
                <td className="text-right"><Qty value={l.receivedQty} className="text-green-800" /></td>
                <td className="text-right">{l.returnedQty > 0 ? <Qty value={l.returnedQty} className="text-red-700" /> : '-'}</td>
                <td className="text-right text-lg">{l.remaining > 0 ? <Qty value={l.remaining} /> : '0'}</td>
                <td className="text-right tabular-nums">{l.unitPrice == null ? '-' : fmtQty(l.unitPrice)}{l.unitPrice != null && l.packName && `/${l.packName}`}</td>
              </tr>
            ))}
          </Table>
        </div>
      )}

      <h2 className="mb-2 text-lg font-extrabold">입고 이력</h2>
      {po.receipts.length === 0 ? <p className="text-slate-700">아직 입고된 것이 없습니다.</p> : (
        <ul className="grid gap-2">
          {po.receipts.map((r) => (
            <li key={r.receiptId}>
              <Card className="p-3">
                <div className="font-bold">{fmtDateTime(r.receivedAt)} · {r.createdByName ?? '-'}</div>
                <div>{r.lines.map((x) => {
                  const l = po.lines.find((y) => y.lineId === x.lineId)
                  return `${l?.itemName ?? x.lineId} ${fmtQty(x.qty)}`
                }).join(', ')}</div>
                {r.memo && <div className="text-slate-700">{r.memo}</div>}
              </Card>
            </li>
          ))}
        </ul>
      )}

      {ask && (
        <ConfirmSheet title={ask.label} text={ask.text} okLabel={`네, ${ask.label}`} busy={busy}
          onOk={() => { ask.run(); setAsk(undefined) }} onClose={() => setAsk(undefined)} />
      )}

      {ret && (
        <Sheet title="공급처 반품" onClose={() => setRet(undefined)}>
          <Field label="품목">
            <Select value={ret.lineId} onChange={(e) => setRet({ ...ret, lineId: e.target.value })}>
              <option value="">선택</option>
              {po.lines.filter((l) => returnable(l) > 0).map((l) => (
                <option key={l.lineId} value={l.lineId}>{l.itemName} (반품 가능 {fmtQty(returnable(l))})</option>
              ))}
            </Select>
          </Field>
          <Field label="수량"><QtyInput value={ret.qty} onChange={(e) => setRet({ ...ret, qty: e.target.value })} /></Field>
          {retLine && retQty != null && retQty > returnable(retLine) && (
            <Notice kind="error">반품 가능 수량({fmtQty(returnable(retLine))})보다 많습니다.</Notice>
          )}
          <Field label="사유 (필수)"><Input value={ret.memo} maxLength={200} onChange={(e) => setRet({ ...ret, memo: e.target.value })} /></Field>
          <Button size="lg" variant="danger" className="w-full" onClick={submitReturn}
            disabled={busy || !retLine || retQty == null || retQty > returnable(retLine) || !ret.memo.trim()}>
            {busy ? '처리 중…' : '반품하기'}
          </Button>
        </Sheet>
      )}
    </>
  )
}
