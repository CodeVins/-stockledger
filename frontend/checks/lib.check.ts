// 실행: npm run check  (Node 타입 제거 기능으로 바로 돈다. 프레임워크 없음)
import assert from 'node:assert/strict'
import { countInputAction, expiryLabel, expiryStatus, firstDefault, canPrintPo, fmtWon, itemsLabel, joinPack, packsFor, packText, packsToQty, parseExtras, parseQty, pickLots, poAmounts, readStockView, splitPack, stockSortLabel, suggestionText, todayKst } from '../src/lib/format.ts'
import { keyFor } from '../src/lib/api.ts'
import { addLine, lineError, toBatchLines } from '../src/lib/cart.ts'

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
const base = { itemId: 1, dailyUsage: 1.5, days: 14, leadTimeDays: 2, safetyStock: 5, available: 7, inTransit: 0, onOrder: 0, suggestedQty: 12, packName: null, packSize: null }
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


// 담기: 같은 품목은 한 줄, 새 품목은 끝에
const milk = { itemId: 1, name: '우유', sku: 'M', unit: '개', available: 5 }
const bean = { itemId: 2, name: '원두', sku: 'B', unit: 'kg' }
const one = addLine([], milk)
assert.equal(one.length, 1)
assert.equal(one[0].qty, '')
assert.equal(addLine(one, milk).length, 1)
const two = addLine(one, bean)
assert.deepEqual(two.map((l) => l.itemId), [1, 2])

// 줄 검사: 빈칸·0·형식 오류, 가용 초과(재고에서 고른 업무만)
assert.ok(lineError({ ...one[0], qty: '' }, true))
assert.ok(lineError({ ...one[0], qty: '0' }, true))
assert.ok(lineError({ ...one[0], qty: '1.2345' }, true))
assert.match(lineError({ ...one[0], qty: '6' }, true) ?? '', /가용 5개보다 많습니다/)
assert.equal(lineError({ ...one[0], qty: '5' }, true), undefined)
assert.equal(lineError({ ...one[0], qty: '6' }, false), undefined)

// 보낼 줄: 쉼표 허용
assert.deepEqual(toBatchLines([{ ...one[0], qty: '1,200' }]), [{ itemId: 1, qty: 1200 }])


// 유통기한: 서버와 같은 경계(지남 = 오늘 이전, 임박 = 오늘~3일 뒤)
const today = '2026-12-19'
assert.equal(expiryStatus('2026-12-18', today), 'EXPIRED')
assert.equal(expiryStatus('2026-12-19', today), 'SOON')
assert.equal(expiryStatus('2026-12-22', today), 'SOON')
assert.equal(expiryStatus('2026-12-23', today), 'OK')
assert.equal(expiryStatus('2027-01-01', '2026-12-31'), 'SOON')
assert.equal(expiryLabel('2026-12-18', today), '지남 12/18')
assert.equal(expiryLabel('2026-12-21', today), 'D-2 12/21')
assert.equal(expiryLabel('2026-12-19', today), 'D-0 12/19')
assert.equal(expiryLabel('2026-12-30', today), '12/30')

// 지금 출발하면 실릴 로트: 지난 것 빼고 빠른 순(서버 LotAllocator와 같은 규칙)
const pl = [{ expiresOn: '2026-12-28', onHand: 10 }, { expiresOn: '2026-12-18', onHand: 5 }, { expiresOn: '2026-12-21', onHand: 2 }]
assert.deepEqual(pickLots(pl, 5, today), [{ expiresOn: '2026-12-21', qty: 2 }, { expiresOn: '2026-12-28', qty: 3 }])
assert.deepEqual(pickLots(pl, 12, today), [{ expiresOn: '2026-12-21', qty: 2 }, { expiresOn: '2026-12-28', qty: 10 }])
assert.equal(pickLots(pl, 13, today), null)
assert.deepEqual(pickLots([{ expiresOn: '2026-12-19', onHand: 0.1 }, { expiresOn: '2026-12-20', onHand: 0.2 }], 0.3, today),
  [{ expiresOn: '2026-12-19', qty: 0.1 }, { expiresOn: '2026-12-20', qty: 0.2 }])
assert.match(todayKst(), /^\d{4}-\d{2}-\d{2}$/)

// 관리 품목 반품은 날짜가 있어야
const tracked = { ...one[0], lotTracked: true, qty: '1' }
assert.match(lineError(tracked, false) ?? '', /유통기한/)
assert.equal(lineError({ ...tracked, expiresOn: '2027-01-01' }, false), undefined)
assert.equal(lineError(tracked, true), undefined) // 출고·폐기는 날짜를 안 받는다
assert.deepEqual(toBatchLines([{ ...tracked, expiresOn: '2027-01-01' }]), [{ itemId: 1, qty: 1, expiresOn: '2027-01-01' }])
assert.deepEqual(toBatchLines([{ ...tracked, lotId: 7 }]), [{ itemId: 1, qty: 1, lotId: 7 }])

