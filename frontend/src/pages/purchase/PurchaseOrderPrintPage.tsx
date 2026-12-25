import { Link, useParams } from 'react-router-dom'
import { Button, Loading, Notice } from '../../components/ui'
import { useApi } from '../../lib/api'
import { canPrintPo, fmtQty, fmtWon, poAmounts, splitPack } from '../../lib/format'
import type { PoDetail, StoreInfo } from '../../lib/types'

/** KST yyyy-MM-dd */
const kstDate = (iso: string | null) => (iso ? new Date(iso).toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' }) : '-')

/**
 * 공급처에 보내는 A4 발주서. 메뉴 없이 종이 모양만 그리고, 위쪽 막대(인쇄 때 숨김)에서 인쇄한다.
 * 금액: 단가 있는 줄만, 합계는 모든 줄에 단가가 있을 때만. 묶음 줄은 묶음 수·묶음 단가로 찍고 낱개 합계를 덧붙인다.
 */
export default function PurchaseOrderPrintPage() {
  const id = Number(useParams().id)
  const po = useApi<PoDetail>(`/purchase-orders/${id}`)
  const store = useApi<StoreInfo>('/store')
  const error = po.error ?? store.error
  if (error) return <div className="p-4"><Notice kind="error">{error}</Notice></div>
  if (!po.data || !store.data) return <Loading />

  const p = po.data
  const s = store.data
  // 주소로 직접 들어오거나 열어 둔 사이 취소돼도 작성 중·취소 발주서는 주문서로 그리지 않는다
  if (!canPrintPo(p.status)) {
    return (
      <div className="mx-auto max-w-xl p-4">
        <Notice kind="warn">작성 중이거나 취소된 발주서는 인쇄할 수 없습니다. 확정(주문)한 뒤 인쇄해 주세요.</Notice>
        <Link to={`/purchase-orders/${p.id}`} className="font-bold text-blue-800 underline">발주서로 돌아가기</Link>
      </div>
    )
  }
  const { amounts, total } = poAmounts(p.lines)
  const profileEmpty = !s.representative && !s.businessNo && !s.address && !s.phone

  return (
    <div className="min-h-screen bg-slate-100 print:bg-white">
      <div className="sticky top-0 z-10 border-b-2 border-slate-300 bg-white p-3 print:hidden">
        <div className="mx-auto flex max-w-[210mm] flex-wrap items-center gap-2">
          <Button size="lg" onClick={() => window.print()}>인쇄 / PDF로 저장</Button>
          <Link to={`/purchase-orders/${p.id}`}><Button size="lg" variant="neutral">돌아가기</Button></Link>
          <span className="text-slate-700">인쇄 창에서 "머리글과 바닥글"을 끄면 깔끔하게 나옵니다</span>
        </div>
        {profileEmpty && (
          <div className="mx-auto mt-2 max-w-[210mm]">
            <Notice kind="warn">
              매장 정보(대표자·사업자번호·주소·전화)가 비어 있습니다. <Link to="/me" className="underline">내 정보에서 입력하기</Link>
            </Notice>
          </div>
        )}
      </div>

      <article className="mx-auto my-4 max-w-[210mm] bg-white p-[15mm] text-[11pt] leading-snug text-black shadow print:my-0 print:p-0 print:shadow-none">
        <h1 className="mb-6 text-center text-[22pt] font-extrabold tracking-[0.5em]">발주서</h1>
        <div className="mb-4 flex justify-between">
          <span>발주번호 <b>#{p.id}</b></span>
          <span>발주일 <b>{kstDate(p.orderedAt)}</b></span>
        </div>

        <div className="mb-4 grid grid-cols-2 gap-4">
          <section className="border-2 border-black p-3">
            <h2 className="mb-2 border-b border-black pb-1 font-bold">받는 곳 (공급처)</h2>
            <p className="text-[13pt] font-bold">{p.supplierName} 귀하</p>
            {p.supplierContact && <p>{p.supplierContact}</p>}
          </section>
          <section className="border-2 border-black p-3">
            <h2 className="mb-2 border-b border-black pb-1 font-bold">보내는 곳 (발주처)</h2>
            <p className="text-[13pt] font-bold">{s.name}{s.representative && <span className="ml-2 text-[11pt] font-normal">대표 {s.representative}</span>}</p>
            {s.businessNo && <p>사업자등록번호 {s.businessNo}</p>}
            {s.address && <p>{s.address}</p>}
            {s.phone && <p>전화 {s.phone}</p>}
          </section>
        </div>

        <dl className="mb-4 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
          <dt className="font-bold">납품 장소</dt><dd>{p.warehouseName}{p.warehouseAddress && ` (${p.warehouseAddress})`}</dd>
          <dt className="font-bold">납품 요청일</dt><dd>{p.expectedAt ?? '-'}</dd>
        </dl>

        <table className="w-full border-collapse text-[10.5pt]">
          <thead>
            <tr className="bg-slate-100 print:bg-transparent">
              {['번호', '품목', 'SKU', '수량', '단위', '단가', '금액'].map((h) => (
                <th key={h} className="border border-black px-2 py-1 text-center">{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {p.lines.map((l, i) => (
              <tr key={l.lineId}>
                <td className="border border-black px-2 py-1 text-center">{i + 1}</td>
                <td className="border border-black px-2 py-1">
                  {l.itemName}
                  {l.packSize != null && <div className="text-[9pt]">1{l.packName} = {fmtQty(l.packSize)}{l.unit} · 총 {fmtQty(l.orderedQty)}{l.unit}</div>}
                </td>
                <td className="border border-black px-2 py-1">{l.sku}</td>
                <td className="border border-black px-2 py-1 text-right tabular-nums">{fmtQty(l.packSize == null ? l.orderedQty : splitPack(l.orderedQty, l.packSize).packs)}</td>
                <td className="border border-black px-2 py-1 text-center">{l.packName ?? l.unit}</td>
                <td className="border border-black px-2 py-1 text-right tabular-nums">{l.unitPrice == null ? '' : fmtQty(l.unitPrice)}</td>
                <td className="border border-black px-2 py-1 text-right tabular-nums">{amounts[i] == null ? '' : fmtWon(amounts[i] as number)}</td>
              </tr>
            ))}
            {/* 합계는 tbody 마지막 줄: tfoot이면 브라우저가 쪽마다 반복해 쪽 소계로 오해된다 */}
            <tr>
              <td colSpan={6} className="border border-black px-2 py-1 text-right font-bold">합계</td>
              <td className="border border-black px-2 py-1 text-right font-bold tabular-nums">
                {total == null ? '단가 미정 품목 있음' : `${fmtWon(total)}원`}
              </td>
            </tr>
          </tbody>
        </table>

        {p.memo && <p className="mt-4"><b>메모</b> {p.memo}</p>}
      </article>
    </div>
  )
}
