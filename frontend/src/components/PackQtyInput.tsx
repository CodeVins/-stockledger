import { useRef, useState, type KeyboardEvent } from 'react'
import { fmtQty, joinPack, parseQty, splitPack } from '../lib/format'
import type { Pack } from '../lib/types'
import { QtyInput } from './ui'

const toCells = (value: string, size: number | null): [string, string] => {
  const n = parseQty(value, true)
  if (n == null || size == null) return ['', '']
  const { packs, rest } = splitPack(n, size)
  return [String(packs), String(rest)]
}

const blurOnEnter = (e: KeyboardEvent<HTMLInputElement>) => {
  if (e.key === 'Enter') e.currentTarget.blur()
}

/**
 * 낱개 수량 입력. 묶음이 있는 품목은 [3] 박스 + [5] 개 두 칸, 없으면 지금까지의 한 칸.
 * value·onChange는 언제나 낱개 합계 글자라 부르는 쪽 검사(parseQty)는 그대로 쓴다(잘못된 칸이 있으면 'NaN').
 * 묶음 칸 Enter는 낱개 칸으로, 낱개 칸 Enter는 입력 끝.
 * onBlur는 두 칸을 모두 벗어났을 때만 부른다(실사가 묶음만 저장되지 않게).
 */
export function PackQtyInput({ value, onChange, unit, pack, label, placeholder, onBlur }: {
  value: string; onChange: (v: string) => void; unit: string; pack: Pack; label: string
  placeholder?: string; onBlur?: () => void
}) {
  const size = pack.packSize
  const restRef = useRef<HTMLInputElement>(null)
  const [cells, setCells] = useState(() => toCells(value, size))
  // 내가 내보낸 값이 그대로 돌아오면 칸을 건드리지 않는다: "0 + 30"이 저장 뒤 "1 + 6"으로 바뀌면 센 대로가 아니다
  const [synced, setSynced] = useState({ value, size })
  if (synced.value !== value || synced.size !== size) {
    setSynced({ value, size })
    setCells(toCells(value, size))
  }

  if (size == null) {
    return <QtyInput value={value} placeholder={placeholder} aria-label={label} onBlur={onBlur}
      onChange={(e) => onChange(e.target.value)} onKeyDown={blurOnEnter} />
  }

  const change = (next: [string, string]) => {
    const v = joinPack(next[0], next[1], size)
    setCells(next)
    setSynced({ value: v, size })
    onChange(v)
  }
  const total = parseQty(value, true)
  const unitCls = 'max-w-20 shrink-0 font-bold break-all'
  return (
    <div className="min-w-0 flex-1" onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget)) onBlur?.() }}>
      <div className="flex items-center gap-2">
        <QtyInput value={cells[0]} placeholder="0" aria-label={`${label} ${pack.packName}`} className="min-w-0 flex-1"
          inputMode="numeric" onChange={(e) => change([e.target.value, cells[1]])}
          onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); restRef.current?.select() } }} />
        <span className={unitCls}>{pack.packName}</span>
        <span className="font-bold" aria-hidden>+</span>
        <QtyInput ref={restRef} value={cells[1]} placeholder="0" aria-label={`${label} ${unit}`} className="min-w-0 flex-1"
          onChange={(e) => change([cells[0], e.target.value])} onKeyDown={blurOnEnter} />
        <span className={unitCls}>{unit}</span>
      </div>
      {total != null && <p className="mt-1 text-right text-slate-800">= <b className="tabular-nums">{fmtQty(total)}{unit}</b></p>}
    </div>
  )
}
