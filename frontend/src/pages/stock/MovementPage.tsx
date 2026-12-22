import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { ItemPicker, Sheet, StockPicker } from '../../components/Pickers'
import { Badge, Button, Card, Choice, Field, Input, Notice, PageTitle, Qty, QtyInput, Select } from '../../components/ui'
import { errorCode, errorMessage, useApi, useKeyedPost } from '../../lib/api'
import { addLine, lineError, toBatchLines, type CartLine, type Picked } from '../../lib/cart'
import { expiryLabel, expiryStatus, expiryTone, fmtQty, parseQty, todayKst } from '../../lib/format'
import type { BatchMovementResponse, LotRow, StockRow } from '../../lib/types'

export type { Picked }
export type MovementKind = 'issue' | 'disposal' | 'return'

const CONFIG = {
  issue: { title: '출고', url: '/issues/batch', variant: 'primary', fromStock: true },
  disposal: { title: '폐기', url: '/disposals/batch', variant: 'danger', fromStock: true },
  return: { title: '고객 반품', url: '/returns/batch', variant: 'success', fromStock: false },
} as const

/**
 * 출고·폐기·고객 반품 공용 입력 화면. 품목을 여러 개 담아 한 번에(전부 아니면 전무) 처리한다.
 * 현재고 목록에서 열면 location.state.picked 한 줄이 담긴 상태로 시작한다.
 */
