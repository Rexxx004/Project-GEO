import React, { useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import {
  Clock,
  Instagram,
  MessageCircle,
  Music,
  Radio,
  Share2,
  Sparkles,
  Trophy,
  Tv,
  Youtube,
} from 'lucide-react';
import { Layer, LiveChatMessage, SongRequest } from '../types';
import { formatDuration } from '../lib/alertSound';
import { GameCapturePreviewSvg } from './GeozenIcons';

interface LayerRendererProps {
  layer: Layer;
  testEvent: string;
  nowPlaying?: SongRequest | null;
  queueCount?: number;
  compactScale?: number;
  screenStream?: MediaStream | null;
  cameraStream?: MediaStream | null;
  musicProgress?: number; // 0..1
  micLevel?: number; // 0..1
  elapsedSeconds?: number;
  chatMessages?: LiveChatMessage[];
}

function LiveVideoSurface({
  stream,
  fitMode,
  mirror,
}: {
  stream: MediaStream;
  fitMode: string;
  mirror?: boolean;
}) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  useEffect(() => {
    const el = videoRef.current;
    if (!el) return;
    el.srcObject = stream;
    void el.play().catch(() => {});
    return () => {
      el.srcObject = null;
    };
  }, [stream]);

  return (
    <video
      ref={videoRef}
      muted
      playsInline
      autoPlay
      className={`w-full h-full ${fitMode === 'Fill' || fitMode === 'Crop' ? 'object-cover' : 'object-contain'}`}
      style={mirror ? { transform: 'scaleX(-1)' } : undefined}
    />
  );
}

function QrLayerView({
  payload,
  label,
  bgColor,
  fgColor,
  compactScale,
}: {
  payload: string;
  label: string;
  bgColor: string;
  fgColor: string;
  compactScale: number;
}) {
  const [dataUrl, setDataUrl] = useState('');
  useEffect(() => {
    let active = true;
    const content = payload.trim() || 'https://saweria.co/';
    QRCode.toDataURL(content, {
      margin: 1,
      width: 240,
      color: { dark: fgColor || '#0B0F16', light: bgColor || '#FFFFFF' },
    })
      .then((url) => {
        if (active) setDataUrl(url);
      })
      .catch(() => {
        if (active) setDataUrl('');
      });
    return () => {
      active = false;
    };
  }, [payload, bgColor, fgColor]);

  return (
    <div
      className="w-full h-full flex flex-col items-center justify-center p-1.5 rounded-lg"
      style={{ backgroundColor: bgColor || '#FFFFFF' }}
    >
      {dataUrl ? (
        <img
          src={dataUrl}
          alt={label}
          draggable={false}
          className="w-full flex-1 min-h-0 object-contain"
        />
      ) : (
        <div className="flex-1 flex items-center justify-center text-[8px] text-[#0B0F16]">
          QR
        </div>
      )}
      {label && compactScale >= 0.45 && (
        <p
          className="font-extrabold truncate w-full text-center mt-0.5 leading-none"
          style={{
            color: fgColor || '#0B0F16',
            fontSize: `${Math.max(5, 8.5 * compactScale)}px`,
          }}
        >
          {label}
        </p>
      )}
    </div>
  );
}

function StreamTimerView({
  mode,
  durationSeconds,
  prefix,
  elapsedSeconds,
  textColor,
  compactScale,
}: {
  mode: 'uptime' | 'countdown' | 'clock';
  durationSeconds: number;
  prefix: string;
  elapsedSeconds: number;
  textColor: string;
  compactScale: number;
}) {
  const [clockText, setClockText] = useState(() =>
    new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
  );

  useEffect(() => {
    if (mode !== 'clock') return;
    const t = window.setInterval(() => {
      setClockText(
        new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
      );
    }, 1000);
    return () => window.clearInterval(t);
  }, [mode]);

  const shown =
    mode === 'clock'
      ? clockText
      : mode === 'countdown'
        ? formatDuration(Math.max(0, durationSeconds - elapsedSeconds))
        : formatDuration(elapsedSeconds);

  return (
    <div className="w-full h-full bg-[#0B0F16]/85 border border-[#E0B15A]/50 rounded-lg px-2 flex items-center justify-center gap-1.5">
      {mode === 'clock' ? (
        <Clock
          className="text-[#E0B15A] shrink-0"
          style={{ width: Math.max(8, 12 * compactScale), height: Math.max(8, 12 * compactScale) }}
        />
      ) : (
        <Radio
          className="text-[#FF8585] shrink-0"
          style={{ width: Math.max(8, 12 * compactScale), height: Math.max(8, 12 * compactScale) }}
        />
      )}
      <span
        className="font-bold tracking-wider uppercase text-[#E0B15A] truncate"
        style={{ fontSize: `${Math.max(5, 8 * compactScale)}px` }}
      >
        {prefix || (mode === 'clock' ? 'TIME' : mode === 'countdown' ? 'TIMER' : 'LIVE')}
      </span>
      <span
        className="font-extrabold tabular-nums truncate"
        style={{
          color: textColor || '#FFFFFF',
          fontSize: `${Math.max(6, 11 * compactScale)}px`,
        }}
      >
        {shown}
      </span>
    </div>
  );
}

