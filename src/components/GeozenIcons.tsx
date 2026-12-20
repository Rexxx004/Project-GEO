import React from 'react';

/**
 * Direct SVG conversion of /app/src/main/res/drawable/geozen_icon_foreground.xml
 */
export function GeozenLogoMark({ className = 'w-8 h-8' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 108 108"
      className={className}
      aria-label="GEOZEN Logo"
      role="img"
    >
      <rect width="108" height="108" rx="22" fill="#17130D" />
      <g transform="translate(54 54) scale(0.78) translate(-54 -54)">
        <path
          d="M77,32 A30,30 0,1 0,78 66 L78,55 L59,55"
          fill="none"
          stroke="#E6B85C"
          strokeWidth="10"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <path d="M48,36 L72,54 L48,72 Z" fill="#E6B85C" />
        <path d="M54,45 L66,54 L54,63 Z" fill="#17130D" />
        <path d="M77,25 L81,32 L77,39 L73,32 Z" fill="#F3D18A" />
      </g>
    </svg>
  );
}

/**
 * Direct SVG conversion of /app/src/main/res/drawable/game_capture_preview.xml
 */
export function GameCapturePreviewSvg({
  fitMode = 'Fit',
  className = 'w-full h-full',
}: {
  fitMode?: string;
  className?: string;
}) {
  return (
    <svg
      viewBox="0 0 540 304"
      preserveAspectRatio={fitMode === 'Fill' ? 'xMidYMid slice' : 'xMidYMid meet'}
      className={className}
      role="img"
      aria-label="Ilustrasi 2D preview game untuk sumber capture"
    >
      <rect width="540" height="304" fill="#121A26" />
      <path d="M12,12h42a21,21 0,0 1,0 42h-42a21,21 0,0 1,0 -42" fill="#253144" fillOpacity="0.93" stroke="#0A101C" strokeWidth="3" />
      <path d="M23,21a13,13 0,1 0,26 0a13,13 0,1 0,-26 0" fill="#E4C49D" />
      <path d="M66,17h106a7,7 0,0 1,0 14h-106a7,7 0,0 1,0 -14" fill="#303D53" />
      <path d="M66,17h98a7,7 0,0 1,0 14h-98a7,7 0,0 1,0 -14" fill="#E34D5D" />
      <path d="M66,36h96a6,6 0,0 1,0 12h-96a6,6 0,0 1,0 -12" fill="#303D53" />
      <path d="M66,36h72a6,6 0,0 1,0 12h-72a6,6 0,0 1,0 -12" fill="#39A9E2" />
      <path d="M458,10a40,40 0,1 0,0 80a40,40 0,1 0,0 -80" fill="#29374B" fillOpacity="0.93" stroke="#D0DCEB" strokeWidth="3" />
      <path d="M458,34l-7,25 7,-6 7,6z" fill="#78C9F3" />
      <path d="M18,204a43,43 0,1 0,0 86a43,43 0,1 0,0 -86" fill="#505F79" fillOpacity="0.4" stroke="#B3C2D6" strokeOpacity="0.6" strokeWidth="3" />
      <path d="M45,227a16,16 0,1 0,0 32a16,16 0,1 0,0 -32" fill="#DDE5EF" fillOpacity="0.8" />
      <path d="M416,214a21,21 0,1 0,0 42a21,21 0,1 0,0 -42" fill="#29374B" fillOpacity="0.93" stroke="#5DBEEB" strokeWidth="3" />
      <path d="M466,168a21,21 0,1 0,0 42a21,21 0,1 0,0 -42" fill="#29374B" fillOpacity="0.93" stroke="#AA8BF0" strokeWidth="3" />
      <path d="M466,224a38,38 0,1 0,0 76a38,38 0,1 0,0 -76" fill="#29374B" fillOpacity="0.93" stroke="#E8B94F" strokeWidth="4" />
      <path d="M448,275l37,-38 -9,23 -28,15" fill="#F4F6FA" />
      <path d="M443,267l-7,8 13,13 7,-8z" fill="#F4F6FA" />
      <path d="M214,264h22v22h-22z M244,264h22v22h-22z M274,264h22v22h-22z M304,264h22v22h-22z" fill="#29374B" fillOpacity="0.93" stroke="#9AAABD" strokeWidth="2" />
      <path d="M222,273h7v2h-7z M224,271h2v7h-2z M252,273h7v2h-7z M254,271h2v7h-2z M282,273h7v2h-7z M284,271h2v7h-2z M312,273h7v2h-7z M314,271h2v7h-2z" fill="#B8C5D7" />
    </svg>
  );
}
