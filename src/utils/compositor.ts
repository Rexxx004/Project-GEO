import type { Language, Layer, SongRequestItem } from '../types/geozen';
import { isValidHttpsSourceUrl } from './validation';

export interface CompositorFrameState {
  layers: Layer[];
  width: number;
  height: number;
  language: Language;
  testEvent: string;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
  progressPercent: number;
  transparent?: boolean;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const radius = Math.max(0, Math.min(r, Math.min(w, h) / 2));
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + w - radius, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + radius);
  ctx.lineTo(x + w, y + h - radius);
  ctx.quadraticCurveTo(x + w, y + h, x + w - radius, y + h);
  ctx.lineTo(x + radius, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - radius);
  ctx.lineTo(x, y + radius);
  ctx.quadraticCurveTo(x, y, x + radius, y);
  ctx.closePath();
}

function drawFittedImage(
  ctx: CanvasRenderingContext2D,
  source: CanvasImageSource,
  srcW: number,
  srcH: number,
  x: number,
  y: number,
  w: number,
  h: number,
  cover: boolean
) {
  if (srcW <= 0 || srcH <= 0 || w <= 0 || h <= 0) return;
  const srcRatio = srcW / srcH;
  const dstRatio = w / h;

  if (cover) {
    let sx = 0;
    let sy = 0;
    let sw = srcW;
    let sh = srcH;
    if (srcRatio > dstRatio) {
      sw = srcH * dstRatio;
      sx = (srcW - sw) / 2;
    } else {
      sh = srcW / dstRatio;
      sy = (srcH - sh) / 2;
    }
    ctx.drawImage(source, sx, sy, sw, sh, x, y, w, h);
  } else {
    let dw = w;
    let dh = h;
    let dx = x;
    let dy = y;
    if (srcRatio > dstRatio) {
      dh = w / srcRatio;
      dy = y + (h - dh) / 2;
    } else {
      dw = h * srcRatio;
      dx = x + (w - dw) / 2;
    }
    ctx.drawImage(source, 0, 0, srcW, srcH, dx, dy, dw, dh);
  }
}

export class ImageCache {
  private map = new Map<string, { img: HTMLImageElement; ready: boolean; failed: boolean }>();

  get(src: string): HTMLImageElement | null {
    if (!src) return null;
    const cached = this.map.get(src);
    if (cached) return cached.ready && !cached.failed ? cached.img : null;

    const img = new Image();
    if (!src.startsWith('data:') && !src.startsWith('blob:')) {
      img.crossOrigin = 'anonymous';
    }
    const entry = { img, ready: false, failed: false };
    this.map.set(src, entry);
    img.onload = () => {
      entry.ready = true;
    };
    img.onerror = () => {
      entry.failed = true;
    };
    img.src = src;
    return null;
  }

  clear() {
    this.map.clear();
  }
}

