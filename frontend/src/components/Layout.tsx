import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { useSession } from '../auth/Session'
import { roleLabel } from '../lib/format'
import { cx } from './ui'

type Access = 'all' | 'manager' | 'owner'
export const MENU: { to: string; label: string; access: Access; group?: string }[] = [
  { to: '/', label: '홈', access: 'all' },
  { to: '/stocks', label: '현재고', access: 'all' },
  { to: '/receiving', label: '입고 받기', access: 'all' },
  { to: '/transfers', label: '재고 이동', access: 'all' },
  { to: '/counts', label: '재고 실사', access: 'all' },
  { to: '/activity', label: '처리 내역', access: 'manager' },
  { to: '/purchase-orders', label: '발주', access: 'manager' },
  { to: '/reports/monthly', label: '수불부', access: 'manager' },
  { to: '/items', label: '품목', access: 'manager', group: '기준정보' },
  { to: '/suppliers', label: '공급처', access: 'manager', group: '기준정보' },
  { to: '/warehouses', label: '창고', access: 'manager', group: '기준정보' },
  { to: '/members', label: '직원', access: 'owner', group: '기준정보' },
  { to: '/me', label: '내 정보', access: 'all' },
]

export function useMenu() {
  const { isManager, isOwner } = useSession()
  return MENU.filter((m) => m.access === 'all' || (m.access === 'manager' && isManager) || (m.access === 'owner' && isOwner))
}

export function WarehouseSelect({ className }: { className?: string }) {
  const { warehouses, current, setCurrent } = useSession()
  if (warehouses.length === 0) return null
  return (
    <label className={cx('flex items-center gap-2', className)}>
      <span className="text-sm font-bold whitespace-nowrap">작업 창고</span>
      <select value={current?.id} onChange={(e) => setCurrent(Number(e.target.value))}
        className="min-h-11 rounded-lg border-2 border-white/60 bg-slate-800 px-2 font-bold text-white">
        {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
      </select>
    </label>
  )
}

const tabs = [
  { to: '/', label: '홈', icon: '⌂' },
  { to: '/stocks', label: '재고', icon: '▤' },
  { to: '/transfers', label: '이동', icon: '⇄' },
  { to: '/menu', label: '메뉴', icon: '☰' },
]

export default function Layout() {
  const { me } = useSession()
  const menu = useMenu()
  const { pathname } = useLocation()

  return (
    <div className="min-h-screen md:flex">
      {/* PC: 왼쪽 메뉴 */}
      <aside className="hidden w-56 shrink-0 bg-slate-900 text-white md:flex md:flex-col">
        <div className="border-b border-slate-700 p-4">
          <div className="text-xl font-extrabold">재고노트</div>
          <div className="mt-1 text-sm text-slate-300">{me?.storeName}</div>
        </div>
        <nav className="flex-1 p-2">
          {menu.map((m, i) => (
            <div key={m.to}>
              {m.group && menu[i - 1]?.group !== m.group && (
                <div className="mt-4 mb-1 px-3 text-sm font-bold text-slate-400">{m.group}</div>
              )}
              <NavLink to={m.to} end={m.to === '/'}
                className={({ isActive }) => cx('block rounded-lg px-3 py-2.5 font-bold',
                  isActive ? 'bg-blue-700 text-white' : 'text-slate-100 hover:bg-slate-800')}>
                {m.label}
              </NavLink>
            </div>
          ))}
        </nav>
        <div className="border-t border-slate-700 p-4 text-sm">
          {me?.name} · {me && roleLabel[me.role]}
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex items-center justify-between gap-2 bg-slate-900 px-3 py-2 text-white md:px-6">
          <span className="text-lg font-extrabold md:hidden">재고노트</span>
          <WarehouseSelect className="md:ml-0" />
          <span className="hidden text-sm font-bold sm:inline">{me?.name} · {me && roleLabel[me.role]}</span>
        </header>

        <main className="mx-auto w-full max-w-6xl flex-1 p-3 pb-28 md:p-6">
          <Outlet />
        </main>

        {/* 휴대폰: 아래 탭 */}
        <nav className="fixed inset-x-0 bottom-0 z-20 grid grid-cols-4 border-t-2 border-slate-300 bg-white md:hidden">
          {tabs.map((t) => {
            const active = t.to === '/' ? pathname === '/' : pathname.startsWith(t.to)
            return (
              <NavLink key={t.to} to={t.to}
                className={cx('flex min-h-16 flex-col items-center justify-center font-bold',
                  active ? 'bg-blue-50 text-blue-800' : 'text-slate-800')}>
                <span aria-hidden className="text-xl leading-none">{t.icon}</span>
                <span className="text-sm">{t.label}</span>
              </NavLink>
            )
          })}
        </nav>
      </div>
    </div>
  )
}
