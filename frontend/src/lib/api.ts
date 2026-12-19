import axios from 'axios'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { Page } from './types'

const TOKEN = 'token'

export const getToken = () => localStorage.getItem(TOKEN)
export const setToken = (t: string | null) => (t ? localStorage.setItem(TOKEN, t) : localStorage.removeItem(TOKEN))

export const api = axios.create({ baseURL: '/api' })

api.interceptors.request.use((config) => {
  const t = getToken()
  if (t) config.headers.Authorization = `Bearer ${t}`
  return config
})

// 토큰이 만료됐거나 계정이 비활성화되면 401 → 로그인 화면으로
api.interceptors.response.use(undefined, (error) => {
  if (error?.response?.status === 401 && getToken()) {
    setToken(null)
    window.location.assign('/login')
  }
  return Promise.reject(error)
})

/** 서버의 {code, message}에서 메시지를 꺼낸다. 없으면 일반 문구. */
export function errorMessage(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const msg = (e.response?.data as { message?: string } | undefined)?.message
    if (msg) return msg
    if (!e.response) return '서버에 연결할 수 없습니다. 인터넷 연결을 확인해 주세요.'
  }
  return '처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
}

/** Idempotency-Key. randomUUID는 HTTPS가 아닌 주소(휴대폰에서 IP 접속)에서 없어서 getRandomValues를 쓴다. */
export function newKey(): string {
  const b = crypto.getRandomValues(new Uint8Array(16))
  return Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
}

/**
 * 같은 내용을 다시 보내면 같은 키(실패 후 재시도·연타가 서버에서 한 번만 처리됨),
 * 내용이 바뀌었거나 앞 요청이 성공했으면 새 키. 서버는 같은 키에 다른 본문이면 422를 준다.
 */
export function keyFor(last: { current: { body: string; key: string } | null }, url: string, body: unknown) {
  const b = url + JSON.stringify(body ?? {})
  if (last.current?.body !== b) last.current = { body: b, key: newKey() }
  return last.current.key
}

/** 재고를 바꾸는 POST를 보내는 훅. 성공하면 키를 버린다. */
export function useKeyedPost() {
  const last = useRef<{ body: string; key: string } | null>(null)
  return useCallback(async <T,>(url: string, body?: unknown) => {
    const res = await postWithKey<T>(url, keyFor(last, url, body), body)
    last.current = null
    return res
  }, [])
}

/** 재고를 바꾸는 POST. 키를 붙여 보낸다. */
export function postWithKey<T>(url: string, key: string, body?: unknown) {
  return api.post<T>(url, body ?? {}, { headers: { 'Idempotency-Key': key } }).then((r) => r.data)
}

/** GET 한 번. url이 null이면 요청하지 않는다. params가 바뀌면 다시 가져온다. */
export function useApi<T>(url: string | null, params?: Record<string, unknown>) {
  const [data, setData] = useState<T>()
  const [error, setError] = useState<string>()
  const [loading, setLoading] = useState(false)
  const [tick, setTick] = useState(0)
  const paramKey = JSON.stringify(params ?? {})

  useEffect(() => {
    if (!url) return
    let alive = true
    setLoading(true)
    setError(undefined)
    api
      .get<T>(url, { params: clean(JSON.parse(paramKey)) })
      .then((r) => alive && setData(r.data))
      .catch((e) => alive && setError(errorMessage(e)))
      .finally(() => alive && setLoading(false))
    return () => {
      alive = false
    }
  }, [url, paramKey, tick])

  const reload = useCallback(() => setTick((t) => t + 1), [])
  return { data, error, loading, reload, setData }
}

/** 페이지 목록 + "더 보기". 조건이 바뀌면 첫 페이지부터. 서버 최대 size는 100. */
export function usePaged<T>(url: string | null, params: Record<string, unknown>, size = 50) {
  const [pageNo, setPageNo] = useState(0)
  const [rows, setRows] = useState<T[]>([])
  const paramKey = JSON.stringify(params)
  const { data, error, loading, reload } = useApi<Page<T>>(url, { ...params, page: pageNo, size })

  useEffect(() => setPageNo(0), [paramKey, url])
  useEffect(() => {
    if (data) setRows((prev) => (data.page === 0 ? data.content : [...prev, ...data.content]))
  }, [data])

  return {
    rows, error, loading, total: data?.totalElements ?? 0,
    hasMore: data ? data.page + 1 < data.totalPages : false,
    more: () => setPageNo((p) => p + 1),
    // 처리 후 새로고침: 첫 페이지부터 다시
    reload: () => (pageNo === 0 ? reload() : setPageNo(0)),
  }
}

/** 빈 문자열·null·undefined 조건은 보내지 않는다. */
function clean(p: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(p).filter(([, v]) => v !== '' && v !== null && v !== undefined))
}

/** 서버의 {code}. 특정 오류에 안내 링크를 붙일 때. */
export function errorCode(e: unknown): string | undefined {
  return axios.isAxiosError(e) ? (e.response?.data as { code?: string } | undefined)?.code : undefined
}
