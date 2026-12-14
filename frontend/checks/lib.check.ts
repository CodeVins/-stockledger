// 실행: npm run check  (Node 타입 제거 기능으로 바로 돈다. 프레임워크 없음)
import assert from 'node:assert/strict'
import { countInputAction, itemsLabel, parseQty, suggestionText } from '../src/lib/format.ts'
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

// 권장 발주 수량 근거 문장
const base = { itemId: 1, dailyUsage: 1.5, days: 14, leadTimeDays: 2, safetyStock: 5, available: 7, inTransit: 0, onOrder: 0, suggestedQty: 12 }
assert.equal(suggestionText(base, 'kg'), '권장 12kg (하루 1.5 × 9일 + 안전 5 − 보유 7)')
assert.equal(suggestionText({ ...base, onOrder: 4, suggestedQty: 8 }, 'kg'), '권장 8kg (하루 1.5 × 9일 + 안전 5 − 보유 7 − 주문 중 4)')
assert.equal(suggestionText({ ...base, suggestedQty: null }, 'kg'), '사용 기록 부족 (최근 28일 출고 없음)')

assert.equal(suggestionText({ ...base, suggestedQty: 0 }, 'kg'), '주문 안 해도 됨 (하루 1.5 × 9일 + 안전 5 − 보유 7)')
// 실사 입력칸을 벗어날 때: 비우면 저장된 줄 삭제
assert.deepEqual(countInputAction('', undefined), { kind: 'skip' })
assert.deepEqual(countInputAction('  ', 3), { kind: 'delete' })
assert.deepEqual(countInputAction('3', 3), { kind: 'skip' })
assert.deepEqual(countInputAction('2.5', 3), { kind: 'save', qty: 2.5 })
assert.deepEqual(countInputAction('0', undefined), { kind: 'save', qty: 0 })
assert.deepEqual(countInputAction('-1', 3), { kind: 'invalid' })

console.log('lib checks ok')
