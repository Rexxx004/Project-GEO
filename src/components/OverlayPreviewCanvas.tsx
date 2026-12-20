import React, { useEffect, useRef } from 'react';
import { Monitor, Music2, Disc3, BarChart2, Globe, Image as ImageIcon } from 'lucide-react';
import type { Language, Layer, SongRequestItem } from '../types/geozen';
import { isValidHttpsSourceUrl } from '../utils/validation';

interface OverlayPreviewCanvasProps {
  layers: Layer[];
  width: number;
  height: number;
  language: Language;
  testEvent: string;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
  captureStream?: MediaStream | null;
  interactive?: boolean;
  selectedLayerId?: number;
  onSelectLayer?: (id: number) => void;
  onMoveLayer?: (id: number, x: number, y: number) => void;
  onResizeLayer?: (id: number, width: number, height: number) => void;
  onCheckpoint?: () => void;
  maxHeightClass?: string;
  transparent?: boolean;
  allowWebInteractId?: number;
}

function LiveCaptureVideo({ stream }: { stream: MediaStream }) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  useEffect(() => {
    const el = videoRef.current;
    if (el) {
      el.srcObject = stream;
      void el.play().catch(() => {});
    }
  }, [stream]);
  return (
    <video
      ref={videoRef}
      autoPlay
      muted
      playsInline
      className="w-full h-full object-contain bg-black"
    />
  );
}

