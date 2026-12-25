import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useSession } from '../../auth/Session'
import { Badge, Button, Card, Field, Notice, PageTitle, Select, Table, cx } from '../../components/ui'
import { api, errorMessage, keyFor } from '../../lib/api'
import { fmtQty } from '../../lib/format'

type Status = 'NEW' | 'EXISTS' | 'ERROR'
interface ImportRow {
  line: number; sku: string; name: string; unit: string; category: string | null; barcode: string | null
  opening: number | null; expiresOn: string | null; status: Status; errors: string[]
}
interface ImportPreview { newCount: number; existsCount: number; errorCount: number; rows: ImportRow[] }

const TEMPLATE = 'SKU,이름,단위,분류,바코드,초기재고,유통기한\r\nBEAN-A,원두 A,kg,재료,8801234567890,10,\r\nMILK-1,우유 1L,팩,유제품,,12,2027-01-10\r\nCUP-12,컵 12oz,개,포장재,,,\r\n'

/** 양식 내려받기: 엑셀에서 한글이 깨지지 않게 UTF-8 BOM. */
function downloadTemplate() {
  const url = URL.createObjectURL(new Blob(['﻿' + TEMPLATE], { type: 'text/csv;charset=utf-8' }))
  const a = Object.assign(document.createElement('a'), { href: url, download: '품목_양식.csv' })
  a.click()
  URL.revokeObjectURL(url)
}

export default function ImportPage() {
  const { warehouses, current } = useSession()
  const [file, setFile] = useState<File>()
  const [warehouseId, setWarehouseId] = useState(current ? String(current.id) : '')
  const [preview, setPreview] = useState<ImportPreview>()
  const [done, setDone] = useState<ImportPreview>()
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState<string>()
  const last = useRef<{ body: string; key: string } | null>(null)

  function form() {
    const f = new FormData()
    f.append('file', file!)
    if (warehouseId) f.append('warehouseId', warehouseId)
    return f
  }

  async function check(f = file, wh = warehouseId) {
    if (!f) return
    setBusy(true)
    setErr(undefined)
    setPreview(undefined)
    try {
      const body = new FormData()
      body.append('file', f)
      if (wh) body.append('warehouseId', wh)
      setPreview(await api.post<ImportPreview>('/items/import/preview', body).then((r) => r.data))
    } catch (e) {
      setErr(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  async function register() {
    if (!file || !preview) return
    setBusy(true)
    setErr(undefined)
    // 같은 파일·창고로 다시 누르면 같은 키(서버에서 한 번만 등록)
    const key = keyFor(last, '/items/import', [file.name, file.size, file.lastModified, warehouseId])
    try {
      setDone(await api.post<ImportPreview>('/items/import', form(), { headers: { 'Idempotency-Key': key } }).then((r) => r.data))
      last.current = null
    } catch (e) {
      const p = (e as { response?: { data?: { preview?: ImportPreview } } }).response?.data?.preview
      if (p) setPreview(p)
      setErr(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  if (done) {
    return (
      <>
        <PageTitle>CSV로 품목 등록</PageTitle>
        <Notice kind="success">품목 {done.newCount}개를 등록했습니다.{done.existsCount > 0 && ` 이미 있던 ${done.existsCount}개는 건너뛰었습니다.`}</Notice>
        <div className="flex flex-wrap gap-2">
          <Link to="/items"><Button>품목 목록으로</Button></Link>
          <Button variant="neutral" onClick={() => { setDone(undefined); setPreview(undefined); setFile(undefined) }}>다른 파일 올리기</Button>
        </div>
      </>
    )
  }

  const hasOpening = preview?.rows.some((r) => r.status === 'NEW' && r.opening != null)
  return (
    <>
      <PageTitle actions={<Button variant="neutral" onClick={downloadTemplate}>양식 내려받기</Button>}>CSV로 품목 등록</PageTitle>
      <Card className="mb-4">
        <p className="mb-3 text-slate-800">
          엑셀에서 <b>SKU·이름·단위</b>(필수), 분류·바코드·초기재고·유통기한(선택) 열을 채우고 <b>CSV</b>로 저장해 올리세요.
          이미 있는 SKU는 건너뜁니다. 오류가 한 줄이라도 있으면 등록되지 않습니다.
          <b>유통기한</b>을 넣으면 유통기한 관리 품목으로 등록됩니다.
        </p>
        <div className="grid gap-x-4 md:grid-cols-2">
          <Field label="CSV 파일">
            <input type="file" accept=".csv,text/csv" aria-label="CSV 파일"
              className="block min-h-12 w-full rounded-lg border-2 border-slate-400 bg-white p-2 file:mr-3 file:rounded-md file:border-0 file:bg-slate-200 file:px-3 file:py-2 file:font-bold"
              onChange={(e) => { const f = e.target.files?.[0]; setFile(f); void check(f) }} />
          </Field>
          <Field label="초기재고를 넣을 창고" hint="초기재고 칸이 있을 때만 씁니다">
            <Select value={warehouseId} onChange={(e) => { setWarehouseId(e.target.value); void check(file, e.target.value) }}>
              <option value="">선택 안 함</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
            </Select>
          </Field>
        </div>
      </Card>

      {err && <Notice kind="error">{err}</Notice>}
      {busy && !preview && <p className="text-slate-700">확인 중…</p>}
      {preview && (
        <>
          <div className="mb-3 flex flex-wrap items-center gap-2 text-lg">
            <Badge tone="ok">새로 등록 {preview.newCount}</Badge>
            <Badge tone="muted">이미 있음 {preview.existsCount}</Badge>
            <Badge tone={preview.errorCount ? 'danger' : 'muted'}>오류 {preview.errorCount}</Badge>
          </div>
          <Table head={['줄', '상태', 'SKU', '이름', '단위', '분류', '바코드', '초기재고', '유통기한', '오류']}>
            {preview.rows.map((r) => (
              <tr key={r.line} className={cx(r.status === 'ERROR' && 'bg-red-50')}>
                <td className="tabular-nums">{r.line}</td>
                <td>{r.status === 'NEW' ? <Badge tone="ok">새로</Badge> : r.status === 'EXISTS' ? <Badge tone="muted">이미 있음</Badge> : <Badge tone="danger">오류</Badge>}</td>
                <td>{r.sku || '-'}</td>
                <td className="font-bold">{r.name || '-'}</td>
                <td>{r.unit || '-'}</td>
                <td>{r.category ?? '-'}</td>
                <td>{r.barcode ?? '-'}</td>
                <td className="text-right tabular-nums">{r.opening == null ? '-' : r.status === 'EXISTS' ? <span className="text-slate-600">{fmtQty(r.opening)} (무시)</span> : fmtQty(r.opening)}</td>
                <td className="tabular-nums">{r.expiresOn ?? '-'}</td>
                <td className="font-bold text-red-800">{r.errors.join(' ')}</td>
              </tr>
            ))}
          </Table>
          <div className="sticky bottom-20 mt-4 md:static">
            <Button size="lg" variant="success" className="w-full md:w-auto" onClick={register}
              disabled={busy || preview.errorCount > 0 || preview.newCount === 0}>
              {preview.errorCount > 0 ? '오류를 고친 뒤 다시 올려 주세요'
                : `품목 ${preview.newCount}개 등록${hasOpening ? ' (초기재고 포함)' : ''}`}
            </Button>
          </div>
        </>
      )}
    </>
  )
}
