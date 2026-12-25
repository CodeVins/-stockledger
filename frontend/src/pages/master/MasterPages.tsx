import { ScanButton } from '../../components/Scanner'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { Sheet, useDebounced } from '../../components/Pickers'
import { Badge, Button, Card, Choice, Empty, Field, Input, Loading, Notice, PageTitle, QtyInput, Select, Table } from '../../components/ui'
import { api, errorMessage, useApi, usePaged } from '../../lib/api'
import { fmtQty, packText, parseQty, roleLabel, suggestionText } from '../../lib/format'
import type { Item, Member, ReorderSuggestion, Role, StockPolicy, Supplier, Warehouse, WarehouseType } from '../../lib/types'

const ActiveBadge = ({ active }: { active: boolean }) => <Badge tone={active ? 'ok' : 'muted'}>{active ? '사용 중' : '사용 안 함'}</Badge>

/** 추가·수정 시트 공용: 저장 버튼, 오류 표시. save가 성공하면 닫는다. */
function FormSheet({ title, onClose, save, children, valid = true }: {
  title: string; onClose: () => void; save: () => Promise<unknown>; children: ReactNode; valid?: boolean
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(undefined)
    try {
      await save()
      onClose()
    } catch (err) {
      setError(errorMessage(err))
      setBusy(false)
    }
  }
  return (
    <Sheet title={title} onClose={onClose}>
      <form onSubmit={submit}>
        {error && <Notice kind="error">{error}</Notice>}
        {children}
        <Button type="submit" size="lg" className="w-full" disabled={busy || !valid}>{busy ? '저장 중…' : '저장'}</Button>
      </form>
    </Sheet>
  )
}

function ActiveToggle({ value, onChange }: { value: boolean; onChange: (v: boolean) => void }) {
  return (
    <Field label="상태" hint="삭제 대신 '사용 안 함'으로 바꿉니다. 기록은 그대로 남습니다.">
      <Choice value={value ? 'on' : 'off'} onChange={(v) => onChange(v === 'on')} options={[['on', '사용 중'], ['off', '사용 안 함']]} />
    </Field>
  )
}

/* ───────── 품목 ───────── */

const NEW_ITEM = { sku: '', name: '', unit: '', category: '', barcode: '', lotTracked: false, packName: '', packSize: '' }

export function ItemsPage() {
  const [keyword, setKeyword] = useState('')
  const [showInactive, setShowInactive] = useState(false)
  const q = useDebounced(keyword)
  const { rows, loading, error, hasMore, more, reload } = usePaged<Item>('/items', { keyword: q, active: showInactive ? undefined : true })
  const [adding, setAdding] = useState(false)
  const [f, setF] = useState(NEW_ITEM)
  const pack = packInput(f)

  return (
    <>
      <PageTitle actions={<><Link to="/items/import"><Button variant="neutral">CSV로 등록</Button></Link><Button onClick={() => { setF(NEW_ITEM); setAdding(true) }}>+ 품목 추가</Button></>}>품목</PageTitle>
      <Card className="mb-4 grid gap-3 sm:grid-cols-[1fr_auto] sm:items-center">
        <Input type="search" placeholder="품목 이름 또는 SKU" value={keyword} onChange={(e) => setKeyword(e.target.value)} aria-label="검색" />
        <label className="flex min-h-12 items-center gap-2 font-bold">
          <input type="checkbox" className="size-6" checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
          사용 안 함 포함
        </label>
      </Card>
      {error && <Notice kind="error">{error}</Notice>}
      {loading && rows.length === 0 ? <Loading /> : rows.length === 0 ? <Empty>품목이 없습니다. 먼저 품목을 추가해 주세요.</Empty> : (
        <>
          <Table head={['이름 (눌러서 수정·안전재고)', 'SKU', '단위', '분류', '상태']}>
            {rows.map((it) => (
              <tr key={it.id}>
                <td><Link to={`/items/${it.id}`} className="font-bold text-blue-800 underline">{it.name}</Link></td>
                <td>{it.sku}</td>
                <td>{it.unit}</td>
                <td>{it.category ?? '-'}</td>
                <td><ActiveBadge active={it.active} /></td>
              </tr>
            ))}
          </Table>
          {hasMore && <Button variant="neutral" className="mt-4 w-full" onClick={more} disabled={loading}>더 보기</Button>}
        </>
      )}
      {adding && (
        <FormSheet title="품목 추가" onClose={() => setAdding(false)} valid={!!(f.sku.trim() && f.name.trim() && f.unit.trim() && pack)}
          save={() => api.post('/items', { ...f, category: f.category.trim() || null, barcode: f.barcode.trim() || null, packName: pack?.packName || null, packSize: pack?.packSize }).then(reload)}>
          <Field label="SKU (품목 코드)" hint="나중에 바꿀 수 없습니다"><Input required maxLength={50} value={f.sku} onChange={(e) => setF({ ...f, sku: e.target.value })} /></Field>
          <Field label="이름"><Input required maxLength={100} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} /></Field>
          <Field label="단위" hint="예: kg, 개, 팩, 박스"><Input required maxLength={20} value={f.unit} onChange={(e) => setF({ ...f, unit: e.target.value })} /></Field>
          <Field label="분류 (선택)"><Input maxLength={50} value={f.category} onChange={(e) => setF({ ...f, category: e.target.value })} /></Field>
          <PackFields name={f.packName} size={f.packSize} unit={f.unit} onChange={(p) => setF({ ...f, ...p })} />
          <BarcodeField value={f.barcode} onChange={(barcode) => setF({ ...f, barcode })} />
          <LotToggle value={f.lotTracked} onChange={(lotTracked) => setF({ ...f, lotTracked })} />
        </FormSheet>
      )}
    </>
  )
}

