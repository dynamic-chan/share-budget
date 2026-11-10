import { useEffect, useState } from 'react'
import { Button } from './Button'

/** 클립보드 복사. 실패하면(권한·비보안 컨텍스트) 사용자가 직접 복사하도록 안내한다. */
export function CopyButton({ value, label = '복사' }: { value: string; label?: string }) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle')

  useEffect(() => {
    if (state === 'idle') return
    const timer = setTimeout(() => setState('idle'), 2000)
    return () => clearTimeout(timer)
  }, [state])

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value)
      setState('copied')
    } catch {
      setState('failed')
    }
  }

  return (
    <Button variant="secondary" onClick={() => void copy()} aria-live="polite" className="shrink-0">
      {state === 'copied' ? '복사됨' : state === 'failed' ? '직접 복사해 주세요' : label}
    </Button>
  )
}
