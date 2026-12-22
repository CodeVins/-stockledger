import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useSession } from '../auth/Session'
import { useMenu } from '../components/Layout'
import { Button, Card, Field, Input, Notice, PageTitle } from '../components/ui'
import { api, errorMessage, useApi } from '../lib/api'
import type { StoreInfo } from '../lib/types'
import { roleLabel } from '../lib/format'

export function MePage() {
  const { me, logout } = useSession()
  const [cur, setCur] = useState('')
  const [next, setNext] = useState('')
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    try {
      await api.patch('/members/me/password', { currentPassword: cur, newPassword: next })
      setMsg({ kind: 'success', text: '비밀번호를 바꿨습니다.' })
      setCur('')
      setNext('')
    } catch (err) {
      setMsg({ kind: 'error', text: errorMessage(err) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageTitle>내 정보</PageTitle>
      <Card className="mb-4">
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-lg">
          <dt className="font-bold">이름</dt><dd>{me?.name}</dd>
          <dt className="font-bold">역할</dt><dd>{me && roleLabel[me.role]}</dd>
          <dt className="font-bold">매장</dt><dd>{me?.storeName}</dd>
          <dt className="font-bold">이메일</dt><dd className="break-all">{me?.email}</dd>
        </dl>
      </Card>
      <Card className="mb-4">
        <h2 className="mb-3 text-xl font-bold">비밀번호 변경</h2>
        {msg && <Notice kind={msg.kind}>{msg.text}</Notice>}
        <form onSubmit={submit}>
          <Field label="현재 비밀번호">
            <Input type="password" required autoComplete="current-password" value={cur} onChange={(e) => setCur(e.target.value)} />
          </Field>
          <Field label="새 비밀번호" hint="8~64자">
            <Input type="password" required minLength={8} maxLength={64} autoComplete="new-password"
              value={next} onChange={(e) => setNext(e.target.value)} />
          </Field>
          <Button type="submit" disabled={busy}>바꾸기</Button>
        </form>
      </Card>
      {me?.role === 'OWNER' && <StoreCard />}
      <Button variant="neutral" size="lg" className="w-full md:w-auto" onClick={logout}>로그아웃</Button>
    </>
  )
}

const STORE_FIELDS = [
  ['name', '매장 이름', 50], ['representative', '대표자', 30], ['businessNo', '사업자등록번호', 20],
  ['address', '주소', 200], ['phone', '전화', 30],
] as const

/** 사장만: 발주서 인쇄의 "보내는 곳". 이름 말고는 비워 둬도 된다(빈칸으로 저장하면 지움). */
function StoreCard() {
  const { data, reload } = useApi<StoreInfo>('/store')
  const [form, setForm] = useState<Record<string, string>>()
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string }>()
  const [busy, setBusy] = useState(false)
  const values = form ?? Object.fromEntries(STORE_FIELDS.map(([k]) => [k, data?.[k] ?? '']))

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    try {
      await api.patch('/store', values)
      setMsg({ kind: 'success', text: '매장 정보를 저장했습니다.' })
      setForm(undefined)
      reload()
    } catch (err) {
      setMsg({ kind: 'error', text: errorMessage(err) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="mb-4">
      <h2 className="mb-1 text-xl font-bold">매장 정보</h2>
      <p className="mb-3 text-slate-700">발주서를 인쇄하면 "보내는 곳"에 찍힙니다.</p>
      {msg && <Notice kind={msg.kind}>{msg.text}</Notice>}
      {data && (
        <form onSubmit={submit}>
          {STORE_FIELDS.map(([k, label, max]) => (
            <Field key={k} label={k === 'name' ? label : `${label} (선택)`}>
              <Input required={k === 'name'} maxLength={max} value={values[k]}
                onChange={(e) => setForm({ ...values, [k]: e.target.value })} />
            </Field>
          ))}
          <Button type="submit" disabled={busy || !values.name.trim()}>저장</Button>
        </form>
      )}
    </Card>
  )
}

/** 휴대폰 아래 탭의 "메뉴": 역할이 쓸 수 있는 화면 전체. */
export function MenuPage() {
  const menu = useMenu()
  return (
    <>
      <PageTitle>메뉴</PageTitle>
      <div className="grid gap-2">
        {menu.filter((m) => m.to !== '/').map((m) => (
          <Link key={m.to} to={m.to}
            className="flex min-h-14 items-center justify-between rounded-xl border border-slate-300 bg-white px-4 text-lg font-bold">
            {m.label}<span aria-hidden>›</span>
          </Link>
        ))}
      </div>
    </>
  )
}

export function Forbidden() {
  return <Notice kind="warn">이 화면을 볼 권한이 없습니다. 사장님이나 매니저에게 문의해 주세요.</Notice>
}
