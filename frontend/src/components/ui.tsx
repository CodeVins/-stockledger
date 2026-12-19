import type { ButtonHTMLAttributes, ComponentProps, InputHTMLAttributes, ReactNode, SelectHTMLAttributes } from 'react'
import { fmtQty, fmtSigned, type Tone } from '../lib/format'

const cx = (...c: (string | false | null | undefined)[]) => c.filter(Boolean).join(' ')

type Variant = 'primary' | 'danger' | 'success' | 'neutral' | 'ghost'
const variants: Record<Variant, string> = {
  primary: 'bg-blue-700 text-white hover:bg-blue-800 border-blue-800',
  danger: 'bg-red-700 text-white hover:bg-red-800 border-red-800',
  success: 'bg-green-700 text-white hover:bg-green-800 border-green-800',
  neutral: 'bg-white text-slate-900 hover:bg-slate-50 border-slate-400',
  ghost: 'bg-transparent text-blue-800 hover:bg-blue-50 border-transparent underline-offset-2 hover:underline',
}

export function Button({
  variant = 'primary', size = 'md', className, children, ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; size?: 'md' | 'lg' }) {
  return (
    <button
      type="button"
      {...rest}
      className={cx(
        'inline-flex items-center justify-center gap-2 rounded-lg border-2 font-bold whitespace-nowrap transition-colors',
        'disabled:cursor-not-allowed disabled:opacity-50',
        size === 'lg' ? 'min-h-16 px-5 text-lg' : 'min-h-12 px-4',
        variants[variant],
        className,
      )}
    >
      {children}
    </button>
  )
}

const tones: Record<Tone, string> = {
  danger: 'bg-red-700 text-white',
  warn: 'bg-amber-300 text-slate-900',
  info: 'bg-blue-700 text-white',
  ok: 'bg-green-700 text-white',
  muted: 'bg-slate-500 text-white',
}

/** 상태 표시. 색과 글자를 항상 함께 쓴다. */
export function Badge({ tone, children }: { tone: Tone; children: ReactNode }) {
  return (
    <span className={cx('inline-block rounded-md px-2 py-0.5 text-sm font-bold whitespace-nowrap', tones[tone])}>
      {children}
    </span>
  )
}

/** 수량: 굵게, 고정폭 숫자, 단위. signed면 +는 초록, −는 빨강. */
export function Qty({ value, unit, signed, className }: {
  value: number | null | undefined; unit?: string; signed?: boolean; className?: string
}) {
  const color = signed && value != null ? (value > 0 ? 'text-green-800' : value < 0 ? 'text-red-700' : '') : ''
  return (
    <span className={cx('font-bold tabular-nums whitespace-nowrap', color, className)}>
      {signed && value != null ? fmtSigned(value) : fmtQty(value)}
      {unit && <span className="ml-0.5 text-[0.85em] font-semibold">{unit}</span>}
    </span>
  )
}

export function Card({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cx('rounded-xl border border-slate-300 bg-white p-4 shadow-sm', className)}>{children}</div>
}

export function PageTitle({ children, actions }: { children: ReactNode; actions?: ReactNode }) {
  return (
    <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
      <h1 className="text-2xl font-extrabold">{children}</h1>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  )
}

/** 결과·오류 알림. 크게, 화면 위쪽에. */
export function Notice({ kind, children, onClose }: { kind: 'error' | 'success' | 'warn'; children: ReactNode; onClose?: () => void }) {
  const style = {
    error: 'border-red-700 bg-red-50 text-red-900',
    success: 'border-green-700 bg-green-50 text-green-900',
    warn: 'border-amber-500 bg-amber-50 text-amber-950',
  }[kind]
  return (
    <div role={kind === 'error' ? 'alert' : 'status'} className={cx('mb-4 flex items-start gap-3 rounded-lg border-l-8 p-4 text-lg font-bold', style)}>
      <div className="flex-1">{children}</div>
      {onClose && (
        <button type="button" onClick={onClose} className="min-h-10 px-2 text-base underline" aria-label="알림 닫기">
          닫기
        </button>
      )}
    </div>
  )
}

export function Field({ label, hint, children }: { label: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <label className="mb-4 block">
      <span className="mb-1 block font-bold">{label}</span>
      {children}
      {hint && <span className="mt-1 block text-sm text-slate-700">{hint}</span>}
    </label>
  )
}

const inputCls =
  'w-full min-h-12 rounded-lg border-2 border-slate-400 bg-white px-3 text-lg focus:border-blue-700 disabled:bg-slate-100'

export function Input(props: InputHTMLAttributes<HTMLInputElement>) {
  return <input {...props} className={cx(inputCls, props.className)} />
}

/** 수량 입력: 휴대폰 숫자 키패드, 크게. */
export function QtyInput(props: ComponentProps<'input'>) {
  return (
    <input inputMode="decimal" autoComplete="off" {...props}
      className={cx(inputCls, 'text-right text-2xl font-bold tabular-nums', props.className)} />
  )
}

export function Select({ children, ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <select {...props} className={cx(inputCls, props.className)}>
      {children}
    </select>
  )
}

/** 큰 선택 버튼 묶음(판매/사용, 폐기 사유 등). */
export function Choice<T extends string>({ value, options, onChange }: {
  value: T; options: [T, string][]; onChange: (v: T) => void
}) {
  return (
    <div className="grid grid-flow-col auto-cols-fr gap-2" role="radiogroup">
      {options.map(([v, label]) => (
        <button key={v} type="button" role="radio" aria-checked={value === v} onClick={() => onChange(v)}
          className={cx('min-h-12 rounded-lg border-2 px-2 font-bold',
            value === v ? 'border-blue-800 bg-blue-700 text-white' : 'border-slate-400 bg-white text-slate-900')}>
          {value === v && '✓ '}{label}
        </button>
      ))}
    </div>
  )
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="rounded-lg border-2 border-dashed border-slate-300 p-6 text-center text-slate-700">{children}</p>
}

export function Loading() {
  return <p className="p-6 text-center font-bold text-slate-700">불러오는 중…</p>
}

/** 표: PC용. 머리줄 고정, 줄 구분 뚜렷하게. */
export function Table({ head, children }: { head: ReactNode[]; children: ReactNode }) {
  return (
    <div className="overflow-x-auto rounded-xl border border-slate-300 bg-white">
      <table className="w-full border-collapse text-left">
        <thead className="bg-slate-800 text-white">
          <tr>{head.map((h, i) => <th key={i} className="px-3 py-2 font-bold whitespace-nowrap">{h}</th>)}</tr>
        </thead>
        <tbody className="[&>tr]:border-t [&>tr]:border-slate-200 [&>tr:nth-child(even)]:bg-slate-50 [&_td]:px-3 [&_td]:py-2 [&_td]:whitespace-nowrap">
          {children}
        </tbody>
      </table>
    </div>
  )
}

/** 탭 모양 필터(상태 등). */
export function Tabs<T extends string>({ value, options, onChange }: {
  value: T; options: [T, string][]; onChange: (v: T) => void
}) {
  return (
    <div className="mb-4 flex gap-1 overflow-x-auto border-b-2 border-slate-300" role="tablist">
      {options.map(([v, label]) => (
        <button key={v} type="button" role="tab" aria-selected={value === v} onClick={() => onChange(v)}
          className={cx('-mb-0.5 min-h-12 border-b-4 px-4 font-bold whitespace-nowrap',
            value === v ? 'border-blue-700 text-blue-800' : 'border-transparent text-slate-700')}>
          {label}
        </button>
      ))}
    </div>
  )
}

export { cx }