/** 품목 수정 + 창고별 안전재고 정책. 정책을 저장하면 그 창고의 현재고·미달 목록에 품목이 나온다. */
export function ItemDetailPage() {
  const id = Number(useParams().id)
  const { warehouses } = useSession()
  const { data: item, error, setData } = useApi<Item>(`/items/${id}`)
  const { data: policies, reload: reloadPolicies } = useApi<StockPolicy[]>(`/items/${id}/policies`)
  const { data: suppliers } = useApi<Supplier[]>('/suppliers', { active: true })
  const [edit, setEdit] = useState<{ name: string; unit: string; category: string; barcode: string; active: boolean; lotTracked: boolean; packName: string; packSize: string }>()
  const [pol, setPol] = useState<{ warehouse: Warehouse; supplierId: string; safetyStock: string; reorderQty: string }>()

  if (error) return <Notice kind="error">{error}</Notice>
  if (!item) return <Loading />

  const safety = pol && parseQty(pol.safetyStock, true)
  const reorder = pol && parseQty(pol.reorderQty)
  const editPack = edit && packInput(edit)

  return (
    <div className="mx-auto max-w-3xl">
      <PageTitle actions={<ActiveBadge active={item.active} />}>{item.name} <span className="text-lg text-slate-700">{item.sku}</span></PageTitle>
      <Card className="mb-4">
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-lg">
          <dt className="font-bold">단위</dt><dd>{item.unit}</dd>
          <dt className="font-bold">묶음</dt><dd>{item.packSize == null ? '-' : `1${item.packName} = ${fmtQty(item.packSize)}${item.unit}`}</dd>
          <dt className="font-bold">분류</dt><dd>{item.category ?? '-'}</dd>
          <dt className="font-bold">바코드</dt><dd>{item.barcode ?? '-'}</dd>
          <dt className="font-bold">유통기한</dt><dd>{item.lotTracked ? '관리함' : '관리 안 함'}</dd>
        </dl>
        <div className="mt-3 flex flex-wrap gap-2">
          <Button variant="neutral" onClick={() => setEdit({ name: item.name, unit: item.unit, category: item.category ?? '', barcode: item.barcode ?? '', active: item.active, lotTracked: item.lotTracked, packName: item.packName ?? '', packSize: item.packSize == null ? '' : String(item.packSize) })}>품목 수정</Button>
          <Link to={`/stocks/${item.id}/ledger`}><Button variant="neutral">기록(원장) 보기</Button></Link>
        </div>
      </Card>

      <h2 className="mb-2 text-xl font-extrabold">창고별 안전재고 · 자동 발주</h2>
      <p className="mb-3 text-slate-800">가용 + 오는 중 수량이 안전재고보다 적으면 매일 03:00에 "발주 수량"만큼 발주서 초안이 만들어집니다.</p>
      {suppliers?.length === 0 && <Notice kind="warn">공급처가 없습니다. 공급처를 먼저 등록해야 정책을 정할 수 있습니다.</Notice>}
      <Table head={['창고', '공급처', '안전재고', '발주 수량', '권장', '']}>
        {warehouses.map((w) => {
          const p = policies?.find((x) => x.warehouseId === w.id)
          return (
            <tr key={w.id}>
              <td className="font-bold">{w.name}</td>
              <td>{p?.supplierName ?? <span className="text-slate-600">설정 안 함</span>}</td>
              <td className="text-right tabular-nums font-bold">{p ? `${fmtQty(p.safetyStock)} ${item.unit}` : '-'}</td>
              <td className="text-right tabular-nums font-bold">{p ? `${fmtQty(p.reorderQty)} ${item.unit}` : '-'}</td>
              <td>{p ? <SuggestCell itemId={item.id} warehouseId={w.id} supplierId={p.supplierId} unit={item.unit} /> : '-'}</td>
              <td>
                <Button variant="neutral" disabled={!suppliers?.length} onClick={() => setPol({
                  warehouse: w, supplierId: String(p?.supplierId ?? policies?.[0]?.supplierId ?? ''), // 다른 창고에서 쓰는 공급처, 없으면 직접 고르게
                  safetyStock: p ? String(p.safetyStock) : '', reorderQty: p ? String(p.reorderQty) : '',
                })}>{p ? '수정' : '설정'}</Button>
              </td>
            </tr>
          )
        })}
      </Table>

      {edit && (
        <FormSheet title="품목 수정" onClose={() => setEdit(undefined)} valid={!!(edit.name.trim() && edit.unit.trim() && editPack)}
          save={() => api.patch<Item>(`/items/${id}`, { ...edit, category: edit.category.trim(), barcode: edit.barcode.trim(), ...editPack }).then((r) => setData(r.data))}>
          <Field label="이름"><Input maxLength={100} value={edit.name} onChange={(e) => setEdit({ ...edit, name: e.target.value })} /></Field>
          <Field label="단위"><Input maxLength={20} value={edit.unit} onChange={(e) => setEdit({ ...edit, unit: e.target.value })} /></Field>
          <Field label="분류"><Input maxLength={50} value={edit.category} onChange={(e) => setEdit({ ...edit, category: e.target.value })} /></Field>
          <PackFields name={edit.packName} size={edit.packSize} unit={edit.unit} onChange={(p) => setEdit({ ...edit, ...p })} />
          <BarcodeField value={edit.barcode} onChange={(barcode) => setEdit({ ...edit, barcode })} />
          <LotToggle value={edit.lotTracked} onChange={(lotTracked) => setEdit({ ...edit, lotTracked })}
            hint="재고가 0일 때만 바꿀 수 있습니다(실재고·이동 대기·이동 중 모두 0)" />
          <ActiveToggle value={edit.active} onChange={(active) => setEdit({ ...edit, active })} />
        </FormSheet>
      )}
      {pol && (
        <FormSheet title={`${pol.warehouse.name} 안전재고`} onClose={() => setPol(undefined)} valid={safety != null && reorder != null && !!pol.supplierId}
          save={() => api.put(`/items/${id}/policies/${pol.warehouse.id}`, {
            supplierId: Number(pol.supplierId), safetyStock: safety, reorderQty: reorder,
          }).then(reloadPolicies)}>
          <Field label="공급처">
            <Select value={pol.supplierId} onChange={(e) => setPol({ ...pol, supplierId: e.target.value })}>
              <option value="">선택</option>
              {suppliers?.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
            </Select>
          </Field>
          <Field label={`안전재고 (${item.unit})`} hint="이보다 적으면 미달로 표시"><QtyInput value={pol.safetyStock} onChange={(e) => setPol({ ...pol, safetyStock: e.target.value })} /></Field>
          <Field label={`발주 수량 (${item.unit})`} hint={item.packSize == null ? '자동 발주 때 주문할 양' : `자동 발주 때 주문할 양(${item.packName} 단위로 올림)`}><QtyInput value={pol.reorderQty} onChange={(e) => setPol({ ...pol, reorderQty: e.target.value })} /></Field>
        </FormSheet>
      )}
    </div>
  )
}

/* ───────── 공급처 ───────── */

export function SuppliersPage() {
  const { data, error, loading, reload } = useApi<Supplier[]>('/suppliers')
  const [form, setForm] = useState<{ id?: number; name: string; leadTimeDays: string; contact: string; active: boolean }>()
  const lead = form ? Number(form.leadTimeDays) : NaN
  const leadOk = form != null && /^\d+$/.test(form.leadTimeDays) && lead <= 365

  return (
    <>
      <PageTitle actions={<Button onClick={() => setForm({ name: '', leadTimeDays: '1', contact: '', active: true })}>+ 공급처 추가</Button>}>공급처</PageTitle>
      {error && <Notice kind="error">{error}</Notice>}
      {loading && !data ? <Loading /> : !data?.length ? <Empty>공급처가 없습니다.</Empty> : (
        <Table head={['', '이름', '리드타임', '연락처', '상태']}>
          {data.map((s) => (
            <tr key={s.id}>
              <td><Button variant="neutral" onClick={() => setForm({ id: s.id, name: s.name, leadTimeDays: String(s.leadTimeDays), contact: s.contact ?? '', active: s.active })}>수정</Button></td>
              <td className="font-bold">{s.name}</td>
              <td>{s.leadTimeDays}일</td>
              <td>{s.contact ?? '-'}</td>
              <td><ActiveBadge active={s.active} /></td>
            </tr>
          ))}
        </Table>
      )}
      {form && (
        <FormSheet title={form.id ? '공급처 수정' : '공급처 추가'} onClose={() => setForm(undefined)} valid={!!form.name.trim() && leadOk}
          save={() => {
            const body = { name: form.name, leadTimeDays: lead, contact: form.contact.trim() || null }
            return (form.id ? api.patch(`/suppliers/${form.id}`, { ...body, contact: form.contact.trim(), active: form.active }) : api.post('/suppliers', body)).then(reload)
          }}>
          <Field label="이름"><Input required maxLength={50} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
          <Field label="리드타임 (일)" hint="주문 후 도착까지 걸리는 날. 도착 예정일 계산에 씁니다">
            <Input inputMode="numeric" value={form.leadTimeDays} onChange={(e) => setForm({ ...form, leadTimeDays: e.target.value })} />
          </Field>
          <Field label="연락처 (선택)"><Input maxLength={100} value={form.contact} onChange={(e) => setForm({ ...form, contact: e.target.value })} /></Field>
          {form.id && <ActiveToggle value={form.active} onChange={(active) => setForm({ ...form, active })} />}
        </FormSheet>
      )}
    </>
  )
}

/* ───────── 창고 ───────── */

const whType: Record<WarehouseType, string> = { STORE: '매장', WAREHOUSE: '보관 창고' }

export function WarehousesPage() {
  const { reloadWarehouses } = useSession()
  const { data, error, loading, reload } = useApi<Warehouse[]>('/warehouses')
  const [form, setForm] = useState<{ id?: number; name: string; type: WarehouseType; active: boolean; address: string }>()
  const after = () => { reload(); reloadWarehouses() }

  return (
    <>
      <PageTitle actions={<Button onClick={() => setForm({ name: '', type: 'STORE', active: true, address: '' })}>+ 창고 추가</Button>}>창고 · 매장</PageTitle>
      {error && <Notice kind="error">{error}</Notice>}
      {loading && !data ? <Loading /> : !data?.length ? (
        <Notice kind="warn">아직 창고가 없습니다. 물건을 두는 곳(매장, 창고)을 먼저 추가해 주세요.</Notice>
      ) : (
        <Table head={['', '이름', '종류', '주소', '상태']}>
          {data.map((w) => (
            <tr key={w.id}>
              <td><Button variant="neutral" onClick={() => setForm({ id: w.id, name: w.name, type: w.type, active: w.active, address: w.address ?? '' })}>수정</Button></td>
              <td className="font-bold">{w.name}</td>
              <td>{whType[w.type]}</td>
              <td>{w.address ?? '-'}</td>
              <td><ActiveBadge active={w.active} /></td>
            </tr>
          ))}
        </Table>
      )}
      {form && (
        <FormSheet title={form.id ? '창고 수정' : '창고 추가'} onClose={() => setForm(undefined)} valid={!!form.name.trim()}
          save={() => (form.id ? api.patch(`/warehouses/${form.id}`, form) : api.post('/warehouses', { name: form.name, type: form.type, address: form.address })).then(after)}>
          <Field label="이름"><Input required maxLength={50} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
          <Field label="종류">
            <Choice value={form.type} onChange={(type) => setForm({ ...form, type })} options={[['STORE', '매장'], ['WAREHOUSE', '보관 창고']]} />
          </Field>
          <Field label="주소 (선택)" hint="발주서의 납품 장소로 찍힙니다">
            <Input maxLength={200} value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} />
          </Field>
          {form.id && <ActiveToggle value={form.active} onChange={(active) => setForm({ ...form, active })} />}
        </FormSheet>
      )}
    </>
  )
}