export function OverlayPreviewCanvas({
  layers,
  width,
  height,
  language,
  testEvent,
  nowPlaying,
  queue,
  captureStream = null,
  interactive = false,
  selectedLayerId = -1,
  onSelectLayer,
  onMoveLayer,
  onResizeLayer,
  onCheckpoint,
  maxHeightClass = 'h-full',
  transparent = false,
  allowWebInteractId = -1,
}: OverlayPreviewCanvasProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const dragStateRef = useRef<{
    mode: 'move' | 'resize';
    id: number;
    startX: number;
    startY: number;
    origX: number;
    origY: number;
    origW: number;
    origH: number;
    rectW: number;
    rectH: number;
    moved: boolean;
  } | null>(null);

  const safeW = width > 0 ? width : 1080;
  const safeH = height > 0 ? height : 1920;
  const aspectRatio = `${safeW} / ${safeH}`;

  const handlePointerDown = (e: React.PointerEvent, layer: Layer) => {
    if (!interactive) return;
    e.stopPropagation();
    onSelectLayer?.(layer.id);
    if (layer.locked || !containerRef.current) return;
    const rect = containerRef.current.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    dragStateRef.current = {
      mode: 'move',
      id: layer.id,
      startX: e.clientX,
      startY: e.clientY,
      origX: layer.x,
      origY: layer.y,
      origW: layer.width,
      origH: layer.height,
      rectW: rect.width,
      rectH: rect.height,
      moved: false,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };

  const handleResizePointerDown = (e: React.PointerEvent, layer: Layer) => {
    if (!interactive || layer.locked || !containerRef.current || !onResizeLayer) return;
    e.stopPropagation();
    onSelectLayer?.(layer.id);
    const rect = containerRef.current.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    dragStateRef.current = {
      mode: 'resize',
      id: layer.id,
      startX: e.clientX,
      startY: e.clientY,
      origX: layer.x,
      origY: layer.y,
      origW: layer.width,
      origH: layer.height,
      rectW: rect.width,
      rectH: rect.height,
      moved: false,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    const d = dragStateRef.current;
    if (!d) return;
    const dx = (e.clientX - d.startX) / d.rectW;
    const dy = (e.clientY - d.startY) / d.rectH;
    if (!d.moved && (Math.abs(dx) > 0.004 || Math.abs(dy) > 0.004)) {
      d.moved = true;
      onCheckpoint?.();
    }
    if (d.mode === 'move' && onMoveLayer) {
      const nextX = Math.max(0, Math.min(0.96, d.origX + dx));
      const nextY = Math.max(0, Math.min(0.96, d.origY + dy));
      onMoveLayer(d.id, Number(nextX.toFixed(4)), Number(nextY.toFixed(4)));
    } else if (d.mode === 'resize' && onResizeLayer) {
      const nextW = Math.max(0.04, Math.min(1 - d.origX, d.origW + dx));
      const nextH = Math.max(0.03, Math.min(1 - d.origY, d.origH + dy));
      onResizeLayer(d.id, Number(nextW.toFixed(4)), Number(nextH.toFixed(4)));
    }
  };

  const handlePointerUp = () => {
    dragStateRef.current = null;
  };

  const visibleLayers = layers.filter(
    (l) => l.visible || l.type === 'Screen Capture' || l.type === 'Game Capture'
  );

  const renderLayerContent = (layer: Layer) => {
    const fontFamilyCss =
      layer.fontFamily && layer.fontFamily !== 'Default'
        ? layer.fontFamily
        : 'inherit';
    const textAlignCss: React.CSSProperties['textAlign'] =
      layer.textAlignment === 'Tengah'
        ? 'center'
        : layer.textAlignment === 'Kanan'
          ? 'right'
          : 'left';

    const shadowCss = layer.textOutline
      ? '0 0 2px #000, 0 0 2px #000'
      : layer.textShadow
        ? '1px 1px 4px rgba(0,0,0,0.9)'
        : undefined;

    const borderStyle: React.CSSProperties = {
      borderRadius: `${Math.max(0, Math.min(48, layer.cornerRadius))}px`,
      border:
        layer.borderWidth > 0
          ? `${Math.min(8, layer.borderWidth)}px solid ${layer.borderColor || '#E0B15A'}`
          : undefined,
    };

    switch (layer.type) {
      case 'Screen Capture':
      case 'Game Capture':
        if (captureStream) {
          return <LiveCaptureVideo stream={captureStream} />;
        }
        return (
          <div className="w-full h-full flex flex-col items-center justify-center bg-[#0F1622] text-slate-400 select-none px-2 text-center">
            <Monitor className="w-6 h-6 mb-1.5 opacity-60" />
            <span className="text-[10px] font-medium tracking-wide uppercase">
              {language === 'en' ? 'Screen Capture' : 'Capture Layar'}
            </span>
            <span className="text-[9px] text-slate-500 mt-0.5 font-mono">
              {safeW} × {safeH}
            </span>
          </div>
        );

      case 'Shape / Panel': {
        const isGradient = layer.imageFit === 'Gradient';
        return (
          <div
            className="w-full h-full"
            style={{
              ...borderStyle,
              background: isGradient
                ? `linear-gradient(135deg, ${layer.backgroundColor || '#1B2635'}, ${layer.gradientEndColor || '#334155'})`
                : layer.backgroundColor || '#1B2635',
            }}
          />
        );
      }

      case 'Text':
        return (
          <div
            className="w-full h-full flex items-center px-2 overflow-hidden"
            style={{
              ...borderStyle,
              justifyContent:
                layer.textAlignment === 'Tengah'
                  ? 'center'
                  : layer.textAlignment === 'Kanan'
                    ? 'flex-end'
                    : 'flex-start',
              color: layer.textColor || '#FFFFFF',
              fontFamily: fontFamilyCss,
              fontWeight: layer.textBold ? 700 : 400,
              textAlign: textAlignCss,
              textShadow: shadowCss,
              fontSize: `clamp(9px, ${Math.max(10, layer.textSize * 0.72)}px, 28px)`,
              backgroundColor:
                layer.backgroundColor && layer.backgroundColor !== '#101827'
                  ? layer.backgroundColor
                  : 'transparent',
            }}
          >
            <span className="truncate">{layer.detail || 'Your text'}</span>
          </div>
        );

      case 'Running Text': {
        const sep = layer.marqueeSeparator || ' • ';
        const text = (layer.detail || '')
          .split('\n')
          .map((s) => s.trim())
          .filter(Boolean)
          .join(sep) || 'GEOZEN • RUNNING TEXT';
        const reverse = layer.scrollDirection === 'Kanan ke kiri';
        const duration = Math.max(4, Math.min(24, 360 / Math.max(15, layer.scrollSpeed || 35)));
        return (
          <div
            className="w-full h-full flex items-center overflow-hidden px-1 bg-black/45"
            style={{
              ...borderStyle,
              color: layer.textColor || '#E0B15A',
              fontFamily: fontFamilyCss,
              fontWeight: layer.textBold ? 700 : 500,
              textShadow: shadowCss,
              fontSize: `clamp(8px, ${Math.max(9, layer.textSize * 0.62)}px, 18px)`,
            }}
          >
            <div
              className={`whitespace-nowrap ${reverse ? 'animate-marquee-rtl' : 'animate-marquee-ltr'}`}
              style={{ animationDuration: `${duration}s` }}
            >
              {text}
            </div>
          </div>
        );
      }

      case 'LIVE Alert': {
        const hasEvent = testEvent && !testEvent.startsWith('Belum') && !testEvent.startsWith('No ');
        const display = hasEvent
          ? testEvent
          : (layer.alertMessageTemplate || '{username} • {event}')
              .replace('{username}', '@viewer')
              .replace('{event}', 'GIFT Rose')
              .replace('{comment}', 'Halo GEOZEN!');
        return (
          <div
            className="w-full h-full flex items-center justify-center px-2 text-center overflow-hidden"
            style={{
              ...borderStyle,
              backgroundColor: layer.backgroundColor || 'rgba(16,24,39,0.88)',
              border:
                layer.borderWidth > 0
                  ? `${Math.min(6, layer.borderWidth)}px solid ${layer.borderColor || '#E0B15A'}`
                  : '1px solid rgba(224,177,90,0.45)',
              color: layer.textColor || '#FFFFFF',
              fontWeight: layer.textBold ? 700 : 600,
              fontSize: `clamp(8px, ${Math.max(9, layer.textSize * 0.56)}px, 15px)`,
            }}
          >
            <span className="truncate">{display}</span>
          </div>
        );
      }

      case 'Music Widget': {
        const accent = layer.musicAccentColor || '#1DB954';
        const style = layer.musicStyle || 'Spotify';
        const title = nowPlaying?.title || (language === 'en' ? 'Song title' : 'Judul lagu');
        const artist = nowPlaying?.artist || (language === 'en' ? 'Artist name' : 'Nama artis');
        const requester = nowPlaying?.requester || 'viewer';
        const isMinimal = style === 'Minimal' || style === 'Ticker' || style === 'Cover Only';
        const CoverIcon = style === 'Vinyl' ? Disc3 : style === 'Waveform' ? BarChart2 : Music2;

        return (
          <div
            className="w-full h-full flex items-center gap-2 px-2 py-1 overflow-hidden"
            style={{
              borderRadius: '10px',
              backgroundColor: isMinimal
                ? 'transparent'
                : style === 'Glass'
                  ? 'rgba(18, 24, 34, 0.65)'
                  : 'rgba(16, 22, 31, 0.92)',
              border: style === 'Neon' ? `1px solid ${accent}` : isMinimal ? undefined : '1px solid rgba(255,255,255,0.08)',
            }}
          >
            {layer.musicShowCover && (
              <div
                className="shrink-0 w-7 h-7 rounded-md flex items-center justify-center text-white"
                style={{ backgroundColor: accent }}
              >
                <CoverIcon className="w-4 h-4" />
              </div>
            )}
            {style !== 'Cover Only' && (
              <div className="min-w-0 flex-1 leading-tight">
                {layer.musicShowTitle && (
                  <div className="text-[10px] font-semibold text-white truncate">{title}</div>
                )}
                {layer.musicShowArtist && (
                  <div className="text-[8px] text-slate-300 truncate">{artist}</div>
                )}
                {layer.musicShowRequester && (
                  <div className="text-[8px] truncate" style={{ color: accent }}>
                    {language === 'en' ? `Req: ${requester}` : `Diminta: ${requester}`}
                  </div>
                )}
                {layer.musicShowProgress && (
                  <div className="w-full h-1 bg-white/15 rounded-full mt-1 overflow-hidden">
                    <div className="h-full w-2/5 rounded-full" style={{ backgroundColor: accent }} />
                  </div>
                )}
                {layer.musicQueueCount > 0 && queue.length > 0 && (
                  <div className="text-[7px] text-slate-400 truncate mt-0.5">
                    {queue
                      .slice(0, layer.musicQueueCount)
                      .map((q, i) => `${i + 1}. ${q.title}`)
                      .join(' · ')}
                  </div>
                )}
              </div>
            )}
          </div>
        );
      }

      case 'Image / Logo': {
        const hasImage =
          layer.detail.startsWith('data:image/') ||
          layer.detail.startsWith('blob:') ||
          isValidHttpsSourceUrl(layer.detail);
        if (hasImage) {
          return (
            <div className="w-full h-full overflow-hidden" style={borderStyle}>
              <img
                src={layer.detail}
                alt="Overlay logo"
                referrerPolicy="no-referrer"
                className={`w-full h-full ${
                  layer.imageFit === 'Fill' || layer.imageFit === 'Crop'
                    ? 'object-cover'
                    : 'object-contain'
                }`}
              />
            </div>
          );
        }
        return (
          <div
            className="w-full h-full flex flex-col items-center justify-center bg-[#121926]/90 text-amber-300 border border-dashed border-amber-400/50 rounded-md px-1"
            style={borderStyle}
          >
            <ImageIcon className="w-4 h-4 opacity-80" />
            <span className="text-[8px] mt-0.5 font-medium truncate max-w-full">
              {language === 'en' ? 'IMAGE / LOGO' : 'GAMBAR / LOGO'}
            </span>
          </div>
        );
      }

      case 'Browser Source': {
        if (isValidHttpsSourceUrl(layer.detail)) {
          const isWebInteractive = allowWebInteractId === layer.id;
          return (
            <div className="w-full h-full overflow-hidden relative" style={transparent ? undefined : borderStyle}>
              <iframe
                key={`${layer.id}-${layer.browserReloadToken}`}
                src={layer.detail}
                title={`Browser Source ${layer.id}`}
                allow="autoplay; encrypted-media; picture-in-picture; fullscreen; clipboard-write"
                referrerPolicy="no-referrer-when-downgrade"
                className={`w-full h-full border-0 ${isWebInteractive ? 'pointer-events-auto' : 'pointer-events-none'}`}
                style={{
                  backgroundColor: layer.webTransparentBackground ? 'transparent' : '#0B0F16',
                }}
              />
              {!transparent && (
                <div className="absolute bottom-0.5 right-1 text-[7px] font-mono bg-black/70 text-amber-300 px-1 rounded pointer-events-none">
                  {isWebInteractive ? 'INTERACT' : 'WEB'}
                </div>
              )}
            </div>
          );
        }
        if (transparent) return null;
        return (
          <div className="w-full h-full flex flex-col items-center justify-center bg-[#121926]/90 text-amber-300 border border-dashed border-amber-400/50 rounded-md px-1">
            <Globe className="w-4 h-4 opacity-80" />
            <span className="text-[8px] mt-0.5 font-medium">WEB SOURCE</span>
          </div>
        );
      }

      default:
        return (
          <div className="w-full h-full flex items-center justify-center bg-[#121926]/85 border border-white/15 rounded text-[9px] text-slate-300">
            {layer.type}
          </div>
        );
    }
  };

  return (
    <div
      className={`w-full flex items-center justify-center overflow-hidden ${
        transparent
          ? 'bg-transparent p-0'
          : 'bg-[#070A10] rounded-lg border border-slate-800/80 p-3'
      } ${maxHeightClass}`}
    >
      <div
        ref={containerRef}
        className={`relative overflow-hidden max-w-full max-h-full ${
          transparent ? 'bg-transparent' : 'bg-[#131C2B] rounded shadow-lg'
        }`}
        style={{
          aspectRatio,
          height: safeH >= safeW ? '100%' : undefined,
          width: safeW > safeH ? '100%' : undefined,
        }}
        onClick={() => interactive && onSelectLayer?.(-1)}
      >
        {visibleLayers.length === 0 ? (
          <div className="w-full h-full flex items-center justify-center text-[11px] text-slate-400 px-4 text-center">
            {language === 'en'
              ? 'No visible overlay layers'
              : 'Belum ada layer overlay yang terlihat'}
          </div>
        ) : (
          visibleLayers.map((layer) => {
            const isSelected = interactive && selectedLayerId === layer.id;
            const isCapture = layer.type === 'Screen Capture' || layer.type === 'Game Capture';
            return (
              <div
                key={layer.id}
                onPointerDown={(e) => handlePointerDown(e, layer)}
                onPointerMove={handlePointerMove}
                onPointerUp={handlePointerUp}
                onPointerCancel={handlePointerUp}
                onClick={(e) => {
                  if (interactive) {
                    e.stopPropagation();
                    onSelectLayer?.(layer.id);
                  }
                }}
                className={`absolute ${interactive ? (layer.locked ? 'cursor-not-allowed' : 'cursor-move touch-none') : ''}`}
                style={{
                  left: `${Math.max(0, Math.min(0.98, layer.x)) * 100}%`,
                  top: `${Math.max(0, Math.min(0.98, layer.y)) * 100}%`,
                  width: `${Math.max(0.02, Math.min(1, layer.width)) * 100}%`,
                  height: `${Math.max(0.02, Math.min(1, layer.height)) * 100}%`,
                  opacity: Math.max(0, Math.min(1, layer.opacity)),
                  transform: `rotate(${layer.rotation}deg) scale(${Math.max(0.1, Math.min(4, layer.scale))})`,
                  transformOrigin: 'center center',
                  zIndex: isCapture ? 1 : 2,
                  outline: isSelected
                    ? '2px solid var(--geo-accent, #E0B15A)'
                    : interactive && !isCapture
                      ? '1px dashed rgba(255,255,255,0.2)'
                      : 'none',
                }}
              >
                {renderLayerContent(layer)}
                {isSelected && !layer.locked && onResizeLayer && (
                  <div
                    role="presentation"
                    onPointerDown={(e) => handleResizePointerDown(e, layer)}
                    onPointerMove={handlePointerMove}
                    onPointerUp={handlePointerUp}
                    onPointerCancel={handlePointerUp}
                    title={language === 'en' ? 'Drag to resize' : 'Seret untuk ubah ukuran'}
                    className="absolute -right-1.5 -bottom-1.5 w-3.5 h-3.5 rounded-sm bg-[var(--geo-accent,#E0B15A)] border border-[#070A10] cursor-nwse-resize shadow-md touch-none"
                  />
                )}
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
