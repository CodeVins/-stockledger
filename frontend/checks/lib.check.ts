// 실행: npm run check  (Node 타입 제거 기능으로 바로 돈다. 프레임워크 없음)
import assert from 'node:assert/strict'
import { itemsLabel, parseQty } from '../src/lib/format.ts'
import { keyFor } from '../src/lib/api.ts'

// 수량: 0보다 크고 소수 3자리까지, 쉼표·공백 허용
assert.equal(parseQty('2'), 2)
assert.equal(parseQty('0.5'), 0.5)
assert.equal(parseQty('1,200'), 1200)
assert.equal(parseQty(' 3.125 '), 3.125)
assert.equal(parseQty('0'), null)
assert.equal(parseQty('0', true), 0)
assert.equal(parseQty('-1'), null)
assert.equal(parseQty('1.2345'), null)
assert.equal(parseQty('abc'), null)
assert.equal(parseQty(''), null)

// 멱등 키: 같은 내용 재시도는 같은 키, 내용이 바뀌면 새 키
const last = { current: null as { body: string; key: string } | null }
const k1 = keyFor(last, '/issues', { qty: 2 })
assert.equal(keyFor(last, '/issues', { qty: 2 }), k1)
const k2 = keyFor(last, '/issues', { qty: 3 })
assert.notEqual(k2, k1)
assert.notEqual(keyFor(last, '/disposals', { qty: 3 }), k2)
assert.match(k1, /^[0-9a-f]{32}$/)

// 발주서 품목 요약
assert.equal(itemsLabel([]), '')
assert.equal(itemsLabel(['원두']), '원두')
assert.equal(itemsLabel(['원두', '우유']), '원두, 우유')
assert.equal(itemsLabel(['원두', '우유', '컵', '빨대']), '원두, 우유 외 2')

console.log('lib checks ok')