/* ───────── 직원 (OWNER) ───────── */

export function MembersPage() {
  const { me } = useSession()
  const { data, error, loading, reload } = useApi<Member[]>('/members')
  const [adding, setAdding] = useState<{ name: string; email: string; password: string; role: Role }>()
  const [edit, setEdit] = useState<Member>()

  return (
    <>
      <PageTitle actions={<Button onClick={() => setAdding({ name: '', email: '', password: '', role: 'STAFF' })}>+ 직원 등록</Button>}>직원</PageTitle>
      <p className="mb-3 text-slate-800">직원: 출고·폐기·반품·입고·이동 / 매니저: + 발주·수불부·기준정보 / 사장: + 직원 관리</p>
      {error && <Notice kind="error">{error}</Notice>}
      {loading && !data ? <Loading /> : (
        <Table head={['', '이름', '이메일', '역할', '상태']}>
          {data?.map((m) => (
            <tr key={m.id}>
              <td>{m.id !== me?.id && m.role !== 'OWNER' && <Button variant="neutral" onClick={() => setEdit(m)}>수정</Button>}</td>
              <td className="font-bold">{m.name}</td>
              <td className="break-all">{m.email}</td>
              <td>{roleLabel[m.role]}</td>
              <td><ActiveBadge active={m.active} /></td>
            </tr>
          ))}
        </Table>
      )}
      {adding && (
        <FormSheet title="직원 등록" onClose={() => setAdding(undefined)} valid={!!(adding.name.trim() && adding.email.trim() && adding.password.length >= 8)}
          save={() => api.post('/members', adding).then(reload)}>
          <Field label="이름"><Input required maxLength={30} value={adding.name} onChange={(e) => setAdding({ ...adding, name: e.target.value })} /></Field>
          <Field label="이메일 (로그인 아이디)"><Input type="email" required value={adding.email} onChange={(e) => setAdding({ ...adding, email: e.target.value })} /></Field>
          <Field label="처음 비밀번호" hint="8~64자. 직원이 로그인 후 내 정보에서 바꿀 수 있습니다">
            <Input type="text" required minLength={8} maxLength={64} autoComplete="off" value={adding.password} onChange={(e) => setAdding({ ...adding, password: e.target.value })} />
          </Field>
          <Field label="역할">
            <Choice value={adding.role} onChange={(role) => setAdding({ ...adding, role })} options={[['STAFF', '직원'], ['MANAGER', '매니저']]} />
          </Field>
        </FormSheet>
      )}
      {edit && (
        <FormSheet title={`${edit.name} 수정`} onClose={() => setEdit(undefined)}
          save={() => api.patch(`/members/${edit.id}`, { role: edit.role, active: edit.active }).then(reload)}>
          <Field label="역할">
            <Choice value={edit.role} onChange={(role) => setEdit({ ...edit, role })} options={[['STAFF', '직원'], ['MANAGER', '매니저']]} />
          </Field>
          <ActiveToggle value={edit.active} onChange={(active) => setEdit({ ...edit, active })} />
          <p className="mb-4 text-slate-800">바꾸면 그 직원의 다음 요청부터 바로 적용됩니다.</p>
        </FormSheet>
      )}
    </>
  )
}

