import React, { useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import {
  Camera,
  Circle,
  Download,
  Maximize2,
  Minimize2,
  MonitorUp,
  PictureInPicture2,
  Square,
} from 'lucide-react';
import {
  LanguageCode,
  Layer,
  LiveChatMessage,
  SongRequest,
} from '../types';
import { formatDuration } from '../lib/alertSound';

interface LiveOutputStageProps {
  language: LanguageCode;
  width: number;
  height: number;
  fps: number;
  layers: Layer[];
  testEvent: string;
  nowPlaying: SongRequest | null;
  queueCount: number;
  screenStream: MediaStream | null;
  cameraStream: MediaStream | null;
  micStream: MediaStream | null;
  micLevel: number;
  musicProgress: number;
  elapsedSeconds: number;
  chatMessages: LiveChatMessage[];
  fullscreen: boolean;
  onFullscreenChange: (open: boolean) => void;
  onRecordingChange?: (recording: boolean, savedClip?: boolean) => void;
  onToast: (msg: string) => void;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const radius = Math.max(0, Math.min(r, w / 2, h / 2));
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
}

function drawVideoCoverOrFit(
  ctx: CanvasRenderingContext2D,
  video: HTMLVideoElement,
  dx: number,
  dy: number,
  dw: number,
  dh: number,
  mode: 'Fit' | 'Fill' | 'Crop',
  mirror = false
) {
  const vw = video.videoWidth;
  const vh = video.videoHeight;
  if (!vw || !vh) return;
  const vRatio = vw / vh;
  const dRatio = dw / dh;

  let sx = 0;
  let sy = 0;
  let sw = vw;
  let sh = vh;
  let rx = dx;
  let ry = dy;
  let rw = dw;
  let rh = dh;

  if (mode === 'Fill' || mode === 'Crop') {
    if (vRatio > dRatio) {
      sw = vh * dRatio;
      sx = (vw - sw) / 2;
    } else {
      sh = vw / dRatio;
      sy = (vh - sh) / 2;
    }
  } else {
    if (vRatio > dRatio) {
      rh = dw / vRatio;
      ry = dy + (dh - rh) / 2;
    } else {
      rw = dh * vRatio;
      rx = dx + (dw - rw) / 2;
    }
  }

  ctx.save();
  if (mirror) {
    ctx.translate(rx + rw / 2, ry + rh / 2);
    ctx.scale(-1, 1);
    ctx.drawImage(video, sx, sy, sw, sh, -rw / 2, -rh / 2, rw, rh);
  } else {
    ctx.drawImage(video, sx, sy, sw, sh, rx, ry, rw, rh);
  }
  ctx.restore();
}

function pickSupportedRecorderMime(): string | undefined {
  if (typeof MediaRecorder === 'undefined') return undefined;
  const candidates = [
    'video/webm;codecs=vp9,opus',
    'video/webm;codecs=vp8,opus',
    'video/webm;codecs=vp9',
    'video/webm;codecs=vp8',
    'video/webm',
  ];
  return candidates.find((m) => MediaRecorder.isTypeSupported(m));
}

export function LiveOutputStage({
  language,
  width,
  height,
  fps,
  layers,
  testEvent,
  nowPlaying,
  queueCount,
  screenStream,
  cameraStream,
  micStream,
  micLevel,
  musicProgress,
  elapsedSeconds,
  chatMessages,
  fullscreen,
  onFullscreenChange,
  onRecordingChange,
  onToast,
}: LiveOutputStageProps) {
  const en = language === 'en';
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const screenVideoRef = useRef<HTMLVideoElement | null>(null);
  const cameraVideoRef = useRef<HTMLVideoElement | null>(null);
  const pipVideoRef = useRef<HTMLVideoElement | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const imageCacheRef = useRef<Map<string, HTMLImageElement>>(new Map());
  const qrCacheRef = useRef<Map<string, HTMLImageElement>>(new Map());
  const startTimeRef = useRef<number>(Date.now());

  const [recording, setRecording] = useState(false);
  const [recordSeconds, setRecordSeconds] = useState(0);
  const [liveFps, setLiveFps] = useState(0);

  // Keep latest reactive props in a ref so the requestAnimationFrame loop stays smooth without restarting
  const stateRef = useRef({
    width,
    height,
    layers,
    testEvent,
    nowPlaying,
    queueCount,
    micLevel,
    musicProgress,
    elapsedSeconds,
    chatMessages,
  });
  stateRef.current = {
    width,
    height,
    layers,
    testEvent,
    nowPlaying,
    queueCount,
    micLevel,
    musicProgress,
    elapsedSeconds,
    chatMessages,
  };

  // Safe internal render dimensions (full crisp ratio up to 1080p)
  const targetW = width >= height ? Math.min(1280, Math.max(480, width)) : Math.min(720, Math.max(360, width));
  const targetH = Math.round(targetW * (Math.max(1, height) / Math.max(1, width)));

  // Attach screen & camera MediaStreams to hidden <video> elements
  useEffect(() => {
    const el = screenVideoRef.current;
    if (!el) return;
    if (screenStream) {
      el.srcObject = screenStream;
      void el.play().catch(() => {});
    } else {
      el.srcObject = null;
    }
  }, [screenStream]);

  useEffect(() => {
    const el = cameraVideoRef.current;
    if (!el) return;
    if (cameraStream) {
      el.srcObject = cameraStream;
      void el.play().catch(() => {});
    } else {
      el.srcObject = null;
    }
  }, [cameraStream]);

  // Pre-generate QR code images for any QR Code layers
  useEffect(() => {
    layers
      .filter((l) => l.type === 'QR Code')
      .forEach((l) => {
        const key = `${l.qrPayload}|${l.qrBgColor}|${l.qrFgColor}`;
        if (qrCacheRef.current.has(key)) return;
        QRCode.toDataURL(l.qrPayload.trim() || 'https://saweria.co/', {
          margin: 1,
          width: 240,
          color: { dark: l.qrFgColor || '#0B0F16', light: l.qrBgColor || '#FFFFFF' },
        })
          .then((url) => {
            const img = new Image();
            img.src = url;
            qrCacheRef.current.set(key, img);
          })
          .catch(() => {});
      });
  }, [layers]);

  // Recording elapsed timer
  useEffect(() => {
    if (!recording) {
      setRecordSeconds(0);
      return;
    }
    const t = window.setInterval(() => setRecordSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(t);
  }, [recording]);

  // Escape exits fullscreen output stage
  useEffect(() => {
    if (!fullscreen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onFullscreenChange(false);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [fullscreen, onFullscreenChange]);

  // Main live Canvas 2D compositor loop
  useEffect(() => {
    let rafId = 0;
    let frames = 0;
    let lastFpsAt = performance.now();

    function renderFrame() {
      const canvas = canvasRef.current;
      if (!canvas) {
        rafId = requestAnimationFrame(renderFrame);
        return;
      }
      const ctx = canvas.getContext('2d');
      if (!ctx) return;

      const s = stateRef.current;
      const W = canvas.width;
      const H = canvas.height;
      const nowSec = (Date.now() - startTimeRef.current) / 1000;
      const unitScale = W / 540;

      // Clear stage
      ctx.fillStyle = '#0F1724';
      ctx.fillRect(0, 0, W, H);

      const ordered = [...s.layers].reverse().filter((l) => l.visible);

      for (const layer of ordered) {
        const isBg = layer.type === 'Background';
        const lx = isBg ? 0 : layer.x * W;
        const ly = isBg ? 0 : layer.y * H;
        const lw = isBg ? W : layer.width * W;
        const lh = isBg ? H : layer.height * H;

        ctx.save();
        ctx.globalAlpha = Math.max(0, Math.min(1, layer.opacity));
        if (!isBg && (layer.rotation !== 0 || layer.scale !== 1)) {
          ctx.translate(lx + lw / 2, ly + lh / 2);
          ctx.rotate((layer.rotation * Math.PI) / 180);
          ctx.scale(layer.scale, layer.scale);
          ctx.translate(-(lx + lw / 2), -(ly + lh / 2));
        }

        const radius =
          layer.type === 'Camera' && layer.cameraShape === 'Circle'
            ? Math.min(lw, lh) / 2
            : layer.type === 'Camera' && layer.cameraShape === 'Rounded'
              ? 18 * unitScale
              : layer.type === 'Image / Logo'
                ? Math.max(0, layer.cornerRadius * unitScale)
                : 0;

        if (radius > 0 && !isBg) {
          drawRoundedRect(ctx, lx, ly, lw, lh, radius);
          ctx.clip();
        }

        switch (layer.type) {
          case 'Background': {
            if (layer.imageFit === 'Gradient') {
              const grad = ctx.createLinearGradient(0, 0, W, H);
              grad.addColorStop(0, layer.backgroundColor || '#101827');
              grad.addColorStop(1, layer.gradientEndColor || '#26364D');
              ctx.fillStyle = grad;
            } else {
              ctx.fillStyle = layer.backgroundColor || '#101827';
            }
            ctx.fillRect(0, 0, W, H);
            break;
          }
          case 'Screen Capture':
          case 'Game Capture': {
            const video = screenVideoRef.current;
            if (video && video.readyState >= 2 && video.videoWidth > 0) {
              drawVideoCoverOrFit(
                ctx,
                video,
                lx,
                ly,
                lw,
                lh,
                layer.captureFitMode === 'Fill' ? 'Fill' : 'Fit'
              );
            } else {
              const grad = ctx.createLinearGradient(lx, ly, lx + lw, ly + lh);
              grad.addColorStop(0, '#101827');
              grad.addColorStop(1, '#1B283C');
              ctx.fillStyle = grad;
              ctx.fillRect(lx, ly, lw, lh);
              ctx.fillStyle = 'rgba(224,177,90,0.8)';
              ctx.font = `700 ${Math.round(14 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.textAlign = 'center';
              ctx.fillText(en ? 'SCREEN CAPTURE READY' : 'SCREEN CAPTURE SIAP', lx + lw / 2, ly + lh / 2 - 8 * unitScale);
              ctx.fillStyle = 'rgba(146,157,176,0.9)';
              ctx.font = `500 ${Math.round(10 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.fillText(
                en ? 'Click Capture Screen to feed live video' : 'Klik Tangkap Layar untuk video live',
                lx + lw / 2,
                ly + lh / 2 + 12 * unitScale
              );
              ctx.textAlign = 'left';
            }
            break;
          }
          case 'Camera': {
            const cam = cameraVideoRef.current;
            if (cam && cam.readyState >= 2 && cam.videoWidth > 0) {
              drawVideoCoverOrFit(
                ctx,
                cam,
                lx,
                ly,
                lw,
                lh,
                'Fill',
                layer.cameraMirror && layer.cameraFacing === 'Front'
              );
            } else {
              ctx.fillStyle = 'rgba(17,24,39,0.92)';
              ctx.fillRect(lx, ly, lw, lh);
              ctx.fillStyle = '#E0B15A';
              ctx.font = `700 ${Math.round(11 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.textAlign = 'center';
              ctx.fillText('CAMERA', lx + lw / 2, ly + lh / 2 + 4 * unitScale);
              ctx.textAlign = 'left';
            }
            if (layer.borderWidth > 0) {
              ctx.strokeStyle = layer.borderColor || '#E0B15A';
              ctx.lineWidth = layer.borderWidth * unitScale;
              if (radius > 0) {
                drawRoundedRect(ctx, lx, ly, lw, lh, radius);
                ctx.stroke();
              } else {
                ctx.strokeRect(lx, ly, lw, lh);
              }
            }
            break;
          }
          case 'Image / Logo': {
            if (layer.detail.startsWith('data:') || layer.detail.startsWith('blob:')) {
              let img = imageCacheRef.current.get(layer.detail);
              if (!img) {
                img = new Image();
                img.src = layer.detail;
                imageCacheRef.current.set(layer.detail, img);
              }
              if (img.complete && img.naturalWidth > 0) {
                ctx.drawImage(img, lx, ly, lw, lh);
              }
            }
            break;
          }
          case 'Text': {
            if (layer.textBgEnabled) {
              ctx.fillStyle = layer.textBgColor || '#101827';
              drawRoundedRect(ctx, lx, ly, lw, lh, 6 * unitScale);
              ctx.fill();
            }
            const fontSize = Math.max(8, layer.textSize * 0.95 * unitScale);
            const family =
              layer.fontFamily === 'Serif'
                ? 'Georgia, serif'
                : layer.fontFamily === 'Monospace'
                  ? '"JetBrains Mono", monospace'
                  : '"Plus Jakarta Sans", sans-serif';
            ctx.font = `${layer.textBold ? 700 : 500} ${fontSize}px ${family}`;
            ctx.fillStyle = layer.textColor || '#FFFFFF';
            ctx.textBaseline = 'middle';
            const align =
              layer.textAlignment === 'Tengah'
                ? 'center'
                : layer.textAlignment === 'Kanan'
                  ? 'right'
                  : 'left';
            ctx.textAlign = align;
            const tx = align === 'center' ? lx + lw / 2 : align === 'right' ? lx + lw - 8 * unitScale : lx + 8 * unitScale;
            if (layer.textShadow) {
              ctx.shadowColor = 'rgba(0,0,0,0.85)';
              ctx.shadowBlur = 6 * unitScale;
              ctx.shadowOffsetY = 2 * unitScale;
            }
            ctx.fillText(layer.detail || 'Your text', tx, ly + lh / 2, lw - 16 * unitScale);
            ctx.textAlign = 'left';
            ctx.textBaseline = 'alphabetic';
            break;
          }
          case 'Running Text': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 6 * unitScale);
            ctx.fillStyle = layer.textBgEnabled ? layer.textBgColor || '#101827' : 'rgba(11,15,22,0.8)';
            ctx.fill();
            ctx.save();
            drawRoundedRect(ctx, lx, ly, lw, lh, 6 * unitScale);
            ctx.clip();
            const sep = layer.marqueeSeparator || ' • ';
            const text =
              layer.detail
                .split('\n')
                .map((x) => x.trim())
                .filter(Boolean)
                .join(sep) || 'GEOZEN LIVE';
            const fontSize = Math.max(9, layer.textSize * 0.85 * unitScale);
            ctx.font = `${layer.textBold ? 700 : 600} ${fontSize}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillStyle = layer.textColor || '#FFFFFF';
            ctx.textBaseline = 'middle';
            const textW = ctx.measureText(text).width;
            const speedPx = Math.max(25, layer.scrollSpeed * 2.2) * unitScale;
            const travel = lw + textW;
            let offsetX = lx + 10 * unitScale;
            if (layer.scrollDirection === 'Kanan ke kiri') {
              offsetX = lx + lw - ((nowSec * speedPx) % travel);
            } else if (layer.scrollDirection !== 'Diam') {
              offsetX = lx - textW + ((nowSec * speedPx) % travel);
            }
            ctx.fillText(text, offsetX, ly + lh / 2);
            ctx.restore();
            ctx.textBaseline = 'alphabetic';
            break;
          }
          case 'LIVE Alert': {
            const hasSim = Boolean(s.testEvent && s.testEvent !== 'Belum ada event uji.');
            const msg = hasSim
              ? s.testEvent
              : layer.alertMessageTemplate
                  .replace('{username}', 'Viewer')
                  .replace('{event}', 'Gift')
                  .replace('{gift}', 'Rose')
                  .replace('{coins}', '1')
                  .replace('{comment}', 'Halo GEOZEN!');
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.fillStyle = 'rgba(11,15,22,0.92)';
            ctx.fill();
            ctx.strokeStyle = 'rgba(224,177,90,0.65)';
            ctx.lineWidth = 1.5 * unitScale;
            ctx.stroke();
            ctx.fillStyle = '#E0B15A';
            ctx.font = `800 ${Math.round(9 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(hasSim ? 'LIVE ALERT' : 'LIVE ALERT · READY', lx + 12 * unitScale, ly + lh * 0.36);
            ctx.fillStyle = '#FFFFFF';
            ctx.font = `700 ${Math.round(12 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(msg, lx + 12 * unitScale, ly + lh * 0.72, lw - 24 * unitScale);
            break;
          }
          case 'Music Widget': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 12 * unitScale);
            ctx.fillStyle = 'rgba(18,23,31,0.94)';
            ctx.fill();
            ctx.strokeStyle = 'rgba(255,255,255,0.14)';
            ctx.lineWidth = 1 * unitScale;
            ctx.stroke();
            const coverSize = Math.min(lh - 14 * unitScale, 46 * unitScale);
            const cx = lx + 10 * unitScale;
            const cy = ly + (lh - coverSize) / 2;
            if (layer.musicShowCover && coverSize > 8) {
              drawRoundedRect(ctx, cx, cy, coverSize, coverSize, 8 * unitScale);
              ctx.fillStyle = layer.musicAccentColor || '#1DB954';
              ctx.fill();
              ctx.fillStyle = '#FFFFFF';
              ctx.font = `700 ${Math.round(coverSize * 0.45)}px "Plus Jakarta Sans", sans-serif`;
              ctx.textAlign = 'center';
              ctx.textBaseline = 'middle';
              ctx.fillText('♪', cx + coverSize / 2, cy + coverSize / 2);
              ctx.textAlign = 'left';
              ctx.textBaseline = 'alphabetic';
            }
            const textX = layer.musicShowCover ? cx + coverSize + 10 * unitScale : lx + 12 * unitScale;
            const maxW = lx + lw - textX - 10 * unitScale;
            ctx.fillStyle = layer.musicAccentColor || '#1DB954';
            ctx.font = `800 ${Math.round(8.5 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(s.nowPlaying ? 'NOW PLAYING' : 'NOW PLAYING · DEMO', textX, ly + lh * 0.28, maxW);
            if (layer.musicShowTitle) {
              ctx.fillStyle = '#FFFFFF';
              ctx.font = `700 ${Math.round(12 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.fillText(s.nowPlaying?.title || layer.detail || 'Midnight City', textX, ly + lh * 0.56, maxW);
            }
            if (layer.musicShowArtist) {
              ctx.fillStyle = 'rgba(255,255,255,0.72)';
              ctx.font = `500 ${Math.round(9 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              const sub = s.nowPlaying
                ? `${s.nowPlaying.artist}${s.queueCount > 0 ? ` · +${s.queueCount}` : ''}`
                : 'M83';
              ctx.fillText(sub, textX, ly + lh * 0.78, maxW);
            }
            if (layer.musicShowProgress) {
              const barY = ly + lh - 9 * unitScale;
              drawRoundedRect(ctx, textX, barY, maxW, 4 * unitScale, 2 * unitScale);
              ctx.fillStyle = 'rgba(255,255,255,0.2)';
              ctx.fill();
              const pct = s.nowPlaying ? Math.max(0.02, Math.min(1, s.musicProgress)) : 0.42;
              drawRoundedRect(ctx, textX, barY, maxW * pct, 4 * unitScale, 2 * unitScale);
              ctx.fillStyle = layer.musicAccentColor || '#1DB954';
              ctx.fill();
            }
            break;
          }
          case 'Goal Bar': {
            const target = Math.max(1, layer.goalTarget || 100);
            const current = Math.max(0, layer.goalCurrent || 0);
            const pct = Math.min(1, current / target);
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.fillStyle = 'rgba(11,15,22,0.88)';
            ctx.fill();
            ctx.strokeStyle = 'rgba(255,255,255,0.16)';
            ctx.lineWidth = 1 * unitScale;
            ctx.stroke();
            ctx.fillStyle = '#FFFFFF';
            ctx.font = `700 ${Math.round(11 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(layer.goalLabel || 'Goal', lx + 12 * unitScale, ly + lh * 0.42, lw * 0.55);
            ctx.fillStyle = layer.goalColor || '#E0B15A';
            ctx.textAlign = 'right';
            ctx.fillText(
              `${current}/${target} (${Math.round(pct * 100)}%)`,
              lx + lw - 12 * unitScale,
              ly + lh * 0.42
            );
            ctx.textAlign = 'left';
            const barY = ly + lh * 0.62;
            const barH = Math.max(6 * unitScale, lh * 0.22);
            drawRoundedRect(ctx, lx + 12 * unitScale, barY, lw - 24 * unitScale, barH, barH / 2);
            ctx.fillStyle = 'rgba(255,255,255,0.16)';
            ctx.fill();
            if (pct > 0) {
              drawRoundedRect(ctx, lx + 12 * unitScale, barY, (lw - 24 * unitScale) * pct, barH, barH / 2);
              ctx.fillStyle = layer.goalColor || '#E0B15A';
              ctx.fill();
            }
            break;
          }
          case 'Stream Timer': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 8 * unitScale);
            ctx.fillStyle = 'rgba(11,15,22,0.88)';
            ctx.fill();
            ctx.strokeStyle = 'rgba(224,177,90,0.6)';
            ctx.lineWidth = 1.2 * unitScale;
            ctx.stroke();
            const val =
              layer.timerMode === 'clock'
                ? new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
                : layer.timerMode === 'countdown'
                  ? formatDuration(Math.max(0, layer.timerDurationSeconds - s.elapsedSeconds))
                  : formatDuration(s.elapsedSeconds);
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillStyle = '#E0B15A';
            ctx.font = `800 ${Math.round(11 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(`${layer.timerPrefix || 'LIVE'}  ${val}`, lx + lw / 2, ly + lh / 2, lw - 12 * unitScale);
            ctx.textAlign = 'left';
            ctx.textBaseline = 'alphabetic';
            break;
          }
          case 'Live Chat': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.fillStyle = `rgba(11,15,22,${Math.max(0.1, Math.min(1, layer.chatBgOpacity))})`;
            ctx.fill();
            ctx.strokeStyle = 'rgba(255,255,255,0.12)';
            ctx.lineWidth = 1 * unitScale;
            ctx.stroke();
            ctx.save();
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.clip();
            const fallback: LiveChatMessage[] = [
              { id: 'd1', sender: 'Raka', text: 'Gas push rank bang!', kind: 'comment', timestamp: 0 },
              { id: 'd2', sender: 'Dina', text: 'Kirim Rose x5', kind: 'gift', timestamp: 0 },
              { id: 'd3', sender: 'Fajar', text: 'Mulai mengikuti', kind: 'follow', timestamp: 0 },
            ];
            const msgs = (s.chatMessages.length > 0 ? s.chatMessages : fallback).slice(
              -Math.max(1, layer.chatMaxMessages || 5)
            );
            ctx.fillStyle = '#E0B15A';
            ctx.font = `800 ${Math.round(8.5 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(s.chatMessages.length === 0 ? 'LIVE CHAT · DEMO' : 'LIVE CHAT', lx + 10 * unitScale, ly + 15 * unitScale);
            const lineH = Math.round(17 * unitScale);
            let curY = ly + lh - 10 * unitScale;
            for (let i = msgs.length - 1; i >= 0; i--) {
              const m = msgs[i];
              if (curY < ly + 26 * unitScale) break;
              ctx.font = `700 ${Math.round(10 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.fillStyle = '#F3D18A';
              const prefix = `${m.sender}: `;
              ctx.fillText(prefix, lx + 10 * unitScale, curY);
              const pw = ctx.measureText(prefix).width;
              ctx.fillStyle = 'rgba(255,255,255,0.92)';
              ctx.font = `500 ${Math.round(10 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.fillText(m.text, lx + 10 * unitScale + pw, curY, lw - pw - 20 * unitScale);
              curY -= lineH;
            }
            ctx.restore();
            break;
          }
          case 'Social Badge': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.fillStyle = 'rgba(11,15,22,0.92)';
            ctx.fill();
            ctx.strokeStyle = 'rgba(255,255,255,0.14)';
            ctx.lineWidth = 1 * unitScale;
            ctx.stroke();
            const badgeSize = Math.min(lh - 10 * unitScale, 32 * unitScale);
            drawRoundedRect(ctx, lx + 8 * unitScale, ly + (lh - badgeSize) / 2, badgeSize, badgeSize, 7 * unitScale);
            ctx.fillStyle = layer.socialAccentColor || '#E0B15A';
            ctx.fill();
            ctx.fillStyle = '#0B0F16';
            ctx.font = `800 ${Math.round(badgeSize * 0.45)}px "Plus Jakarta Sans", sans-serif`;
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(layer.socialPlatform.slice(0, 2).toUpperCase(), lx + 8 * unitScale + badgeSize / 2, ly + lh / 2);
            ctx.textAlign = 'left';
            ctx.textBaseline = 'alphabetic';
            const sx = lx + 16 * unitScale + badgeSize;
            ctx.fillStyle = '#FFFFFF';
            ctx.font = `800 ${Math.round(11 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(layer.socialHandle || '@geozen.live', sx, ly + lh * 0.44, lx + lw - sx - 10 * unitScale);
            ctx.fillStyle = '#929DB0';
            ctx.font = `500 ${Math.round(8.5 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(layer.socialSubtitle || layer.socialPlatform, sx, ly + lh * 0.76, lx + lw - sx - 10 * unitScale);
            break;
          }
          case 'QR Code': {
            const key = `${layer.qrPayload}|${layer.qrBgColor}|${layer.qrFgColor}`;
            const qrImg = qrCacheRef.current.get(key);
            drawRoundedRect(ctx, lx, ly, lw, lh, 10 * unitScale);
            ctx.fillStyle = layer.qrBgColor || '#FFFFFF';
            ctx.fill();
            if (qrImg && qrImg.complete && qrImg.naturalWidth > 0) {
              const pad = 8 * unitScale;
              const labelH = layer.qrLabel ? 16 * unitScale : 0;
              const side = Math.max(12, Math.min(lw - pad * 2, lh - pad * 2 - labelH));
              ctx.drawImage(qrImg, lx + (lw - side) / 2, ly + pad, side, side);
            }
            if (layer.qrLabel) {
              ctx.fillStyle = layer.qrFgColor || '#0B0F16';
              ctx.font = `800 ${Math.round(9.5 * unitScale)}px "Plus Jakarta Sans", sans-serif`;
              ctx.textAlign = 'center';
              ctx.fillText(layer.qrLabel, lx + lw / 2, ly + lh - 7 * unitScale, lw - 12 * unitScale);
              ctx.textAlign = 'left';
            }
            break;
          }
          case 'Frame Border': {
            const color =
              layer.frameStyle === 'Cyber Blue'
                ? '#38BDF8'
                : layer.frameStyle === 'Minimal'
                  ? 'rgba(255,255,255,0.7)'
                  : '#E0B15A';
            const t = Math.max(2, Math.min(12, layer.frameThickness || 4)) * unitScale;
            const c = 32 * unitScale;
            if (layer.frameStyle !== 'Minimal') {
              ctx.strokeStyle = `${color}55`;
              ctx.lineWidth = Math.max(1, t * 0.45);
              ctx.strokeRect(lx + t / 2, ly + t / 2, lw - t, lh - t);
            }
            ctx.strokeStyle = color;
            ctx.lineWidth = t;
            ctx.beginPath();
            ctx.moveTo(lx + c, ly + t / 2); ctx.lineTo(lx + t / 2, ly + t / 2); ctx.lineTo(lx + t / 2, ly + c);
            ctx.moveTo(lx + lw - c, ly + t / 2); ctx.lineTo(lx + lw - t / 2, ly + t / 2); ctx.lineTo(lx + lw - t / 2, ly + c);
            ctx.moveTo(lx + t / 2, ly + lh - c); ctx.lineTo(lx + t / 2, ly + lh - t / 2); ctx.lineTo(lx + c, ly + lh - t / 2);
            ctx.moveTo(lx + lw - t / 2, ly + lh - c); ctx.lineTo(lx + lw - t / 2, ly + lh - t / 2); ctx.lineTo(lx + lw - c, ly + lh - t / 2);
            ctx.stroke();
            break;
          }
          case 'Audio Visualizer': {
            drawRoundedRect(ctx, lx, ly, lw, lh, 8 * unitScale);
            ctx.fillStyle = 'rgba(11,15,22,0.68)';
            ctx.fill();
            const count = Math.max(6, Math.min(28, layer.visualizerBars || 16));
            const gap = 3 * unitScale;
            const barW = (lw - 16 * unitScale - gap * (count - 1)) / count;
            const base = Math.max(0.2, s.micLevel);
            ctx.fillStyle = layer.visualizerColor || '#E0B15A';
            for (let i = 0; i < count; i++) {
              const wave = Math.abs(Math.sin((i + 1) * 0.8 + nowSec * 4.5));
              const bh = Math.max(4 * unitScale, (lh - 12 * unitScale) * (0.2 + wave * 0.8) * base);
              const bx = lx + 8 * unitScale + i * (barW + gap);
              const by =
                layer.visualizerStyle === 'Mirror'
                  ? ly + (lh - bh) / 2
                  : ly + lh - 6 * unitScale - bh;
              drawRoundedRect(ctx, bx, by, Math.max(2, barW), bh, 3 * unitScale);
              ctx.fill();
            }
            break;
          }
          default:
            break;
        }

        ctx.restore();
      }

      frames += 1;
      const nowMs = performance.now();
      if (nowMs - lastFpsAt >= 1000) {
        setLiveFps(Math.round((frames * 1000) / (nowMs - lastFpsAt)));
        frames = 0;
        lastFpsAt = nowMs;
      }

      rafId = requestAnimationFrame(renderFrame);
    }

    rafId = requestAnimationFrame(renderFrame);
    return () => cancelAnimationFrame(rafId);
  }, [en]);

  function startRecording() {
    const canvas = canvasRef.current;
    if (!canvas || typeof canvas.captureStream !== 'function' || typeof MediaRecorder === 'undefined') {
      onToast(
        en
          ? 'Browser does not support live canvas recording.'
          : 'Browser tidak mendukung perekaman canvas live.'
      );
      return;
    }
    try {
      const stream = canvas.captureStream(Math.max(15, Math.min(60, fps || 30)));
      const audioTracks: MediaStreamTrack[] = [];
      if (screenStream) {
        audioTracks.push(...screenStream.getAudioTracks().filter((t) => t.readyState === 'live'));
      }
      if (micStream) {
        audioTracks.push(...micStream.getAudioTracks().filter((t) => t.readyState === 'live'));
      }
      audioTracks.forEach((t) => stream.addTrack(t));

      const mimeType = pickSupportedRecorderMime();
      const recorder = mimeType
        ? new MediaRecorder(stream, { mimeType })
        : new MediaRecorder(stream);

      chunksRef.current = [];
      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) chunksRef.current.push(e.data);
      };
      recorder.onstop = () => {
        const blob = new Blob(chunksRef.current, { type: mimeType || 'video/webm' });
        if (blob.size > 0) {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `geozen-live-${new Date().toISOString().replace(/[:.]/g, '-')}.webm`;
          a.click();
          URL.revokeObjectURL(url);
          onToast(
            en
              ? 'Recording saved as .webm file.'
              : 'Rekaman live disimpan sebagai file .webm.'
          );
          onRecordingChange?.(false, true);
        } else {
          onRecordingChange?.(false, false);
        }
      };
      recorder.start(1000);
      recorderRef.current = recorder;
      setRecording(true);
      onRecordingChange?.(true, false);
      onToast(en ? 'Recording live output...' : 'Merekam live output...');
    } catch {
      onToast(
        en ? 'Failed to start recording.' : 'Gagal memulai perekaman live output.'
      );
    }
  }

  function stopRecording() {
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      recorderRef.current.stop();
    }
    recorderRef.current = null;
    setRecording(false);
  }

  function takeSnapshot() {
    const canvas = canvasRef.current;
    if (!canvas) return;
    try {
      const url = canvas.toDataURL('image/png');
      const a = document.createElement('a');
      a.href = url;
      a.download = `geozen-snapshot-${Date.now()}.png`;
      a.click();
      onToast(en ? 'PNG snapshot saved.' : 'Snapshot PNG disimpan.');
    } catch {
      onToast(
        en
          ? 'Snapshot blocked (check external images).'
          : 'Snapshot gagal (cek gambar eksternal).'
      );
    }
  }

  async function togglePip() {
    const canvas = canvasRef.current;
    const pipVideo = pipVideoRef.current;
    if (!canvas || !pipVideo || !document.pictureInPictureEnabled) {
      onToast(
        en
          ? 'Picture-in-Picture is not supported in this browser.'
          : 'Picture-in-Picture tidak didukung di browser ini.'
      );
      return;
    }
    try {
      if (document.pictureInPictureElement) {
        await document.exitPictureInPicture();
        return;
      }
      pipVideo.srcObject = canvas.captureStream(30);
      await pipVideo.play();
      await pipVideo.requestPictureInPicture();
    } catch {
      onToast(
        en
          ? 'Failed to open Picture-in-Picture window.'
          : 'Gagal membuka jendela Picture-in-Picture.'
      );
    }
  }

  const controls = (
    <div className="flex flex-wrap items-center gap-2">
      <button
        type="button"
        onClick={() => (recording ? stopRecording() : startRecording())}
        className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-bold transition-colors whitespace-nowrap ${
          recording
            ? 'bg-[#FF8585] text-[#0B0F16]'
            : 'bg-[#202938] border border-[#30394A] text-white hover:border-[#FF8585]'
        }`}
      >
        {recording ? (
          <>
            <Square className="w-3 h-3 fill-current" />
            <span className="tabular-nums">REC {formatDuration(recordSeconds)}</span>
          </>
        ) : (
          <>
            <Circle className="w-3 h-3 text-[#FF8585] fill-current" />
            <span>{en ? 'Record .webm' : 'Rekam .webm'}</span>
          </>
        )}
      </button>

      <button
        type="button"
        onClick={takeSnapshot}
        className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#202938] border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A] transition-colors whitespace-nowrap"
      >
        <Download className="w-3.5 h-3.5 text-[#E0B15A]" />
        <span>PNG</span>
      </button>

      <button
        type="button"
        onClick={() => void togglePip()}
        className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#202938] border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A] transition-colors whitespace-nowrap"
      >
        <PictureInPicture2 className="w-3.5 h-3.5 text-[#E0B15A]" />
        <span>PiP</span>
      </button>

      <button
        type="button"
        onClick={() => onFullscreenChange(!fullscreen)}
        className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold hover:bg-[#F3D18A] transition-colors whitespace-nowrap"
      >
        {fullscreen ? <Minimize2 className="w-3.5 h-3.5" /> : <Maximize2 className="w-3.5 h-3.5" />}
        <span>{fullscreen ? (en ? 'Exit Stage' : 'Keluar') : en ? 'Clean Output' : 'Output Bersih'}</span>
      </button>
    </div>
  );

  const mediaElements = (
    <div className="hidden" aria-hidden="true">
      <video ref={screenVideoRef} muted playsInline autoPlay />
      <video ref={cameraVideoRef} muted playsInline autoPlay />
      <video ref={pipVideoRef} muted playsInline autoPlay />
    </div>
  );

  if (fullscreen) {
    return (
      <div className="fixed inset-0 z-50 bg-[#05070B] flex flex-col items-center justify-center p-4">
        {mediaElements}
        <canvas
          ref={canvasRef}
          width={targetW}
          height={targetH}
          className="max-h-full max-w-full rounded-lg shadow-2xl border border-white/10"
        />
        <div className="absolute bottom-4 left-1/2 -translate-x-1/2 bg-[#171E2A]/90 backdrop-blur border border-white/10 rounded-xl px-3 py-2 flex items-center gap-3 shadow-2xl">
          <span className="text-[11px] font-bold text-[#E0B15A] tabular-nums whitespace-nowrap">
            {targetW}×{targetH} · {liveFps} FPS
          </span>
          {controls}
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-3">
      {mediaElements}
      <div className="w-full h-80 bg-[#070A10] rounded-xl p-2.5 flex items-center justify-center overflow-hidden relative">
        <canvas
          ref={canvasRef}
          width={targetW}
          height={targetH}
          className="max-h-full max-w-full rounded-md border border-white/10 shadow-lg"
        />
        <div className="absolute top-2.5 left-2.5 bg-[#0B0F16]/85 border border-white/10 rounded-md px-2 py-0.5 flex items-center gap-2 text-[10px] font-bold tabular-nums">
          <span className="text-[#E0B15A]">{liveFps} FPS</span>
          {screenStream && (
            <span className="flex items-center gap-0.5 text-[#80D6A2]">
              <MonitorUp className="w-2.5 h-2.5" />
              SCR
            </span>
          )}
          {cameraStream && (
            <span className="flex items-center gap-0.5 text-[#38BDF8]">
              <Camera className="w-2.5 h-2.5" />
              CAM
            </span>
          )}
        </div>
      </div>
      {controls}
    </div>
  );
}
