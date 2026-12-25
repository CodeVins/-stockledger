import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { Button, Card, Field, Input, Notice, PageTitle, Select } from '../../components/ui'
import { api, errorMessage, useApi } from '../../lib/api'
import type { PoDetail, Supplier } from '../../lib/types'
import LinesEditor, { toLineRequests, type EditLine } from './LinesEditor'

export default function PurchaseOrderFormPage() {
  const navigate = useNavigate()
  const { warehouses, current } = useSession()
  const { data: suppliers } = useApi<Supplier[]>('/suppliers', { active: true })
  const [supplierId, setSupplierId] = useState('')
  const [warehouseId, setWarehouseId] = useState(String(current?.id ?? ''))
  const [memo, setMemo] = useState('')
  const [lines, setLines] = useState<EditLine[]>([])
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const reqLines = toLineRequests(lines)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!reqLines) return
    setBusy(true)
    try {
      const r = await api.post<PoDetail>('/purchase-orders', {
        supplierId: Number(supplierId), warehouseId: Number(warehouseId), memo: memo.trim() || null, lines: reqLines,
      })
      navigate(`/purchase-orders/${r.data.id}`, { replace: true })
    } catch (err) {
      setError(errorMessage(err))
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="mx-auto max-w-3xl">
      <PageTitle>새 발주서</PageTitle>
      {error && <Notice kind="error" onClose={() => setError(undefined)}>{error}</Notice>}
      {suppliers?.length === 0 && <Notice kind="warn">공급처가 없습니다. 공급처 화면에서 먼저 등록해 주세요.</Notice>}
      <Card className="mb-4 grid gap-x-4 sm:grid-cols-2">
        <Field label="공급처">
          <Select required value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
            <option value="">선택</option>
            {suppliers?.map((s) => <option key={s.id} value={s.id}>{s.name} (리드타임 {s.leadTimeDays}일)</option>)}
          </Select>
        </Field>
        <Field label="입고 창고">
          <Select required value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </Select>
        </Field>
        <div className="sm:col-span-2">
          <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
        </div>
      </Card>
      <Card className="mb-4">
        <h2 className="mb-3 text-lg font-extrabold">주문 품목</h2>
        <LinesEditor lines={lines} onChange={setLines} warehouseId={Number(warehouseId) || undefined} supplierId={Number(supplierId) || undefined} />
      </Card>
      {lines.length > 0 && !reqLines && <Notice kind="warn">수량은 0보다 큰 숫자(소수 3자리까지, 묶음은 1 이상 정수), 단가는 0 이상 숫자로 입력해 주세요.</Notice>}
      <Button type="submit" size="lg" className="w-full" disabled={busy || !reqLines || !supplierId}>
        {busy ? '저장 중…' : '작성 중으로 저장'}
      </Button>
      <p className="mt-2 text-center text-slate-700">저장 후 상세 화면에서 "확정"을 눌러야 주문됩니다.</p>
    </form>
  )
}