/** 바코드 입력: 직접 치거나(스캐너 포함) 카메라로 읽기. 비우면 바코드 없음. */
function BarcodeField({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  return (
    <Field label="바코드 (선택)" hint="스캐너로 찍거나 숫자를 입력하세요. 비우면 지웁니다.">
      <div className="flex gap-2">
        <Input maxLength={50} inputMode="numeric" value={value} className="min-w-0 flex-1"
          onKeyDown={(e) => e.key === 'Enter' && e.preventDefault()} onChange={(e) => onChange(e.target.value)} />
        <ScanButton onCode={onChange} />
      </div>
    </Field>
  )
}

/** 묶음 두 칸 → 요청 값. 둘 다 비면 빈 이름(수정에서는 지우기), 하나만 있거나 숫자가 아니면 null. */
function packInput(f: { packName: string; packSize: string }): { packName: string; packSize: number | null } | null {
  const packName = f.packName.trim()
  if (!packName && !f.packSize.trim()) return { packName: '', packSize: null }
  const packSize = parseQty(f.packSize)
  return packName && packSize != null ? { packName, packSize } : null
}

function PackFields({ name, size, unit, onChange }: {
  name: string; size: string; unit: string; onChange: (p: { packName?: string; packSize?: string }) => void
}) {
  return (
    <fieldset className="mb-4">
      <legend className="mb-1 font-bold">묶음 (선택)</legend>
      <div className="flex items-center gap-2 text-lg font-bold">
        1 <Input maxLength={20} placeholder="박스" aria-label="묶음 이름" className="min-w-0 flex-1" value={name} onChange={(e) => onChange({ packName: e.target.value })} />
        = <Input inputMode="decimal" placeholder="24" aria-label="묶음 하나의 수량" className="min-w-0 flex-1 text-right" value={size} onChange={(e) => onChange({ packSize: e.target.value })} />
        <span className="max-w-20 shrink-0 break-all">{unit.trim() || '단위'}</span>
      </div>
      {packInput({ packName: name, packSize: size })
        ? <p className="mt-1 text-sm text-slate-700">박스로 사서 낱개로 쓰는 품목이면 적어 주세요. 재고는 계속 {unit.trim() || '위 단위'}(으)로 셉니다</p>
        : <p className="mt-1 text-sm font-bold text-red-700">묶음 이름과 0보다 큰 수량(소수 3자리까지)을 함께 적어 주세요</p>}
    </fieldset>
  )
}

/** 정책 표의 권장 발주 수량(정책 공급처 리드타임 기준). 근거는 마우스를 올리면 보인다. */
function SuggestCell({ itemId, warehouseId, supplierId, unit }: { itemId: number; warehouseId: number; supplierId: number; unit: string }) {
  const { data } = useApi<ReorderSuggestion[]>('/purchase-orders/suggestions', { warehouseId, supplierId, itemIds: itemId })
  const s = data?.[0]
  if (!s) return <span className="text-slate-600">…</span>
  const text = suggestionText(s, unit)
  return s.suggestedQty == null
    ? <span className="text-slate-600" title={text}>기록 부족</span>
    : <span className="font-bold tabular-nums text-blue-900" title={text}>{packText(s.suggestedQty, unit, s)}</span>
}

/** 유통기한 관리 켜기. 켜면 입고·반품 때 날짜를 받고 출고는 빠른 날짜부터, 지난 재고는 출고되지 않는다. */
function LotToggle({ value, onChange, hint }: { value: boolean; onChange: (v: boolean) => void; hint?: string }) {
  return (
    <Field label="유통기한 관리" hint={hint ?? '켜면 입고·반품 때 날짜를 받고, 출고는 날짜 빠른 것부터 나갑니다. 날짜 지난 재고는 출고되지 않습니다'}>
      <label className="flex min-h-12 items-center gap-2 font-bold">
        <input type="checkbox" className="size-6" checked={value} onChange={(e) => onChange(e.target.checked)} />
        유통기한 관리함
      </label>
    </Field>
  )
}