export function renderCompositorFrame(
  ctx: CanvasRenderingContext2D,
  canvasW: number,
  canvasH: number,
  state: CompositorFrameState,
  captureVideo: HTMLVideoElement | null,
  imageCache: ImageCache,
  nowMs: number
) {
  const { layers, language, testEvent, nowPlaying, queue, progressPercent, transparent } = state;
  const scaleFactor = Math.min(canvasW / 360, canvasH / 640);
  const unit = Math.max(0.6, scaleFactor);

  ctx.save();
  ctx.clearRect(0, 0, canvasW, canvasH);

  if (!transparent) {
    ctx.fillStyle = '#0B1018';
    ctx.fillRect(0, 0, canvasW, canvasH);
  }

  // Sort so Screen Capture / Game Capture always sit underneath overlays
  const visible = layers
    .filter((l) => l.visible || l.type === 'Screen Capture' || l.type === 'Game Capture')
    .slice()
    .sort((a, b) => {
      const aCap = a.type === 'Screen Capture' || a.type === 'Game Capture' ? 0 : 1;
      const bCap = b.type === 'Screen Capture' || b.type === 'Game Capture' ? 0 : 1;
      return aCap - bCap;
    });

  for (const layer of visible) {
    const x = Math.max(0, Math.min(0.98, layer.x)) * canvasW;
    const y = Math.max(0, Math.min(0.98, layer.y)) * canvasH;
    const w = Math.max(0.02, Math.min(1, layer.width)) * canvasW;
    const h = Math.max(0.02, Math.min(1, layer.height)) * canvasH;
    const cx = x + w / 2;
    const cy = y + h / 2;
    const radius = Math.max(0, Math.min(48, layer.cornerRadius)) * unit;

    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, layer.opacity));
    ctx.translate(cx, cy);
    if (layer.rotation) {
      ctx.rotate((layer.rotation * Math.PI) / 180);
    }
    const sc = Math.max(0.1, Math.min(4, layer.scale || 1));
    if (sc !== 1) {
      ctx.scale(sc, sc);
    }

    const lx = -w / 2;
    const ly = -h / 2;

    switch (layer.type) {
      case 'Screen Capture':
      case 'Game Capture': {
        if (transparent) break;
        if (captureVideo && captureVideo.readyState >= 2 && captureVideo.videoWidth > 0) {
          ctx.fillStyle = '#000000';
          ctx.fillRect(lx, ly, w, h);
          drawFittedImage(
            ctx,
            captureVideo,
            captureVideo.videoWidth,
            captureVideo.videoHeight,
            lx,
            ly,
            w,
            h,
            false
          );
        } else {
          ctx.fillStyle = '#111927';
          ctx.fillRect(lx, ly, w, h);
          // Subtle studio reference grid
          ctx.strokeStyle = 'rgba(255,255,255,0.04)';
          ctx.lineWidth = Math.max(1, unit * 0.5);
          const step = Math.max(24, canvasW / 12);
          ctx.beginPath();
          for (let gx = lx; gx <= lx + w; gx += step) {
            ctx.moveTo(gx, ly);
            ctx.lineTo(gx, ly + h);
          }
          for (let gy = ly; gy <= ly + h; gy += step) {
            ctx.moveTo(lx, gy);
            ctx.lineTo(lx + w, gy);
          }
          ctx.stroke();

          ctx.fillStyle = 'rgba(148,163,184,0.75)';
          ctx.font = `600 ${Math.round(13 * unit)}px "Plus Jakarta Sans", system-ui, sans-serif`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText(
            language === 'en' ? 'SCREEN CAPTURE NOT ACTIVE' : 'CAPTURE LAYAR BELUM AKTIF',
            0,
            -8 * unit
          );
          ctx.fillStyle = 'rgba(100,116,139,0.85)';
          ctx.font = `500 ${Math.round(10 * unit)}px "JetBrains Mono", monospace`;
          ctx.fillText(`${state.width} × ${state.height}`, 0, 12 * unit);
        }
        break;
      }

      case 'Shape / Panel': {
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        if (layer.imageFit === 'Gradient') {
          const grad = ctx.createLinearGradient(lx, ly, lx + w, ly + h);
          grad.addColorStop(0, layer.backgroundColor || '#1B2635');
          grad.addColorStop(1, layer.gradientEndColor || '#334155');
          ctx.fillStyle = grad;
        } else {
          ctx.fillStyle = layer.backgroundColor || '#1B2635';
        }
        ctx.fill();
        if (layer.borderWidth > 0) {
          ctx.lineWidth = Math.min(8, layer.borderWidth) * unit;
          ctx.strokeStyle = layer.borderColor || '#E0B15A';
          ctx.stroke();
        }
        break;
      }

      case 'Text': {
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        if (layer.backgroundColor && layer.backgroundColor !== '#101827') {
          ctx.fillStyle = layer.backgroundColor;
          ctx.fill();
        }
        if (layer.borderWidth > 0) {
          ctx.lineWidth = Math.min(8, layer.borderWidth) * unit;
          ctx.strokeStyle = layer.borderColor || '#E0B15A';
          ctx.stroke();
        }

        const fontSize = Math.max(10, layer.textSize * 0.85) * unit;
        const family =
          layer.fontFamily && layer.fontFamily !== 'Default'
            ? `"${layer.fontFamily}", "Plus Jakarta Sans", sans-serif`
            : '"Plus Jakarta Sans", system-ui, sans-serif';
        ctx.font = `${layer.textBold ? 700 : 400} ${Math.round(fontSize)}px ${family}`;
        ctx.textBaseline = 'middle';

        const pad = 10 * unit;
        let tx = lx + pad;
        if (layer.textAlignment === 'Tengah') {
          ctx.textAlign = 'center';
          tx = 0;
        } else if (layer.textAlignment === 'Kanan') {
          ctx.textAlign = 'right';
          tx = lx + w - pad;
        } else {
          ctx.textAlign = 'left';
        }

        if (layer.textShadow && !layer.textOutline) {
          ctx.shadowColor = 'rgba(0,0,0,0.9)';
          ctx.shadowBlur = 6 * unit;
          ctx.shadowOffsetX = 1.5 * unit;
          ctx.shadowOffsetY = 1.5 * unit;
        }

        ctx.save();
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        ctx.clip();
        const text = layer.detail || 'Your text';
        if (layer.textOutline) {
          ctx.lineWidth = 3 * unit;
          ctx.strokeStyle = '#000000';
          ctx.strokeText(text, tx, 0, Math.max(10, w - pad * 2));
        }
        ctx.fillStyle = layer.textColor || '#FFFFFF';
        ctx.fillText(text, tx, 0, Math.max(10, w - pad * 2));
        ctx.restore();
        break;
      }

      case 'Running Text': {
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        ctx.fillStyle = 'rgba(0,0,0,0.55)';
        ctx.fill();
        if (layer.borderWidth > 0) {
          ctx.lineWidth = Math.min(8, layer.borderWidth) * unit;
          ctx.strokeStyle = layer.borderColor || '#E0B15A';
          ctx.stroke();
        }
        ctx.save();
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        ctx.clip();

        const sep = layer.marqueeSeparator || ' • ';
        const text =
          (layer.detail || '')
            .split('\n')
            .map((s) => s.trim())
            .filter(Boolean)
            .join(sep) || 'GEOZEN • RUNNING TEXT';
        const fontSize = Math.max(9, layer.textSize * 0.7) * unit;
        const family =
          layer.fontFamily && layer.fontFamily !== 'Default'
            ? `"${layer.fontFamily}", "Plus Jakarta Sans", sans-serif`
            : '"Plus Jakarta Sans", system-ui, sans-serif';
        ctx.font = `${layer.textBold ? 700 : 500} ${Math.round(fontSize)}px ${family}`;
        ctx.textAlign = 'left';
        ctx.textBaseline = 'middle';
        ctx.fillStyle = layer.textColor || '#E0B15A';

        const textW = ctx.measureText(text).width;
        const speedPxPerSec = Math.max(25, (layer.scrollSpeed || 35) * 1.9) * unit;
        const travel = w + textW;
        const offset = ((nowMs / 1000) * speedPxPerSec) % Math.max(1, travel);
        const reverse = layer.scrollDirection === 'Kanan ke kiri';
        const tx = reverse ? lx + w - offset : lx - textW + offset;
        if (layer.textOutline) {
          ctx.lineWidth = 2.5 * unit;
          ctx.strokeStyle = '#000000';
          ctx.strokeText(text, tx, 0);
        }
        ctx.fillText(text, tx, 0);
        ctx.restore();
        break;
      }

      case 'LIVE Alert': {
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        ctx.fillStyle = layer.backgroundColor || 'rgba(16,24,39,0.9)';
        ctx.fill();
        ctx.lineWidth =
          layer.borderWidth > 0 ? Math.min(6, layer.borderWidth) * unit : Math.max(1.5, 1.5 * unit);
        ctx.strokeStyle = layer.borderColor || '#E0B15A';
        ctx.stroke();

        const hasEvent = testEvent && !testEvent.startsWith('Belum') && !testEvent.startsWith('No ');
        const display = hasEvent
          ? testEvent
          : (layer.alertMessageTemplate || '{username} • {event}')
              .replace('{username}', '@viewer')
              .replace('{event}', 'GIFT Rose')
              .replace('{comment}', 'Halo GEOZEN!');

        ctx.save();
        drawRoundedRect(ctx, lx, ly, w, h, radius);
        ctx.clip();
        const fontSize = Math.max(9, layer.textSize * 0.62) * unit;
        ctx.font = `${layer.textBold ? 700 : 600} ${Math.round(fontSize)}px "Plus Jakarta Sans", sans-serif`;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillStyle = layer.textColor || '#FFFFFF';
        ctx.fillText(display, 0, 0, Math.max(16, w - 16 * unit));
        ctx.restore();
        break;
      }

      case 'Music Widget': {
        const accent = layer.musicAccentColor || '#1DB954';
        const style = layer.musicStyle || 'Spotify';
        const title = nowPlaying?.title || (language === 'en' ? 'Song title' : 'Judul lagu');
        const artist = nowPlaying?.artist || (language === 'en' ? 'Artist name' : 'Nama artis');
        const requester = nowPlaying?.requester || 'viewer';
        const isMinimal = style === 'Minimal' || style === 'Ticker' || style === 'Cover Only';

        drawRoundedRect(ctx, lx, ly, w, h, 10 * unit);
        if (!isMinimal) {
          ctx.fillStyle =
            style === 'Glass' ? 'rgba(18,24,34,0.72)' : 'rgba(16,22,31,0.92)';
          ctx.fill();
          ctx.lineWidth = Math.max(1, unit);
          ctx.strokeStyle = style === 'Neon' ? accent : 'rgba(255,255,255,0.1)';
          ctx.stroke();
        }

        ctx.save();
        drawRoundedRect(ctx, lx, ly, w, h, 10 * unit);
        ctx.clip();

        const pad = 8 * unit;
        const coverSize = Math.max(20, Math.min(h - pad * 2, 42 * unit));
        let textX = lx + pad;

        if (layer.musicShowCover) {
          drawRoundedRect(ctx, lx + pad, -coverSize / 2, coverSize, coverSize, 6 * unit);
          ctx.fillStyle = accent;
          ctx.fill();

          const artImg = nowPlaying?.artworkUrl ? imageCache.get(nowPlaying.artworkUrl) : null;
          if (artImg) {
            ctx.save();
            drawRoundedRect(ctx, lx + pad, -coverSize / 2, coverSize, coverSize, 6 * unit);
            ctx.clip();
            drawFittedImage(
              ctx,
              artImg,
              artImg.naturalWidth,
              artImg.naturalHeight,
              lx + pad,
              -coverSize / 2,
              coverSize,
              coverSize,
              true
            );
            ctx.restore();
          } else {
            ctx.fillStyle = '#FFFFFF';
            ctx.font = `700 ${Math.round(coverSize * 0.48)}px system-ui, sans-serif`;
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText('♪', lx + pad + coverSize / 2, 1);
          }
          textX += coverSize + 8 * unit;
        }

        if (style !== 'Cover Only') {
          const maxTextW = Math.max(20, lx + w - pad - textX);
          ctx.textAlign = 'left';
          ctx.textBaseline = 'middle';
          let curY = ly + h * 0.28;
          if (layer.musicShowTitle) {
            ctx.fillStyle = '#FFFFFF';
            ctx.font = `600 ${Math.round(11 * unit)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(title, textX, curY, maxTextW);
            curY += 13 * unit;
          }
          if (layer.musicShowArtist) {
            ctx.fillStyle = '#CBD5E1';
            ctx.font = `400 ${Math.round(9 * unit)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(artist, textX, curY, maxTextW);
            curY += 11 * unit;
          }
          if (layer.musicShowRequester) {
            ctx.fillStyle = accent;
            ctx.font = `500 ${Math.round(8.5 * unit)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(
              language === 'en' ? `Req: ${requester}` : `Diminta: ${requester}`,
              textX,
              curY,
              maxTextW
            );
            curY += 9 * unit;
          }
          if (layer.musicShowProgress) {
            const barY = Math.min(ly + h - 8 * unit, curY + 2 * unit);
            const barH = Math.max(3, 3.5 * unit);
            drawRoundedRect(ctx, textX, barY, maxTextW, barH, barH / 2);
            ctx.fillStyle = 'rgba(255,255,255,0.16)';
            ctx.fill();
            const frac = Math.max(0.05, Math.min(1, progressPercent > 0 ? progressPercent / 100 : 0.35));
            drawRoundedRect(ctx, textX, barY, maxTextW * frac, barH, barH / 2);
            ctx.fillStyle = accent;
            ctx.fill();
          }
          if (layer.musicQueueCount > 0 && queue.length > 0 && h > 58 * unit) {
            ctx.fillStyle = '#94A3B8';
            ctx.font = `400 ${Math.round(8 * unit)}px "Plus Jakarta Sans", sans-serif`;
            ctx.fillText(
              queue
                .slice(0, layer.musicQueueCount)
                .map((q, i) => `${i + 1}. ${q.title}`)
                .join(' · '),
              textX,
              ly + h - 10 * unit,
              maxTextW
            );
          }
        }
        ctx.restore();
        break;
      }

      case 'Image / Logo': {
        const hasImage =
          layer.detail.startsWith('data:image/') ||
          layer.detail.startsWith('blob:') ||
          isValidHttpsSourceUrl(layer.detail);
        const img = hasImage ? imageCache.get(layer.detail) : null;
        if (img) {
          ctx.save();
          drawRoundedRect(ctx, lx, ly, w, h, radius);
          ctx.clip();
          const cover = layer.imageFit === 'Fill' || layer.imageFit === 'Crop';
          drawFittedImage(ctx, img, img.naturalWidth, img.naturalHeight, lx, ly, w, h, cover);
          ctx.restore();
          if (layer.borderWidth > 0) {
            drawRoundedRect(ctx, lx, ly, w, h, radius);
            ctx.lineWidth = Math.min(8, layer.borderWidth) * unit;
            ctx.strokeStyle = layer.borderColor || '#E0B15A';
            ctx.stroke();
          }
        } else if (!transparent) {
          drawRoundedRect(ctx, lx, ly, w, h, Math.max(6 * unit, radius));
          ctx.fillStyle = 'rgba(18,25,38,0.9)';
          ctx.fill();
          ctx.lineWidth = Math.max(1, unit);
          ctx.setLineDash([4 * unit, 4 * unit]);
          ctx.strokeStyle = 'rgba(251,191,36,0.55)';
          ctx.stroke();
          ctx.setLineDash([]);
          ctx.fillStyle = '#FCD34D';
          ctx.font = `600 ${Math.round(9.5 * unit)}px "Plus Jakarta Sans", sans-serif`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText(language === 'en' ? 'IMAGE / LOGO' : 'GAMBAR / LOGO', 0, 0, Math.max(16, w - 8));
        }
        break;
      }

      case 'Browser Source': {
        if (!transparent) {
          drawRoundedRect(ctx, lx, ly, w, h, Math.max(6 * unit, radius));
          ctx.fillStyle = 'rgba(18,25,38,0.85)';
          ctx.fill();
          ctx.lineWidth = Math.max(1, unit);
          ctx.strokeStyle = 'rgba(224,177,90,0.45)';
          ctx.stroke();
          ctx.fillStyle = '#E0B15A';
          ctx.font = `600 ${Math.round(9.5 * unit)}px "JetBrains Mono", monospace`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText(
            isValidHttpsSourceUrl(layer.detail) ? 'WEB SOURCE (IFRAME)' : 'WEB SOURCE',
            0,
            -5 * unit,
            Math.max(16, w - 10)
          );
          ctx.fillStyle = 'rgba(203,213,225,0.75)';
          ctx.font = `400 ${Math.round(7.5 * unit)}px "Plus Jakarta Sans", sans-serif`;
          ctx.fillText(
            language === 'en' ? 'Use ?mode=overlay for iframe' : 'Pakai ?mode=overlay',
            0,
            8 * unit,
            Math.max(16, w - 10)
          );
        }
        break;
      }

      default: {
        drawRoundedRect(ctx, lx, ly, w, h, 6 * unit);
        ctx.fillStyle = 'rgba(18,25,38,0.85)';
        ctx.fill();
        ctx.fillStyle = '#E2E8F0';
        ctx.font = `500 ${Math.round(10 * unit)}px "Plus Jakarta Sans", sans-serif`;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(layer.type, 0, 0, Math.max(16, w - 8));
        break;
      }
    }

    ctx.restore();
  }

  ctx.restore();
}