export default function MovementPage({ kind }: { kind: MovementKind }) {
  const cfg = CONFIG[kind]
  const { current } = useSession()
  const location = useLocation()
  const [lines, setLines] = useState<CartLine[]>(() => {
    const p = (location.state as { picked?: Picked } | null)?.picked
    return p ? addLine([], p) : []
  })
  const [adding, setAdding] = useState(false)
  const [focusId, setFocusId] = useState<number>()
  const [purpose, setPurpose] = useState<'SALE' | 'USAGE'>('SALE')
  const [reason, setReason] = useState<'EXPIRED' | 'DAMAGED' | 'OTHER'>('EXPIRED')
  const [memo, setMemo] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [expiredOnly, setExpiredOnly] = useState(false)
  const [done, setDone] = useState<{ text: string; rows: string[] }>()
  const post = useKeyedPost()
  const recent = useApi<StockRow[]>(current ? '/stocks/recent-items' : null, { warehouseId: current?.id })
  const inputs = useRef(new Map<number, HTMLInputElement>())

  // 다른 창고로 바꾸면 담은 목록을 비운다(가용이 그 창고 기준이라서)
  const whId = current?.id
  const prevWh = useRef(whId)
  useEffect(() => {
    if (prevWh.current !== whId) setLines([])
    prevWh.current = whId
  }, [whId])

  // 방금 담은(또는 다시 고른) 줄의 수량 칸으로 한 번만 옮긴다. 비우지 않으면 타자마다 포커스를 빼앗는다
  useEffect(() => {
    if (focusId == null) return
    inputs.current.get(focusId)?.focus()
    setFocusId(undefined)
  }, [focusId, lines])

  const pick = (p: Picked) => {
    setLines((ls) => addLine(ls, cfg.fromStock ? p : { ...p, available: undefined }))
    setFocusId(p.itemId)
    setAdding(false)
    setDone(undefined)
  }
  const fromRow = (r: StockRow): Picked => ({
    itemId: r.itemId, name: r.itemName, sku: r.sku, unit: r.unit, warehouseId: r.warehouseId, available: r.available,
    lotTracked: r.lotTracked, nextExpiresOn: r.nextExpiresOn, expiredQty: r.expiredQty,
  })
  const patch = (itemId: number, p: Partial<CartLine>) => setLines((ls) => ls.map((l) => (l.itemId === itemId ? { ...l, ...p } : l)))
  const setQty = (itemId: number, qty: string) => patch(itemId, { qty })
  const today = todayKst()
  const remove = (itemId: number) => setLines((ls) => ls.filter((l) => l.itemId !== itemId))

  const memoRequired = kind === 'return' || (kind === 'disposal' && reason === 'OTHER')
  const check = (l: CartLine) => lineError(l, cfg.fromStock, kind === 'issue')
  const invalid = lines.some((l) => check(l))
  // 지난 재고뿐이라 출고가 막히면 폐기 화면에 그 품목을 담아 보낸다(지난 재고가 있는 첫 줄)
  const staleLine = lines.find((l) => l.expiredQty)
  const staleState = staleLine && {
    picked: { ...staleLine, warehouseId: current?.id } satisfies Picked,
  }
  const canSubmit = !!current && lines.length > 0 && !invalid && (!memoRequired || memo.trim() !== '') && !busy

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!canSubmit || !current) return
    setBusy(true)
    setError(undefined)
    const body = {
      warehouseId: current.id, lines: toBatchLines(lines), memo: memo.trim() || null,
      ...(kind === 'issue' && { purpose }), ...(kind === 'disposal' && { reason }),
    }
    try {
      const r = await post<BatchMovementResponse>(cfg.url, body)
      const rows = lines.map((l, i) => `${l.name} ${fmtQty(parseQty(l.qty))}${l.unit} · 남은 가용 ${fmtQty(r.lines[i].available)}${l.unit}`)
      setDone({ text: `${lines.length}개 품목 ${cfg.title} 완료`, rows })
      setLines([])
      setMemo('')
      recent.reload()
    } catch (err) {
      setError(errorMessage(err))
      setExpiredOnly(errorCode(err) === 'EXPIRED_STOCK_ONLY')
    } finally {
      setBusy(false)
    }
  }

  if (!current) {
    return <Notice kind="warn">창고가 없습니다. 사장님이 창고를 먼저 등록해야 합니다.</Notice>
  }

  const picker = cfg.fromStock
    ? <StockPicker warehouseId={current.id} onPick={(r) => pick(fromRow(r))} />
    : <ItemPicker onPick={(r) => pick({ itemId: r.id, name: r.name, sku: r.sku, unit: r.unit, lotTracked: r.lotTracked })} />

  return (
    <div className="mx-auto max-w-xl">
      <PageTitle>{cfg.title} <span className="text-lg font-bold text-slate-700">· {current.name}</span></PageTitle>
      {done && (
        <Notice kind="success" onClose={() => setDone(undefined)}>
          ✓ {done.text}
          <ul className="mt-1 text-base font-semibold">{done.rows.map((t) => <li key={t}>{t}</li>)}</ul>
        </Notice>
      )}
      {error && (
        <Notice kind="error" onClose={() => setError(undefined)}>
          {error}
          {expiredOnly && <> <Link to="/move/disposal" state={staleState} className="underline">지난 재고 폐기하러 가기</Link></>}
        </Notice>
      )}

      {!!recent.data?.length && (
        <div className="mb-4">
          <div className="mb-2 font-bold text-slate-800">최근 처리한 품목</div>
          <div className="flex flex-wrap gap-2">
            {recent.data.map((r) => {
              const inCart = lines.some((l) => l.itemId === r.itemId)
              return (
                <button key={r.itemId} type="button" onClick={() => pick(fromRow(r))}
                  className={inCart
                    ? 'min-h-11 rounded-full border-2 border-blue-700 bg-blue-50 px-4 font-bold text-blue-900'
                    : 'min-h-11 rounded-full border-2 border-slate-400 bg-white px-4 font-bold text-slate-900 hover:border-blue-700'}>
                  {inCart && '✓ '}{r.itemName}
                </button>
              )
            })}
          </div>
        </div>
      )}

      {lines.length === 0 ? (
        <Card>
          <h2 className="mb-3 text-lg font-bold">품목 고르기</h2>
          {picker}
        </Card>
      ) : (
        <form onSubmit={submit}>
          <Card className="mb-4">
            <h2 className="mb-2 text-lg font-bold">담은 품목 {lines.length}개</h2>
            <ul className="divide-y divide-slate-200">
              {lines.map((l) => {
                const err = l.qty !== '' ? check(l) : undefined
                return (
                  <li key={l.itemId} className="py-3">
                    <div className="flex items-center gap-3">
                      <div className="min-w-0 flex-1">
                        <div className="truncate text-lg font-extrabold">{l.name}</div>
                        <div className="text-sm text-slate-700">
                          {l.sku}{l.available != null && <> · 가용 <Qty value={l.available} unit={l.unit} /></>}
                        </div>
                      </div>
                      <div className="w-28 shrink-0">
                        <QtyInput value={l.qty} placeholder="0" aria-label={`${l.name} 수량`} aria-invalid={!!err || undefined}
                          ref={(el) => { if (el) inputs.current.set(l.itemId, el); else inputs.current.delete(l.itemId) }}
                          onChange={(e) => setQty(l.itemId, e.target.value)} />
                      </div>
                      <span className="w-6 font-bold">{l.unit}</span>
                      <Button variant="neutral" aria-label={`${l.name} 빼기`} onClick={() => remove(l.itemId)}>✕</Button>
                    </div>
                    {l.lotTracked && kind === 'issue' && l.nextExpiresOn && (
                      <IssueLotNote itemId={l.itemId} warehouseId={current.id} unit={l.unit} today={today} expiredQty={l.expiredQty} />
                    )}
                    {l.lotTracked && kind === 'disposal' && current && (
                      <LotSelect itemId={l.itemId} warehouseId={current.id} unit={l.unit} today={today}
                        value={l.lotId} onChange={(lotId) => patch(l.itemId, { lotId })} />
                    )}
                    {l.lotTracked && kind === 'return' && (
                      <div className="mt-2">
                        <Field label="유통기한">
                          <Input type="date" value={l.expiresOn ?? ''} aria-label={`${l.name} 유통기한`}
                            onChange={(e) => patch(l.itemId, { expiresOn: e.target.value || undefined })} />
                        </Field>
                      </div>
                    )}
                    {err && <p className="mt-1 font-bold text-red-700">⚠ {err}</p>}
                  </li>
                )
              })}
            </ul>
            <Button variant="neutral" className="mt-2 w-full" onClick={() => setAdding(true)}>+ 품목 더 담기</Button>
          </Card>

          <Card className="mb-4">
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
            {busy ? '처리 중…' : `${lines.length}개 품목 ${cfg.title}하기`}
          </Button>
        </form>
      )}

      {adding && <Sheet title="품목 더 담기" onClose={() => setAdding(false)}>{picker}</Sheet>}

      <p className="mt-6 text-center">
        <Link to="/" className="font-bold text-blue-800 underline">홈으로</Link>
      </p>
    </div>
  )
}

