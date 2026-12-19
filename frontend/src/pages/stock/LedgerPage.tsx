import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { Sheet } from '../../components/Pickers'
import { Badge, Button, Card, Empty, Field, Input, Loading, Notice, PageTitle, Qty, Select, Table } from '../../components/ui'
import { errorMessage, useApi, useKeyedPost, usePaged } from '../../lib/api'
import { fmtDate, fmtDateTime, ledgerTypeLabel, reasonLabel } from '../../lib/format'
import type { Item, LedgerRow, Member } from '../../lib/types'

/** 발주·이동·실사 문서에서 생긴 기록은 서버가 정정을 막는다(문서에서 처리). */
const DOCUMENT_TYPES = new Set(['RECEIPT', 'RETURN_OUT', 'TRANSFER_OUT', 'TRANSFER_IN'])
const canReverse = (r: LedgerRow) =>
  !r.reversed && r.reversalOf == null && !DOCUMENT_TYPES.has(r.type) && r.reason !== 'TRANSIT_LOSS' && r.reason !== 'COUNT'

function TypeCell({ r }: { r: LedgerRow }) {
  return (
    <span className="flex flex-wrap items-center gap-1">
      <span className="font-bold">{ledgerTypeLabel[r.type]}</span>
      {r.reason && r.reason !== 'CORRECTION' && <span className="text-slate-700">· {reasonLabel[r.reason]}</span>}
      {r.reversalOf != null && <Badge tone="warn">정정 기록</Badge>}
      {r.reversed && <Badge tone="muted">정정됨</Badge>}
    </span>
  )
}

function ItemLink({ r }: { r: LedgerRow }) {
  return <Link to={`/stocks/${r.itemId}/ledger`} className="font-bold text-blue-800 underline">{r.itemName}</Link>
}

/** 품목 원장(/stocks/:itemId/ledger) 또는 매장 전체 처리 내역(/activity, OWNER·MANAGER). */
export default function LedgerPage() {
  const itemParam = useParams().itemId
  const storeWide = itemParam == null
  const itemId = Number(itemParam)
  const [sp] = useSearchParams()
  const { warehouses, isManager, isOwner } = useSession()
  const [f, setF] = useState({ warehouseId: sp.get('warehouseId') ?? '', from: '', to: '', memberId: '' })
  const { data: item } = useApi<Item>(storeWide ? null : `/items/${itemId}`)
  const { data: members } = useApi<Member[]>(isOwner ? '/members' : null) // 직원 목록은 사장만 볼 수 있다
  const { rows, loading, error, hasMore, more, reload } = usePaged<LedgerRow>(storeWide ? '/ledger' : `/stocks/${itemId}/ledger`, f)
  const [target, setTarget] = useState<LedgerRow>()
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const post = useKeyedPost()
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.value })

  const reverse = async () => {
    if (!target) return
    setBusy(true)
    try {
      await post(`/ledger/${target.id}/reverse`, { memo: memo.trim() || null })
      setMsg({ kind: 'success', text: `정정했습니다 · ${ledgerTypeLabel[target.type]} 기록을 되돌렸습니다.` })
      setTarget(undefined)
      setMemo('')
      reload()
    } catch (e) {
      setMsg({ kind: 'error', text: errorMessage(e) })
      setTarget(undefined)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageTitle>{storeWide ? '처리 내역' : item ? `${item.name} 기록` : '기록'} {item && <span className="text-lg text-slate-700">{item.sku}</span>}</PageTitle>
      {msg && <Notice kind={msg.kind} onClose={() => setMsg(undefined)}>{msg.text}</Notice>}

      <Card className="mb-4 grid grid-cols-2 gap-x-3 lg:grid-cols-4">
        <Field label="창고">
          <Select value={f.warehouseId} onChange={set('warehouseId')}>
            <option value="">전체 창고</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </Select>
        </Field>
        <Field label="시작일"><Input type="date" value={f.from} onChange={set('from')} /></Field>
        <Field label="종료일"><Input type="date" value={f.to} onChange={set('to')} /></Field>
        {isOwner && (
          <Field label="처리자">
            <Select value={f.memberId} onChange={set('memberId')}>
              <option value="">전체</option>
              {members?.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
            </Select>
          </Field>
        )}
      </Card>

      {error && <Notice kind="error">{error}</Notice>}
      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? <Empty>기록이 없습니다.</Empty> : (
        <>
          <ul className="grid gap-2 md:hidden">
            {rows.map((r) => (
              <li key={r.id}>
                <Card className="p-3">
                  {storeWide && <ItemLink r={r} />}
                  <div className="flex items-start justify-between gap-2">
                    <TypeCell r={r} />
                    <Qty value={r.qty} unit={r.unit} signed className="text-xl" />
                  </div>
                  <div className="mt-1 text-sm text-slate-700">
                    {fmtDateTime(r.occurredAt)} · {r.warehouseName} · {r.createdByName ?? '자동'}
                    {r.expiresOn && <> · 유통 {fmtDate(r.expiresOn)}</>}
                  </div>
                  {r.memo && <div className="mt-1">{r.memo}</div>}
                  {isManager && canReverse(r) && (
                    <Button variant="neutral" className="mt-2" onClick={() => setTarget(r)}>정정</Button>
                  )}
                </Card>
              </li>
            ))}
          </ul>
          <div className="hidden md:block">
            <Table head={['시각', ...(storeWide ? ['품목'] : []), '창고', '유형', '수량', '유통기한', '처리자', '메모', '']}>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td className="whitespace-nowrap">{fmtDateTime(r.occurredAt)}</td>
                  {storeWide && <td><ItemLink r={r} /></td>}
                  <td>{r.warehouseName}</td>
                  <td><TypeCell r={r} /></td>
                  <td className="text-right text-lg"><Qty value={r.qty} unit={r.unit} signed /></td>
                  <td>{r.expiresOn ? fmtDate(r.expiresOn) : ''}</td>
                  <td>{r.createdByName ?? '자동'}</td>
                  <td>{r.memo}</td>
                  <td>{isManager && canReverse(r) && <Button variant="neutral" onClick={() => setTarget(r)}>정정</Button>}</td>
                </tr>
              ))}
            </Table>
          </div>
          {hasMore && <Button variant="neutral" className="mt-4 w-full" onClick={more} disabled={loading}>더 보기</Button>}
        </>
      )}

      {target && (
        <Sheet title="기록 정정" onClose={() => setTarget(undefined)}>
          <p className="mb-3 text-lg">
            {fmtDateTime(target.occurredAt)} {ledgerTypeLabel[target.type]} <Qty value={target.qty} unit={target.unit} signed />
            을(를) 되돌리는 반대 기록을 남깁니다. 원래 기록은 지워지지 않습니다.
          </p>
          <Field label="정정 사유 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
          <Button size="lg" variant="danger" className="w-full" disabled={busy} onClick={reverse}>
            {busy ? '처리 중…' : '정정하기'}
          </Button>
        </Sheet>
      )}
    </>
  )
}