export function LayerRenderer({
  layer,
  testEvent,
  nowPlaying = null,
  queueCount = 0,
  compactScale = 1,
  screenStream = null,
  cameraStream = null,
  musicProgress = 0,
  micLevel = 0,
  elapsedSeconds = 0,
  chatMessages = [],
}: LayerRendererProps) {
  switch (layer.type) {
    case 'Background': {
      const bg =
        layer.imageFit === 'Gradient'
          ? `linear-gradient(135deg, ${layer.backgroundColor}, ${layer.gradientEndColor})`
          : layer.backgroundColor;
      return <div className="w-full h-full" style={{ background: bg }} />;
    }
    case 'Screen Capture':
    case 'Game Capture':
      if (screenStream && screenStream.getVideoTracks().some((t) => t.readyState === 'live')) {
        return <LiveVideoSurface stream={screenStream} fitMode={layer.captureFitMode} />;
      }
      return <GameCapturePreviewSvg fitMode={layer.captureFitMode} />;
    case 'Camera':
      if (cameraStream && cameraStream.getVideoTracks().some((t) => t.readyState === 'live')) {
        return (
          <LiveVideoSurface
            stream={cameraStream}
            fitMode="Fill"
            mirror={layer.cameraMirror && layer.cameraFacing === 'Front'}
          />
        );
      }
      return (
        <div className="w-full h-full bg-[#111827]/90 flex flex-col items-center justify-center p-1.5 text-center border border-white/10">
          <p
            className="font-bold text-[#E0B15A] leading-tight"
            style={{ fontSize: `${Math.max(6, 9 * compactScale)}px` }}
          >
            CAMERA
          </p>
          {compactScale >= 0.65 && (
            <p className="text-[7px] text-white/70">
              {layer.cameraFacing} · {layer.cameraShape}
            </p>
          )}
        </div>
      );
    case 'Browser Source':
      if (layer.detail.startsWith('https://')) {
        if (compactScale < 0.75) {
          return (
            <div className="w-full h-full bg-[#111827]/85 flex flex-col items-center justify-center p-1 text-center">
              <p className="text-[7px] font-bold text-[#E0B15A]">WEB</p>
              <p className="text-[6px] text-white/70 truncate w-full px-1">
                {layer.detail.replace(/^https:\/\//, '')}
              </p>
            </div>
          );
        }
        return (
          <iframe
            src={layer.detail}
            title="Browser Source"
            sandbox="allow-scripts allow-same-origin"
            className="w-full h-full border-0 bg-transparent pointer-events-none"
          />
        );
      }
      return (
        <div className="w-full h-full bg-[#111827]/85 flex flex-col items-center justify-center p-1.5 text-center">
          <p
            className="font-bold text-[#E0B15A]"
            style={{ fontSize: `${Math.max(6, 9 * compactScale)}px` }}
          >
            BROWSER SOURCE
          </p>
          {compactScale >= 0.7 && (
            <p className="text-[8px] text-white/75">Masukkan URL HTTPS di pengaturan.</p>
          )}
        </div>
      );
    case 'Image / Logo':
      if (layer.detail.startsWith('data:') || layer.detail.startsWith('blob:')) {
        return (
          <img
            src={layer.detail}
            alt="Overlay"
            draggable={false}
            className={`w-full h-full ${
              layer.imageFit === 'Fill' || layer.imageFit === 'Crop'
                ? 'object-cover'
                : 'object-contain'
            }`}
          />
        );
      }
      return (
        <div className="w-full h-full bg-[#111827]/85 flex flex-col items-center justify-center p-1.5 text-center">
          <p
            className="font-bold text-[#E0B15A]"
            style={{ fontSize: `${Math.max(6, 9 * compactScale)}px` }}
          >
            IMAGE / LOGO
          </p>
          {compactScale >= 0.7 && (
            <p className="text-[8px] text-white/75">Pilih gambar melalui pengaturan.</p>
          )}
        </div>
      );
    case 'Text':
      return (
        <div
          className="w-full h-full px-1.5 py-0.5 overflow-hidden leading-snug flex items-center"
          style={{
            backgroundColor: layer.textBgEnabled ? layer.textBgColor || '#101827' : 'transparent',
            justifyContent:
              layer.textAlignment === 'Tengah'
                ? 'center'
                : layer.textAlignment === 'Kanan'
                  ? 'flex-end'
                  : 'flex-start',
          }}
        >
          <span
            className="line-clamp-3 w-full"
            style={{
              color: layer.textColor,
              fontSize: `${Math.max(7, Math.min(48, layer.textSize * 0.6 * compactScale))}px`,
              fontWeight: layer.textBold ? 700 : 400,
              fontFamily:
                layer.fontFamily === 'Serif'
                  ? 'Georgia, serif'
                  : layer.fontFamily === 'Monospace'
                    ? 'var(--font-mono)'
                    : 'var(--font-sans)',
              textAlign:
                layer.textAlignment === 'Tengah'
                  ? 'center'
                  : layer.textAlignment === 'Kanan'
                    ? 'right'
                    : 'left',
              textShadow: layer.textShadow ? '0 2px 6px rgba(0,0,0,0.85)' : undefined,
              WebkitTextStroke: layer.textOutline ? '0.6px rgba(0,0,0,0.9)' : undefined,
            }}
          >
            {layer.detail || 'Your text'}
          </span>
        </div>
      );
    case 'Running Text': {
      const separator = layer.marqueeSeparator || ' • ';
      const text =
        layer.detail
          .split('\n')
          .map((s) => s.trim())
          .filter(Boolean)
          .join(separator) || 'GEOZEN • RUNNING TEXT';
      const duration = Math.max(2, Math.min(30, 30 / Math.max(1, layer.scrollSpeed / 3)));
      const animName =
        layer.scrollDirection === 'Kanan ke kiri'
          ? 'marquee-rtl'
          : layer.scrollDirection === 'Atas ke bawah'
            ? 'marquee-ttb'
            : layer.scrollDirection === 'Bawah ke atas'
              ? 'marquee-btt'
              : layer.scrollDirection === 'Diam'
                ? 'none'
                : 'marquee-ltr';
      return (
        <div
          className="w-full h-full flex items-center overflow-hidden px-1.5"
          style={{
            backgroundColor: layer.textBgEnabled
              ? layer.textBgColor || '#101827'
              : 'rgba(16, 24, 39, 0.78)',
          }}
        >
          <div
            className="whitespace-nowrap"
            style={{
              color: layer.textColor,
              fontSize: `${Math.max(7, Math.min(32, layer.textSize * 0.6 * compactScale))}px`,
              fontWeight: layer.textBold ? 700 : 400,
              fontFamily:
                layer.fontFamily === 'Serif'
                  ? 'Georgia, serif'
                  : layer.fontFamily === 'Monospace'
                    ? 'var(--font-mono)'
                    : 'var(--font-sans)',
              animation:
                animName === 'none' ? undefined : `${animName} ${duration}s linear infinite`,
            }}
          >
            {text}
          </div>
        </div>
      );
    }
    case 'LIVE Alert': {
      const enabledCount = [
        layer.eventGift,
        layer.eventFollow,
        layer.eventLike,
        layer.eventShare,
        layer.eventComment,
        layer.eventJoin,
        layer.eventGiftCombo,
        layer.eventSubscribe,
        layer.eventQuestion,
        layer.eventEmote,
        layer.eventGoal,
        layer.eventFanClub,
        layer.eventBattle,
      ].filter(Boolean).length;
      const sampleEvent = layer.eventGift
        ? 'Gift'
        : layer.eventFollow
          ? 'Follower baru'
          : layer.eventLike
            ? 'Like'
            : 'Event';
      const simType = testEvent.split(' •')[0].trim().toUpperCase();
      const hasSim = Boolean(testEvent && testEvent !== 'Belum ada event uji.');
      const message = hasSim
        ? testEvent
        : layer.alertMessageTemplate
            .replace('{username}', 'Viewer')
            .replace('{event}', sampleEvent)
            .replace('{gift}', 'Rose')
            .replace('{coins}', '1')
            .replace('{comment}', 'Halo GEOZEN!')
            .replace('{count}', '5')
            .replace('{question}', 'Bisa mabar?')
            .replace('{goal}', 'Target LIVE');
      return (
        <div className="w-full h-full bg-[#101827]/92 border border-[#E0B15A]/40 rounded-lg px-2 py-1 flex flex-col justify-center">
          <p
            className="font-bold text-[#E0B15A] leading-none flex items-center gap-1"
            style={{ fontSize: `${Math.max(5, 7 * compactScale)}px` }}
          >
            <Sparkles style={{ width: Math.max(6, 9 * compactScale), height: Math.max(6, 9 * compactScale) }} />
            <span>LIVE ALERT · {hasSim ? simType : 'READY'}</span>
          </p>
          <p
            className="font-bold text-white line-clamp-2 mt-0.5 leading-tight"
            style={{ fontSize: `${Math.max(6, 10 * compactScale)}px` }}
          >
            {message}
          </p>
          {compactScale >= 0.7 && (
            <p className="text-[7px] text-[#929DB0] tabular-nums mt-0.5">
              {enabledCount} event aktif{layer.alertSoundEnabled ? ' · SFX ON' : ''}
            </p>
          )}
        </div>
      );
    }
    case 'Music Widget': {
      const isCompact = layer.musicStyle === 'Compact' || compactScale < 0.75;
      const title = nowPlaying?.title || layer.detail || 'Midnight City';
      const artist = nowPlaying?.artist || "M83 · Hurry Up, We're Dreaming";
      const requester = nowPlaying?.requester || '@viewer';
      const coverSize = Math.round((isCompact ? 26 : 38) * Math.max(0.65, compactScale));
      const pct = nowPlaying ? Math.round(Math.max(0, Math.min(1, musicProgress)) * 100) : 42;
      return (
        <div
          className="w-full h-full bg-[#12171F]/95 border border-white/10 px-2 py-1 flex items-center gap-1.5"
          style={{ borderRadius: isCompact ? '8px' : '14px' }}
        >
          {layer.musicShowCover && (
            <div
              className="rounded-lg flex items-center justify-center shrink-0"
              style={{
                width: coverSize,
                height: coverSize,
                background: `linear-gradient(135deg, ${layer.musicAccentColor}, #26364D)`,
              }}
            >
              <Music
                className="text-white"
                style={{ width: Math.round(coverSize * 0.52), height: Math.round(coverSize * 0.52) }}
              />
            </div>
          )}
          <div className="min-w-0 flex-1">
            <p
              className="font-bold tracking-wider leading-none"
              style={{
                color: layer.musicAccentColor,
                fontSize: `${Math.max(5, 7 * compactScale)}px`,
              }}
            >
              {nowPlaying ? 'NOW PLAYING' : 'NOW PLAYING · DEMO'}
            </p>
            {layer.musicShowTitle && (
              <p
                className="font-bold text-white truncate leading-tight mt-0.5"
                style={{ fontSize: `${Math.max(6, (isCompact ? 9 : 11) * compactScale)}px` }}
              >
                {title}
              </p>
            )}
            {layer.musicShowArtist && compactScale >= 0.55 && (
              <p
                className="text-white/70 truncate leading-tight"
                style={{ fontSize: `${Math.max(5, 8 * compactScale)}px` }}
              >
                {artist}
              </p>
            )}
            {layer.musicShowRequester && compactScale >= 0.7 && (
              <p className="text-[7px] text-[#929DB0] truncate tabular-nums">
                Requested by {requester}
                {queueCount > 0 ? ` · +${queueCount} queue` : ''}
              </p>
            )}
            {layer.musicShowProgress && (
              <div className="w-full h-1 bg-white/20 rounded-full mt-1 overflow-hidden">
                <div
                  className="h-full rounded-full transition-all"
                  style={{ width: `${pct}%`, backgroundColor: layer.musicAccentColor }}
                />
              </div>
            )}
          </div>
        </div>
      );
    }
    case 'Goal Bar': {
      const target = Math.max(1, layer.goalTarget || 100);
      const current = Math.max(0, layer.goalCurrent || 0);
      const pct = Math.min(100, Math.round((current / target) * 100));
      return (
        <div className="w-full h-full bg-[#0B0F16]/88 border border-white/15 rounded-xl px-2.5 py-1.5 flex flex-col justify-center gap-1">
          <div className="flex items-center justify-between gap-2">
            <span
              className="font-bold text-white flex items-center gap-1 truncate"
              style={{ fontSize: `${Math.max(6, 10 * compactScale)}px` }}
            >
              <Trophy
                className="shrink-0"
                style={{
                  color: layer.goalColor || '#E0B15A',
                  width: Math.max(7, 11 * compactScale),
                  height: Math.max(7, 11 * compactScale),
                }}
              />
              <span className="truncate">{layer.goalLabel || 'Goal'}</span>
            </span>
            <span
              className="font-extrabold tabular-nums shrink-0"
              style={{
                color: layer.goalColor || '#E0B15A',
                fontSize: `${Math.max(6, 10 * compactScale)}px`,
              }}
            >
              {current}/{target} {compactScale >= 0.7 ? layer.goalUnit : ''} ({pct}%)
            </span>
          </div>
          <div className="w-full h-2 bg-white/15 rounded-full overflow-hidden">
            <div
              className="h-full rounded-full transition-all duration-300"
              style={{
                width: `${pct}%`,
                background: `linear-gradient(90deg, ${layer.goalColor || '#E0B15A'}, #F3D18A)`,
              }}
            />
          </div>
        </div>
      );
    }
    case 'Stream Timer':
      return (
        <StreamTimerView
          mode={layer.timerMode}
          durationSeconds={layer.timerDurationSeconds}
          prefix={layer.timerPrefix}
          elapsedSeconds={elapsedSeconds}
          textColor={layer.textColor}
          compactScale={compactScale}
        />
      );
    case 'Live Chat': {
      const fallbackMsgs: LiveChatMessage[] = [
        { id: 'd1', sender: 'Raka', text: 'Gas push rank bang!', kind: 'comment', timestamp: 0 },
        { id: 'd2', sender: 'Dina', text: 'Kirim Rose x5', kind: 'gift', timestamp: 0 },
        { id: 'd3', sender: 'Fajar', text: 'Mulai mengikuti', kind: 'follow', timestamp: 0 },
      ];
      const shown = (chatMessages.length > 0 ? chatMessages : fallbackMsgs).slice(
        -Math.max(1, layer.chatMaxMessages || 5)
      );
      return (
        <div
          className="w-full h-full rounded-xl p-2 flex flex-col justify-end gap-1 overflow-hidden border border-white/10"
          style={{ backgroundColor: `rgba(11, 15, 22, ${Math.max(0.1, Math.min(1, layer.chatBgOpacity))})` }}
        >
          <div className="flex items-center gap-1 text-[#E0B15A] mb-auto opacity-85">
            <MessageCircle style={{ width: Math.max(7, 10 * compactScale), height: Math.max(7, 10 * compactScale) }} />
            <span
              className="font-bold tracking-wider"
              style={{ fontSize: `${Math.max(5, 7 * compactScale)}px` }}
            >
              LIVE CHAT {chatMessages.length === 0 ? '· DEMO' : ''}
            </span>
          </div>
          {shown.map((msg) => (
            <div
              key={msg.id}
              className="leading-snug truncate"
              style={{ fontSize: `${Math.max(6, 9.5 * compactScale)}px` }}
            >
              {layer.chatShowBadges && (
                <span
                  className="inline-block mr-1 px-1 rounded text-[0.75em] font-bold uppercase align-middle"
                  style={{
                    backgroundColor:
                      msg.kind === 'gift'
                        ? '#E0B15A'
                        : msg.kind === 'follow'
                          ? '#80D6A2'
                          : 'rgba(255,255,255,0.16)',
                    color: msg.kind === 'gift' || msg.kind === 'follow' ? '#0B0F16' : '#FFFFFF',
                  }}
                >
                  {msg.kind === 'comment' ? 'CHAT' : msg.kind}
                </span>
              )}
              <span className="font-bold text-[#F3D18A]">{msg.sender}: </span>
              <span className="text-white/90">{msg.text}</span>
            </div>
          ))}
        </div>
      );
    }
    case 'Social Badge': {
      const Icon =
        layer.socialPlatform === 'Instagram'
          ? Instagram
          : layer.socialPlatform === 'YouTube'
            ? Youtube
            : layer.socialPlatform === 'Discord'
              ? MessageCircle
              : layer.socialPlatform === 'Saweria'
                ? Share2
                : Tv;
      return (
        <div className="w-full h-full bg-[#0B0F16]/90 border border-white/15 rounded-xl px-2.5 py-1 flex items-center gap-2 overflow-hidden">
          <div
            className="rounded-lg flex items-center justify-center shrink-0"
            style={{
              width: Math.max(16, 26 * compactScale),
              height: Math.max(16, 26 * compactScale),
              backgroundColor: layer.socialAccentColor || '#E0B15A',
            }}
          >
            <Icon
              className="text-[#0B0F16]"
              style={{ width: Math.max(9, 14 * compactScale), height: Math.max(9, 14 * compactScale) }}
            />
          </div>
          <div className="min-w-0 flex-1">
            <p
              className="font-extrabold text-white truncate leading-tight"
              style={{ fontSize: `${Math.max(6, 10 * compactScale)}px` }}
            >
              {layer.socialHandle || '@geozen.live'}
            </p>
            {compactScale >= 0.55 && (
              <p
                className="text-[#929DB0] truncate leading-tight"
                style={{ fontSize: `${Math.max(5, 8 * compactScale)}px` }}
              >
                {layer.socialSubtitle || layer.socialPlatform}
              </p>
            )}
          </div>
        </div>
      );
    }
    case 'QR Code':
      return (
        <QrLayerView
          payload={layer.qrPayload}
          label={layer.qrLabel}
          bgColor={layer.qrBgColor}
          fgColor={layer.qrFgColor}
          compactScale={compactScale}
        />
      );
    case 'Frame Border': {
      const color =
        layer.frameStyle === 'Cyber Blue'
          ? '#38BDF8'
          : layer.frameStyle === 'Minimal'
            ? 'rgba(255,255,255,0.65)'
            : '#E0B15A';
      const thickness = Math.max(2, Math.min(12, layer.frameThickness || 4)) * Math.max(0.5, compactScale);
      const cornerLen = Math.round(28 * Math.max(0.45, compactScale));
      return (
        <div
          className="w-full h-full pointer-events-none relative"
          style={{
            boxShadow:
              layer.frameStyle === 'Minimal' ? undefined : `inset 0 0 0 ${Math.max(1, thickness * 0.45)}px ${color}66`,
          }}
        >
          <span
            className="absolute top-0 left-0"
            style={{ width: cornerLen, height: cornerLen, borderTop: `${thickness}px solid ${color}`, borderLeft: `${thickness}px solid ${color}` }}
          />
          <span
            className="absolute top-0 right-0"
            style={{ width: cornerLen, height: cornerLen, borderTop: `${thickness}px solid ${color}`, borderRight: `${thickness}px solid ${color}` }}
          />
          <span
            className="absolute bottom-0 left-0"
            style={{ width: cornerLen, height: cornerLen, borderBottom: `${thickness}px solid ${color}`, borderLeft: `${thickness}px solid ${color}` }}
          />
          <span
            className="absolute bottom-0 right-0"
            style={{ width: cornerLen, height: cornerLen, borderBottom: `${thickness}px solid ${color}`, borderRight: `${thickness}px solid ${color}` }}
          />
        </div>
      );
    }
    case 'Audio Visualizer': {
      const count = Math.max(6, Math.min(28, layer.visualizerBars || 16));
      const baseLevel = Math.max(0.18, micLevel);
      return (
        <div className="w-full h-full bg-[#0B0F16]/65 rounded-lg px-2 py-1 flex items-end justify-between gap-0.5 overflow-hidden">
          {Array.from({ length: count }).map((_, i) => {
            const wave = Math.abs(Math.sin((i + 1) * 0.85 + elapsedSeconds * 3));
            const hPct = Math.max(12, Math.min(100, Math.round((0.25 + wave * 0.75) * baseLevel * 100)));
            return (
              <div
                key={i}
                className="flex-1 rounded-full transition-all duration-150"
                style={{
                  height: `${layer.visualizerStyle === 'Pulse' ? Math.max(20, hPct * 0.8) : hPct}%`,
                  alignSelf: layer.visualizerStyle === 'Mirror' ? 'center' : 'flex-end',
                  backgroundColor: layer.visualizerColor || '#E0B15A',
                }}
              />
            );
          })}
        </div>
      );
    }
    default:
      return (
        <div className="w-full h-full bg-[#111827]/85 flex items-center justify-center text-[9px] text-[#E0B15A]">
          {layer.type}
        </div>
      );
  }
}
