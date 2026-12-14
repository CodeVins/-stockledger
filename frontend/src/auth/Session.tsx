import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { api, getToken, setToken } from '../lib/api'
import type { Me, Warehouse } from '../lib/types'

interface SessionValue {
  me?: Me
  isManager: boolean // OWNER 또는 MANAGER
  isOwner: boolean
  warehouses: Warehouse[] // 활성 창고만
  current?: Warehouse // 지금 일하는 창고(휴대폰 위쪽에서 고름)
  setCurrent: (id: number) => void
  reloadWarehouses: () => void
  login: (email: string, password: string) => Promise<void>
  logout: () => void
}

const Ctx = createContext<SessionValue | null>(null)
const WH = 'warehouseId'

export function SessionProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me>()
  const [ready, setReady] = useState(!getToken())
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [currentId, setCurrentId] = useState(() => Number(localStorage.getItem(WH)) || undefined)

  const loadMe = useCallback(async () => {
    const [m, w] = await Promise.all([
      api.get<Me>('/members/me'),
      api.get<Warehouse[]>('/warehouses', { params: { active: true } }),
    ])
    setMe(m.data)
    setWarehouses(w.data)
  }, [])

  useEffect(() => {
    if (getToken()) loadMe().catch(() => setToken(null)).finally(() => setReady(true))
  }, [loadMe])

  const login = async (email: string, password: string) => {
    const r = await api.post<{ accessToken: string }>('/auth/login', { email, password })
    setToken(r.data.accessToken)
    await loadMe()
  }

  const logout = () => {
    setToken(null)
    setMe(undefined)
    window.location.assign('/login')
  }

  const setCurrent = (id: number) => {
    localStorage.setItem(WH, String(id))
    setCurrentId(id)
  }

  const reloadWarehouses = () => {
    api.get<Warehouse[]>('/warehouses', { params: { active: true } }).then((r) => setWarehouses(r.data))
  }

  // 기억한 창고가 없거나 비활성이 됐으면 첫 창고
  const current = warehouses.find((w) => w.id === currentId) ?? warehouses[0]

  if (!ready) return <p className="p-8 text-center text-lg font-bold">불러오는 중…</p>

  return (
    <Ctx.Provider value={{
      me, isManager: me?.role === 'OWNER' || me?.role === 'MANAGER', isOwner: me?.role === 'OWNER',
      warehouses, current, setCurrent, reloadWarehouses, login, logout,
    }}>
      {children}
    </Ctx.Provider>
  )
}

export function useSession() {
  const v = useContext(Ctx)
  if (!v) throw new Error('SessionProvider 밖에서 useSession을 썼습니다')
  return v
}
