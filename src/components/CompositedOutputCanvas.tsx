import { forwardRef, useEffect, useImperativeHandle, useRef } from 'react';
import type { Language, Layer, OutputFps, OutputResolution, SongRequestItem } from '../types/geozen';
import { ImageCache, renderCompositorFrame } from '../utils/compositor';

export interface CompositedOutputHandle {
  getCanvas: () => HTMLCanvasElement | null;
  captureStream: (fps?: number) => MediaStream | null;
}

interface CompositedOutputCanvasProps {
  layers: Layer[];
  width: number;
  height: number;
  outputResolution: OutputResolution;
  fps: OutputFps;
  language: Language;
  testEvent: string;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
  progressPercent: number;
  captureStream: MediaStream | null;
  maxHeightClass?: string;
}

function getOutputDimensions(
  presetW: number,
  presetH: number,
  res: OutputResolution
): { outW: number; outH: number } {
  const shortSide = res === '1080p' ? 1080 : res === '480p' ? 480 : 720;
  const safeW = presetW > 0 ? presetW : 1080;
  const safeH = presetH > 0 ? presetH : 1920;
  if (safeH >= safeW) {
    const outW = shortSide;
    const outH = Math.round((shortSide * safeH) / safeW);
    return { outW: outW % 2 === 0 ? outW : outW + 1, outH: outH % 2 === 0 ? outH : outH + 1 };
  }
  const outH = shortSide;
  const outW = Math.round((shortSide * safeW) / safeH);
  return { outW: outW % 2 === 0 ? outW : outW + 1, outH: outH % 2 === 0 ? outH : outH + 1 };
}

export const CompositedOutputCanvas = forwardRef<
  CompositedOutputHandle,
  CompositedOutputCanvasProps
>(function CompositedOutputCanvas(
  {
    layers,
    width,
    height,
    outputResolution,
    fps,
    language,
    testEvent,
    nowPlaying,
    queue,
    progressPercent,
    captureStream,
    maxHeightClass = 'h-[290px] sm:h-[360px]',
  },
  ref
) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const imageCacheRef = useRef<ImageCache>(new ImageCache());

  const stateRef = useRef({
    layers,
    width,
    height,
    language,
    testEvent,
    nowPlaying,
    queue,
    progressPercent,
  });

  useEffect(() => {
    stateRef.current = {
      layers,
      width,
      height,
      language,
      testEvent,
      nowPlaying,
      queue,
      progressPercent,
    };
  }, [layers, width, height, language, testEvent, nowPlaying, queue, progressPercent]);

  const { outW, outH } = getOutputDimensions(width, height, outputResolution);

  useImperativeHandle(ref, () => ({
    getCanvas: () => canvasRef.current,
    captureStream: (requestedFps?: number) => {
      const c = canvasRef.current;
      if (!c || typeof c.captureStream !== 'function') return null;
      return c.captureStream(requestedFps ?? (fps === '60' ? 60 : 30));
    },
  }));

  // Attach live screen capture stream to hidden video element for compositing
  useEffect(() => {
    let video = videoRef.current;
    if (!video) {
      video = document.createElement('video');
      video.muted = true;
      video.playsInline = true;
      video.autoplay = true;
      videoRef.current = video;
    }
    if (captureStream) {
      video.srcObject = captureStream;
      void video.play().catch(() => {});
    } else {
      video.srcObject = null;
    }
  }, [captureStream]);

  // Real-time compositing loop
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const targetInterval = fps === '60' ? 1000 / 60 : 1000 / 30;
    let rafId = 0;
    let lastDraw = 0;

    const loop = (now: number) => {
      if (now - lastDraw >= targetInterval * 0.85) {
        lastDraw = now;
        renderCompositorFrame(
          ctx,
          outW,
          outH,
          stateRef.current,
          videoRef.current,
          imageCacheRef.current,
          now
        );
      }
      rafId = window.requestAnimationFrame(loop);
    };

    rafId = window.requestAnimationFrame(loop);
    return () => {
      window.cancelAnimationFrame(rafId);
    };
  }, [outW, outH, fps]);

  useEffect(() => {
    const cache = imageCacheRef.current;
    return () => {
      cache.clear();
    };
  }, []);

  return (
    <div
      className={`w-full flex items-center justify-center bg-[#070A10] rounded-lg border border-slate-800/80 p-3 overflow-hidden ${maxHeightClass}`}
    >
      <canvas
        ref={canvasRef}
        width={outW}
        height={outH}
        className="max-w-full max-h-full rounded shadow-lg object-contain"
        style={{
          aspectRatio: `${outW} / ${outH}`,
          height: outH >= outW ? '100%' : undefined,
          width: outW > outH ? '100%' : undefined,
        }}
      />
    </div>
  );
});
