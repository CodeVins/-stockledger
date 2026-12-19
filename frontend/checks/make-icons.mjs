// 앱 아이콘 PNG 생성(Node 내장 zlib만 사용). 실행: node checks/make-icons.mjs → public/*.png
// 그림: 짙은 남색 바탕 + 흰 상자(뚜껑 선 + 가운데 테이프). 도형은 가운데 60% 안에 있어 maskable로도 쓴다.
import { writeFileSync, mkdirSync } from 'node:fs'
import { deflateSync } from 'node:zlib'

const BG = [0x0f, 0x17, 0x2a]
const WHITE = [0xff, 0xff, 0xff]
const TAPE = [0x1d, 0x4e, 0xd8] // blue-700

function pixel(x, y) {
  // 0~1 좌표
  const inBox = x >= 0.26 && x <= 0.74 && y >= 0.3 && y <= 0.74
  if (!inBox) return BG
  const lid = y >= 0.4 && y <= 0.43
  const tape = x >= 0.46 && x <= 0.54 && y <= 0.52
  if (tape) return TAPE
  if (lid) return BG
  return WHITE
}

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c >>> 0
})
function crc32(buf) {
  let c = 0xffffffff
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}
function chunk(type, data) {
  const len = Buffer.alloc(4)
  len.writeUInt32BE(data.length)
  const td = Buffer.concat([Buffer.from(type), data])
  const crc = Buffer.alloc(4)
  crc.writeUInt32BE(crc32(td))
  return Buffer.concat([len, td, crc])
}

function png(size) {
  const raw = Buffer.alloc(size * (size * 3 + 1))
  for (let y = 0; y < size; y++) {
    const row = y * (size * 3 + 1)
    raw[row] = 0 // 필터 없음
    for (let x = 0; x < size; x++) {
      const [r, g, b] = pixel((x + 0.5) / size, (y + 0.5) / size)
      raw.set([r, g, b], row + 1 + x * 3)
    }
  }
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(size, 0)
  ihdr.writeUInt32BE(size, 4)
  ihdr[8] = 8 // 비트 깊이
  ihdr[9] = 2 // RGB
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const out = new URL('../public/', import.meta.url)
mkdirSync(out, { recursive: true })
for (const [name, size] of [['icon-192.png', 192], ['icon-512.png', 512], ['icon-maskable-512.png', 512], ['apple-touch-icon.png', 180]]) {
  writeFileSync(new URL(name, out), png(size))
}
console.log('icons written')
