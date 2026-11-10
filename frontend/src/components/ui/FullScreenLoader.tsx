/** 세션 복구 등 앱 전체가 기다려야 할 때 */
export function FullScreenLoader({ label = '불러오는 중' }: { label?: string }) {
  return (
    <div role="status" aria-live="polite" className="grid min-h-dvh place-items-center bg-canvas">
      <div className="flex flex-col items-center gap-3">
        <span className="size-8 animate-spin rounded-full border-[3px] border-line border-t-accent-strong" />
        <span className="text-sm text-ink-muted">{label}</span>
      </div>
    </div>
  )
}
