import { useState } from 'react'
import { useSession } from '../auth/Session'
import { Button, Card, Empty, Field, Input, Loading, Notice, PageTitle, Select } from '../components/ui'
import { api, errorMessage, useApi } from '../lib/api'
import { fmtQty, lastMonth } from '../lib/format'
import type { MonthlyStockRow } from '../lib/types'

const COLS: [keyof MonthlyStockRow, string, 'in' | 'out' | 'base'][] = [
  ['opening', '기초', 'base'], ['receipt', '입고', 'in'], ['returnIn', '고객반품', 'in'], ['transferIn', '이동입고', 'in'],
  ['issue', '출고', 'out'], ['returnOut', '공급처반품', 'out'], ['disposal', '폐기', 'out'], ['transferOut', '이동출고', 'out'],
  ['adjustment', '조정', 'base'], ['closing', '기말', 'base'], ['inTransit', '기말 이동중', 'base'],
]

export default function ReportPage() {
  const { warehouses } = useSession()
  const [month, setMonth] = useState(lastMonth)
  const [warehouseId, setWarehouseId] = useState('')
  const { data, loading, error } = useApi<MonthlyStockRow[]>(month ? '/reports/monthly-stock' : null, { month, warehouseId })
  const [dlError, setDlError] = useState<string>()
  const [busy, setBusy] = useState(false)

  // 인증 헤더가 필요해 링크 대신 받아서 저장한다. 오류(JSON)면 파일 대신 메시지.
  const download = async () => {
    setBusy(true)
    setDlError(undefined)
    try {
      const r = await api.get<Blob>('/reports/monthly-stock.csv', {
        params: { month, warehouseId: warehouseId || undefined }, responseType: 'blob',
      })
      const url = URL.createObjectURL(r.data)
      const a = Object.assign(document.createElement('a'), { href: url, download: `수불부_${month}.csv` })
      a.click()
      URL.revokeObjectURL(url)
    } catch (e) {
      const blob = (e as { response?: { data?: Blob } }).response?.data
      const text = blob instanceof Blob ? await blob.text().catch(() => '') : ''
      setDlError(text ? (JSON.parse(text) as { message?: string }).message ?? errorMessage(e) : errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageTitle actions={<Button variant="neutral" onClick={download} disabled={busy || !month}>CSV 내려받기</Button>}>월별 수불부</PageTitle>
      <Card className="mb-4 grid gap-x-4 sm:grid-cols-2">
        <Field label="월"><Input type="month" value={month} onChange={(e) => setMonth(e.target.value)} /></Field>
        <Field label="창고">
          <Select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">전체 창고</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </Select>
        </Field>
      </Card>
      {dlError && <Notice kind="error" onClose={() => setDlError(undefined)}>{dlError}</Notice>}
      {error && <Notice kind="error">{error}</Notice>}
      <p className="mb-2 text-slate-800">
        나가는 열(출고·공급처반품·폐기·이동출고)은 양수로 표시합니다. 기말 = 기초 + 들어온 것 − 나간 것 + 조정.
      </p>
      {loading ? <Loading /> : !data ? null : data.length === 0 ? <Empty>이 달에는 기록이 없습니다.</Empty> : (
        <div className="max-h-[70vh] overflow-auto rounded-xl border border-slate-300 bg-white">
          <table className="w-full border-collapse text-right tabular-nums">
            <thead className="sticky top-0 z-10 bg-slate-800 text-white">
              <tr>
                <th className="sticky left-0 bg-slate-800 px-3 py-2 text-left">품목</th>
                <th className="px-3 py-2 text-left">창고</th>
                {COLS.map(([, label]) => <th key={label} className="px-3 py-2 whitespace-nowrap">{label}</th>)}
              </tr>
            </thead>
            <tbody>
              {data.map((r) => (
                <tr key={`${r.itemId}-${r.warehouseId}`} className="border-t border-slate-200 even:bg-slate-50">
                  <td className="sticky left-0 bg-white px-3 py-2 text-left whitespace-nowrap">
                    <b>{r.itemName}</b> <span className="text-sm text-slate-700">{r.unit}</span>
                  </td>
                  <td className="px-3 py-2 text-left whitespace-nowrap">{r.warehouseName}</td>
                  {COLS.map(([k, label, kind]) => {
                    const v = r[k] as number
                    const color = v === 0 ? 'text-slate-500' : kind === 'in' ? 'text-green-800' : kind === 'out' ? 'text-red-700' : ''
                    return (
                      <td key={label} className={`px-3 py-2 ${k === 'closing' ? 'bg-blue-50 text-lg font-extrabold' : 'font-semibold'} ${color}`}>
                        {fmtQty(v)}
                      </td>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
