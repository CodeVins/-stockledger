// 로컬 시연 데이터. 실행: node checks/seed.mjs (백엔드 localhost:8080)
// 테스트 계정(로컬 전용): 사장 owner-<n>@demo.test / 직원 staff-<n>@demo.test, 비밀번호 demo-pass-1234
const BASE = 'http://localhost:8080/api'
const PW = 'demo-pass-1234'
const n = Date.now().toString(36)

async function call(method, path, token, body, key) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  if (key) headers['Idempotency-Key'] = key
  const r = await fetch(BASE + path, { method, headers, body: body && JSON.stringify(body) })
  const text = await r.text()
  if (!r.ok) throw new Error(`${method} ${path} ${r.status} ${text}`)
  return text ? JSON.parse(text) : null
}
const login = async (email) => (await call('POST', '/auth/login', null, { email, password: PW })).accessToken

const owner = `owner-${n}@demo.test`
const staff = `staff-${n}@demo.test`
await call('POST', '/auth/signup', null, { storeName: '동네카페', ownerName: '홍사장', email: owner, password: PW })
const t = await login(owner)
const store = await call('POST', '/warehouses', t, { name: '1호점', type: 'STORE' })
const wh = await call('POST', '/warehouses', t, { name: '본점창고', type: 'WAREHOUSE' })
const sup = await call('POST', '/suppliers', t, { name: '한빛원두', leadTimeDays: 2, contact: '010-0000-0000' })
const milkSup = await call('POST', '/suppliers', t, { name: '서울유업', leadTimeDays: 1 })
const items = [
  ['BEAN-A', '원두 A', 'kg', sup, 5, 10, 12], ['BEAN-B', '원두 B', 'kg', sup, 3, 5, 2.5],
  ['MILK-1L', '우유 1L', '팩', milkSup, 12, 24, 30], ['CUP-12', '컵 12oz', '개', sup, 200, 500, 150],
]
for (const [sku, name, unit, s, safety, reorder, qty] of items) {
  const it = await call('POST', '/items', t, { sku, name, unit, category: '재료' })
  for (const w of [store, wh]) {
    await call('PUT', `/items/${it.id}/policies/${w.id}`, t, { supplierId: s.id, safetyStock: safety, reorderQty: reorder })
  }
  await call('POST', '/stocks/opening', t, { itemId: it.id, warehouseId: store.id, qty }, `seed-${n}-${sku}-s`)
  await call('POST', '/stocks/opening', t, { itemId: it.id, warehouseId: wh.id, qty: qty * 3 }, `seed-${n}-${sku}-w`)
}
await call('POST', '/members', t, { name: '김직원', email: staff, password: PW, role: 'STAFF' })
console.log(JSON.stringify({ owner, staff }))
