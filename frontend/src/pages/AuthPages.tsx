import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { useSession } from '../auth/Session'
import { Button, Card, Field, Input, Notice } from '../components/ui'
import { api, errorMessage } from '../lib/api'

function AuthFrame({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-900 p-4">
      <Card className="w-full max-w-md p-6">
        <div className="mb-1 text-3xl font-extrabold">재고노트</div>
        <h1 className="mb-6 text-lg font-bold text-slate-700">{title}</h1>
        {children}
      </Card>
    </div>
  )
}

export function LoginPage() {
  const { me, login } = useSession()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)

  if (me) return <Navigate to="/" replace />

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(undefined)
    try {
      await login(email, password)
      navigate('/', { replace: true })
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthFrame title="로그인">
      <form onSubmit={submit}>
        {error && <Notice kind="error">{error}</Notice>}
        <Field label="이메일">
          <Input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="비밀번호">
          <Input type="password" autoComplete="current-password" required value={password}
            onChange={(e) => setPassword(e.target.value)} />
        </Field>
        <Button type="submit" size="lg" className="w-full" disabled={busy}>{busy ? '로그인 중…' : '로그인'}</Button>
      </form>
      <p className="mt-6 text-center">
        처음이신가요? <Link to="/signup" className="font-bold text-blue-800 underline">매장 가입</Link>
      </p>
    </AuthFrame>
  )
}

export function SignupPage() {
  const { me, login } = useSession()
  const navigate = useNavigate()
  const [f, setF] = useState({ storeName: '', ownerName: '', email: '', password: '' })
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value })

  if (me) return <Navigate to="/" replace />

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(undefined)
    try {
      await api.post('/auth/signup', f)
      await login(f.email, f.password)
      navigate('/warehouses', { replace: true }) // 가입 직후엔 창고부터 만든다
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthFrame title="매장 가입 (사장님 계정)">
      <form onSubmit={submit}>
        {error && <Notice kind="error">{error}</Notice>}
        <Field label="매장 이름"><Input required maxLength={50} value={f.storeName} onChange={set('storeName')} /></Field>
        <Field label="사장님 이름"><Input required maxLength={30} value={f.ownerName} onChange={set('ownerName')} /></Field>
        <Field label="이메일"><Input type="email" required autoComplete="username" value={f.email} onChange={set('email')} /></Field>
        <Field label="비밀번호" hint="8~64자">
          <Input type="password" required minLength={8} maxLength={64} autoComplete="new-password"
            value={f.password} onChange={set('password')} />
        </Field>
        <Button type="submit" size="lg" className="w-full" disabled={busy}>{busy ? '가입 중…' : '가입하고 시작하기'}</Button>
      </form>
      <p className="mt-6 text-center">
        이미 계정이 있나요? <Link to="/login" className="font-bold text-blue-800 underline">로그인</Link>
      </p>
    </AuthFrame>
  )
}