// 출고는 지난 재고를 뺀 가용과 비교(가용 5, 지난 2 → 3까지), 폐기는 지난 것 포함
const stale = { ...tracked, expiredQty: 2 }
assert.equal(lineError({ ...stale, qty: '3' }, true, true), undefined)
assert.match(lineError({ ...stale, qty: '4' }, true, true) ?? '', /출고 가능 3개보다 많습니다/)
assert.equal(lineError({ ...stale, qty: '4' }, true), undefined)

// 입고 날짜 나누기: 빈 추가 칸은 0, 첫 칸 기본값 = 남은 주문 − 추가 칸 합
assert.deepEqual(parseExtras(['', '2.5']), [0, 2.5])
assert.equal(parseExtras(['x']), null)
assert.equal(firstDefault(10, [0, 2.5]), 7.5)
assert.equal(firstDefault(10, [12]), 0)
assert.equal(firstDefault(0.3, [0.1]), 0.2)


// 발주서 금액: 단가 있는 줄만 금액, 합계는 모든 줄에 단가가 있을 때만, 원 단위 반올림(정수 계산)
assert.deepEqual(poAmounts([{ orderedQty: 10, unitPrice: 18000 }, { orderedQty: 2, unitPrice: 500 }]), { amounts: [180000, 1000], total: 181000 })
assert.deepEqual(poAmounts([{ orderedQty: 10, unitPrice: 18000 }, { orderedQty: 2, unitPrice: null }]), { amounts: [180000, null], total: null })
assert.equal(poAmounts([{ orderedQty: 0.5, unitPrice: 18333.33 }]).amounts[0], 9167)
assert.equal(poAmounts([{ orderedQty: 3, unitPrice: 0.1 }]).total, 0)
assert.equal(fmtWon(1234567), '1,234,567')


// 발주서 인쇄: 확정 이후만(작성 중·취소는 주문서로 나가면 안 됨)
assert.deepEqual((['DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CLOSED', 'CANCELED'] as const).map(canPrintPo),
  [false, true, true, true, true, false])


// 현재고 보기 기억: 깨진 값·모르는 정렬은 기본값으로
const DEF = { category: null, uncategorized: false, sort: 'NAME', below: false }
assert.deepEqual(readStockView(null), DEF)
assert.deepEqual(readStockView('{broken'), DEF)
assert.deepEqual(readStockView('{"sort":"PRICE","below":true}'), { ...DEF, below: true })
assert.deepEqual(readStockView('{"category":"원두","sort":"SHORTAGE"}'), { ...DEF, category: '원두', sort: 'SHORTAGE' })
assert.equal(stockSortLabel.SHORTAGE, '부족한 순')


// 묶음 나누기·합치기: 소수 묶음도 오차 없이
assert.deepEqual(splitPack(77, 24), { packs: 3, rest: 5 })
assert.deepEqual(splitPack(47.5, 15), { packs: 3, rest: 2.5 })
assert.deepEqual(splitPack(0.3, 0.1), { packs: 3, rest: 0 })
assert.equal(joinPack('3', '5', 24), '77')
assert.equal(joinPack('3', '', 0.1), '0.3')
assert.equal(joinPack('', '30', 24), '30')
assert.equal(joinPack('', '', 24), '')
assert.equal(joinPack('0', '0', 24), '0')
assert.equal(parseQty(joinPack('1.5', '', 24), true), null)
assert.equal(parseQty(joinPack('1', 'abc', 24), true), null)
assert.equal(packsToQty('2', 12), 24)
assert.equal(packsToQty('3', 0.1), 0.3)
assert.equal(packsToQty('0', 12), null)
assert.equal(packsToQty('1.5', 12), null)
// 권장 채우기: 서버가 배수로 준 값에 한 묶음을 더하지 않는다(4.2 / 0.7 = 6.000000000000001)
assert.equal(packsFor(4.2, 0.7), 6)
assert.equal(packsFor(24, 12), 2)
assert.equal(packsFor(17, 12), 2)
const box = { packName: '박스', packSize: 12 }
assert.equal(packText(24, '팩', box), '2박스 (24팩)')
assert.equal(packText(23, '팩', box), '1박스 + 11팩 (23팩)')
assert.equal(packText(5, '팩', box), '5팩')
assert.equal(packText(1200, '개', { packName: null, packSize: null }), '1,200개')
// 묶음 단가: 10,000원 × 2박스가 정확히 20,000원
assert.equal(poAmounts([{ orderedQty: 48, unitPrice: 10000, packSize: 24 }]).total, 20000)
assert.equal(poAmounts([{ orderedQty: 0.3, unitPrice: 333.33, packSize: 0.1 }]).total, 1000)
assert.equal(suggestionText({ ...base, ...box, suggestedQty: 24 }, '팩'), '권장 2박스(24팩) (하루 1.5 × 9일 + 안전 5 − 보유 7)')

console.log('lib checks ok')
