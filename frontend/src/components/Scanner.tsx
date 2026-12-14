import { useEffect, useRef, useState } from 'react'
import { Sheet } from './Pickers'
import { Button, Notice } from './ui'

// 브라우저 내장 BarcodeDetector(안드로이드 크롬 등). TS 기본 타입에 없어 필요한 만큼만 선언.
type Detector = { detect(source: CanvasImageSource): Promise<{ rawValue: string }[]> }
type DetectorCtor = new () => Detector
const Ctor = (globalThis as { BarcodeDetector?: DetectorCtor }).BarcodeDetector

/** 카메라 스캔 가능 여부. 카메라는 HTTPS·localhost에서만 열린다(그 외에는 mediaDevices가 없음). */
export const canScan = !!Ctor && !!navigator.mediaDevices?.getUserMedia

/** 📷 스캔 버튼: 시트 안에서 후면 카메라로 바코드를 읽고 첫 값을 넘긴다. 지원하지 않으면 그리지 않는다. */
export function ScanButton({ onCode }: { onCode: (code: string) => void }) {
  const [open, setOpen] = useState(false)
  if (!canScan) return null
  return (
    <>
      <Button variant="neutral" aria-label="바코드 스캔" onClick={() => setOpen(true)}>📷 스캔</Button>
      {open && (
        <Sheet title="바코드 스캔" onClose={() => setOpen(false)}>
          <Camera onCode={(c) => { setOpen(false); onCode(c) }} />
        </Sheet>
      )}
    </>
  )
}

function Camera({ onCode }: { onCode: (code: string) => void }) {
  const video = useRef<HTMLVideoElement>(null)
  const cb = useRef(onCode)
  cb.current = onCode
  const [err, setErr] = useState<string>()

  useEffect(() => {
    let alive = true
    let stream: MediaStream | undefined
    let timer: number | undefined
    const detector = new Ctor!()
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false })
      .then((s) => {
        stream = s
        if (!alive || !video.current) { s.getTracks().forEach((t) => t.stop()); return } // 권한을 기다리는 사이 닫힘
        const v = video.current
        v.srcObject = s
        void v.play()
        timer = window.setInterval(async () => {
          if (!alive || v.readyState < 2) return
          try {
            const found = await detector.detect(v)
            if (alive && found[0]?.rawValue) {
              alive = false
              cb.current(found[0].rawValue.trim())
            }
          } catch {
            // 이번 프레임은 건너뛴다
          }
        }, 200)
      })
      .catch(() => setErr('카메라를 열 수 없습니다. 브라우저의 카메라 권한을 확인해 주세요.'))
    return () => {
      alive = false
      window.clearInterval(timer)
      stream?.getTracks().forEach((t) => t.stop())
    }
  }, [])

  return (
    <>
      {err && <Notice kind="error">{err}</Notice>}
      <video ref={video} muted playsInline className="aspect-[4/3] w-full rounded-lg bg-black object-cover" />
      <p className="mt-2 text-slate-700">바코드를 네모 안에 비춰 주세요. 읽히면 자동으로 닫힙니다.</p>
    </>
  )
}
