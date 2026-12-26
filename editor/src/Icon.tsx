import { ICONS, type IconName } from './iconPaths'

export function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  const icon = ICONS[name]
  return (
    <svg className="icon" width={size} height={size} viewBox={icon.box} aria-hidden="true" focusable="false">
      <path d={icon.d} />
    </svg>
  )
}
