import { cn } from '@/lib/cn'
import { Icon } from './Icon'

/** 미리 정한 색상 중 하나를 고른다 (라디오 그룹) */
export function ColorPicker({
  label,
  colors,
  value,
  onChange,
}: {
  label: string
  colors: readonly string[]
  value: string | null
  onChange: (color: string) => void
}) {
  return (
    <fieldset>
      <legend className="mb-1.5 text-sm font-medium text-ink">{label}</legend>
      <div className="flex flex-wrap gap-2">
        {colors.map((color) => {
          const selected = value?.toUpperCase() === color.toUpperCase()
          return (
            <label
              key={color}
              className={cn(
                'grid size-11 cursor-pointer place-items-center rounded-full ring-offset-2 transition-shadow has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-accent-strong',
                selected && 'ring-2 ring-ink',
              )}
              style={{ backgroundColor: color }}
            >
              <input
                type="radio"
                name={label}
                value={color}
                checked={selected}
                onChange={() => onChange(color)}
                className="sr-only"
                aria-label={color}
              />
              {selected && <Icon name="check" size={18} strokeWidth={2.6} className="text-white" />}
            </label>
          )
        })}
      </div>
    </fieldset>
  )
}
