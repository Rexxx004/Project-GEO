interface GeozenLogoProps {
  className?: string;
}

export function GeozenLogo({ className = 'w-8 h-8' }: GeozenLogoProps) {
  return (
    <svg
      viewBox="0 0 108 108"
      className={className}
      aria-hidden="true"
      fill="none"
    >
      <rect width="108" height="108" rx="26" fill="#17130D" />
      <g transform="translate(54 54) scale(0.78) translate(-54 -54)">
        <path
          d="M77,32 A30,30 0,1 0,78 66 L78,55 L59,55"
          stroke="var(--geo-accent, #E6B85C)"
          strokeWidth="10"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <path d="M48,36 L72,54 L48,72 Z" fill="var(--geo-accent, #E6B85C)" />
        <path d="M54,45 L66,54 L54,63 Z" fill="#17130D" />
        <path d="M77,25 L81,32 L77,39 L73,32 Z" fill="#F3D18A" />
      </g>
    </svg>
  );
}
