import { useState, type FormEvent } from 'react'
import { useSession } from '../../auth/Session'
import { ItemPicker } from '../../components/Pickers'
import { Button, Card, Field, Input, Notice, PageTitle, QtyInput } from '../../components/ui'
import { errorMessage, useKeyedPost } from '../../lib/api'
import { fmtQty, parseQty } from '../../lib/format'
import type { Item, MovementResponse } from '../../lib/types'

/** 초기 재고(OWNER·MANAGER). 이미 기록이 있는 품목·창고는 서버가 409로 막는다. */
export default function OpeningPage() {
  const { current } = useSession()
  const [item, setItem] = useState<Item>()
  const [qty, setQty] = useState('')
  const [memo, setMemo] = useState('')
  const [expiresOn, setExpiresOn] = useState('')
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const post = useKeyedPost()
  const n = parseQty(qty)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!item || !current || n == null || (item.lotTracked && !expiresOn)) return
    setBusy(true)
    try {
      await post<MovementResponse>('/stocks/opening', { itemId: item.id, warehouseId: current.id, qty: n, memo: memo.trim() || null,
        ...(item.lotTracked && { expiresOn }) })
      setMsg({ kind: 'success', text: `등록 완료 · ${item.name} ${fmtQty(n)}${item.unit} (${current.name})` })
      setItem(undefined)
      setQty('')
      setMemo('')
      setExpiresOn('')
    } catch (err) {
      setMsg({ kind: 'error', text: errorMessage(err) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>초기 재고 등록 <span className="text-lg text-slate-700">· {current?.name}</span></PageTitle>
      <p className="mb-4">처음 쓰기 시작할 때 창고에 있던 수량을 넣습니다. 창고는 위쪽 "작업 창고"에서 바꿉니다.</p>
      {msg && <Notice kind={msg.kind} onClose={() => setMsg(undefined)}>{msg.text}</Notice>}
      {!item ? (
        <Card><ItemPicker onPick={setItem} /></Card>
      ) : (
        <form onSubmit={submit}>
          <Card className="mb-4">
            <div className="mb-4 flex items-center justify-between gap-2">
              <div><div className="text-xl font-extrabold">{item.name}</div><div className="text-slate-700">{item.sku}</div></div>
              <Button variant="neutral" onClick={() => setItem(undefined)}>다른 품목</Button>
            </div>
            <Field label={`수량 (${item.unit})`}><QtyInput value={qty} onChange={(e) => setQty(e.target.value)} autoFocus /></Field>
            {item.lotTracked && (
              <Field label="유통기한 (필수)" hint="초기 재고는 한 번만 넣으므로 날짜가 섞여 있으면 가장 빠른 날짜로 넣으세요">
                <Input type="date" value={expiresOn} onChange={(e) => setExpiresOn(e.target.value)} />
              </Field>
            )}
            <Field label="메모 (선택)"><Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} /></Field>
          </Card>
          <Button type="submit" size="lg" className="w-full" disabled={busy || n == null || !current || (item.lotTracked && !expiresOn)}>
            {busy ? '처리 중…' : '등록하기'}
          </Button>
        </form>
      )}
    </div>
  )
}
