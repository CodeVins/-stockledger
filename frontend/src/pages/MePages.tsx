import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useSession } from '../auth/Session'
import { useMenu } from '../components/Layout'
import { Button, Card, Field, Input, Notice, PageTitle } from '../components/ui'
import { api, errorMessage } from '../lib/api'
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
      <Button variant="neutral" size="lg" className="w-full md:w-auto" onClick={logout}>로그아웃</Button>
    </>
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