/** 출고에서 먼저 나갈 유통기한(오늘 이후 로트 중 가장 빠른 날짜)과 출고 안 되는 지난 재고. */
function IssueLotNote({ itemId, warehouseId, unit, today, expiredQty }: {
  itemId: number; warehouseId: number; unit: string; today: string; expiredQty?: number
}) {
  const lots = useApi<LotRow[]>(`/stocks/${itemId}/lots`, { warehouseId })
  const first = lots.data?.find((t) => expiryStatus(t.expiresOn, today) !== 'EXPIRED')
  return (
    <p className="mt-1 text-sm font-semibold text-slate-700">
      유통기한 빠른 순으로 나갑니다{first && <> · 먼저 <b>{expiryLabel(first.expiresOn, today)}</b></>}
      {!!expiredQty && <> · 출고 안 되는 지난 재고 <Qty value={expiredQty} unit={unit} /></>}
    </p>
  )
}

/** 폐기할 로트 고르기. 기본은 자동(유통기한 빠른 순, 지난 로트 포함). */
function LotSelect({ itemId, warehouseId, unit, today, value, onChange }: {
  itemId: number; warehouseId: number; unit: string; today: string; value?: number; onChange: (lotId?: number) => void
}) {
  const lots = useApi<LotRow[]>(`/stocks/${itemId}/lots`, { warehouseId })
  const picked = lots.data?.find((t) => t.lotId === value)
  return (
    <div className="mt-2 flex items-center gap-2">
      <Select value={value ?? ''} aria-label="폐기할 유통기한"
        onChange={(e) => onChange(e.target.value ? Number(e.target.value) : undefined)}>
        <option value="">자동: 유통기한 빠른 순</option>
        {lots.data?.map((t) => (
          <option key={t.lotId} value={t.lotId}>{expiryLabel(t.expiresOn, today)} · {fmtQty(t.onHand)}{unit}</option>
        ))}
      </Select>
      {picked && <Badge tone={expiryTone[expiryStatus(picked.expiresOn, today)]}>{expiryLabel(picked.expiresOn, today)}</Badge>}
    </div>
  )
}
