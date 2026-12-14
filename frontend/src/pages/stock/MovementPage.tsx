import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { ItemPicker, StockPicker } from '../../components/Pickers'
import { Button, Card, Choice, Field, Input, Notice, PageTitle, Qty, QtyInput } from '../../components/ui'
import { errorMessage, useKeyedPost } from '../../lib/api'
import { fmtQty, parseQty } from '../../lib/format'
import type { MovementResponse } from '../../lib/types'

export type MovementKind = 'issue' | 'disposal' | 'return'

const CONFIG = {
  issue: { title: '출고', url: '/issues', variant: 'primary', fromStock: true },
  disposal: { title: '폐기', url: '/disposals', variant: 'danger', fromStock: true },
  return: { title: '고객 반품', url: '/returns', variant: 'success', fromStock: false },
} as const

/** 고른 품목. available은 출고·폐기에서만(재고에서 고를 때) 안다. */
export interface Picked { itemId: number; name: string; sku: string; unit: string; warehouseId?: number; available?: number }

/**
 * 출고·폐기·고객 반품 공용 입력 화면. 홈 버튼에서 열면 품목부터 고르고,
 * 현재고 목록에서 열면 location.state.picked로 품목이 채워져 온다.
 */
export default function MovementPage({ kind }: { kind: MovementKind }) {
  const cfg = CONFIG[kind]
  const { current } = useSession()
  const location = useLocation()
  const [picked, setPicked] = useState<Picked | undefined>((location.state as { picked?: Picked } | null)?.picked)
  const [qty, setQty] = useState('')
  const [purpose, setPurpose] = useState<'SALE' | 'USAGE'>('SALE')
  const [reason, setReason] = useState<'EXPIRED' | 'DAMAGED' | 'OTHER'>('EXPIRED')
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [done, setDone] = useState<string>()
  const post = useKeyedPost()

  // 다른 창고로 바꾸면 그 창고 재고 기준으로 다시 고른다
  useEffect(() => {
    if (picked?.warehouseId && current && picked.warehouseId !== current.id) setPicked(undefined)
  }, [current, picked])

  const n = parseQty(qty)
  const over = cfg.fromStock && n != null && picked?.available != null && n > picked.available
  const memoRequired = kind === 'return' || (kind === 'disposal' && reason === 'OTHER')
  const canSubmit = !!picked && !!current && n != null && !over && (!memoRequired || memo.trim() !== '') && !busy

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!canSubmit || !picked || !current) return
    setBusy(true)
    setError(undefined)
    const body = {
      itemId: picked.itemId, warehouseId: current.id, qty: n, memo: memo.trim() || null,
      ...(kind === 'issue' && { purpose }), ...(kind === 'disposal' && { reason }),
    }
    try {
      const r = await post<MovementResponse>(cfg.url, body)
      setDone(`${cfg.title} 완료 · ${picked.name} ${fmtQty(n)}${picked.unit} · 남은 가용 ${fmtQty(r.available)}${picked.unit}`)
      setPicked({ ...picked, warehouseId: current.id, available: r.available })
      setQty('')
      setMemo('')
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  if (!current) {
    return <Notice kind="warn">창고가 없습니다. 사장님이 창고를 먼저 등록해야 합니다.</Notice>
  }

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>{cfg.title} <span className="text-lg font-bold text-slate-700">· {current.name}</span></PageTitle>
      {done && <Notice kind="success" onClose={() => setDone(undefined)}>✓ {done}</Notice>}
      {error && <Notice kind="error" onClose={() => setError(undefined)}>{error}</Notice>}

      {!picked ? (
        <Card>
          <h2 className="mb-3 text-lg font-bold">1. 품목 고르기</h2>
          {cfg.fromStock ? (
            <StockPicker warehouseId={current.id} onPick={(r) => setPicked({
              itemId: r.itemId, name: r.itemName, sku: r.sku, unit: r.unit, warehouseId: r.warehouseId, available: r.available,
            })} />
          ) : (
            <ItemPicker onPick={(r) => setPicked({ itemId: r.id, name: r.name, sku: r.sku, unit: r.unit })} />
          )}
        </Card>
      ) : (
        <form onSubmit={submit}>
          <Card className="mb-4">
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-xl font-extrabold">{picked.name}</div>
                <div className="text-slate-700">{picked.sku}</div>
              </div>
              <Button variant="neutral" onClick={() => { setPicked(undefined); setDone(undefined) }}>다른 품목</Button>
            </div>
            {picked.available != null && (
              <div className="mt-3 rounded-lg bg-slate-100 p-3 text-lg">
                지금 가용 <Qty value={picked.available} unit={picked.unit} className="text-2xl" />
              </div>
            )}
          </Card>

          <Card className="mb-4">
            <Field label={`수량 (${picked.unit})`}>
              <QtyInput value={qty} onChange={(e) => setQty(e.target.value)} placeholder="0" autoFocus aria-invalid={over || undefined} />
            </Field>
            {qty !== '' && n == null && <Notice kind="warn">0보다 큰 숫자를 입력해 주세요(소수 3자리까지).</Notice>}
            {over && <Notice kind="error">가용 재고({fmtQty(picked.available)}{picked.unit})보다 많습니다.</Notice>}

            {kind === 'issue' && (
              <Field label="목적">
                <Choice value={purpose} onChange={setPurpose} options={[['SALE', '판매'], ['USAGE', '매장 사용']]} />
              </Field>
            )}
            {kind === 'disposal' && (
              <Field label="사유">
                <Choice value={reason} onChange={setReason}
                  options={[['EXPIRED', '유통기한'], ['DAMAGED', '파손'], ['OTHER', '기타']]} />
              </Field>
            )}
            <Field label={memoRequired ? '메모 (필수)' : '메모 (선택)'}
              hint={kind === 'return' ? '반품 사유를 적어 주세요' : undefined}>
              <Input value={memo} maxLength={200} onChange={(e) => setMemo(e.target.value)} />
            </Field>
          </Card>

          <Button type="submit" size="lg" variant={cfg.variant} className="sticky bottom-20 w-full shadow-lg md:static md:shadow-none" disabled={!canSubmit}>
            {busy ? '처리 중…' : n != null ? `${fmtQty(n)}${picked.unit} ${cfg.title}하기` : `${cfg.title}하기`}
          </Button>
        </form>
      )}
      <p className="mt-6 text-center">
        <Link to="/" className="font-bold text-blue-800 underline">홈으로</Link>
      </p>
    </div>
  )
}
