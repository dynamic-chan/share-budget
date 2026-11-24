import { cn } from '@/lib/cn'

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
export type ButtonSize = 'md' | 'lg'

const variants: Record<ButtonVariant, string> = {
  primary: 'bg-accent text-on-accent hover:bg-accent-hover',
  secondary: 'bg-surface text-ink ring-1 ring-line hover:bg-canvas',
  ghost: 'text-ink-muted hover:bg-canvas hover:text-ink',
  danger: 'bg-expense text-white hover:bg-expense/90',
}

// 모바일 터치 영역 최소 44px 확보
const sizes: Record<ButtonSize, string> = {
  md: 'h-11 px-4 text-sm',
  lg: 'h-13 px-5 text-base',
}

/**
 * Button 과 ButtonLink 가 같은 모양을 쓰도록 클래스 생성을 한곳에 둔다.
 * 반응: 마우스를 올리면 배경이 바뀌고(hover), 누르면 살짝 작아진다(active). 비활성은 흐리게.
 */
export function buttonClass(variant: ButtonVariant = 'primary', size: ButtonSize = 'md', fullWidth = false, extra?: string) {
  return cn(
    // 좁은 화면에서도 버튼 글자는 한 줄로 (두 줄이면 높이가 고정된 버튼 밖으로 넘친다)
    'inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-xl font-semibold',
    'transition-[background-color,color,transform] duration-150 active:scale-[0.98]',
    'disabled:cursor-not-allowed disabled:opacity-45 disabled:active:scale-100',
    variants[variant],
    sizes[size],
    fullWidth && 'w-full',
    extra,
  )
}
