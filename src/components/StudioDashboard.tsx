import { useEffect, useRef, useState } from 'react';
import {
  Circle,
  Copy,
  Layers,
  Maximize2,
  MessageSquare,
  Monitor,
  Play,
  Radio,
  Settings,
  Square,
} from 'lucide-react';
import type {
  BroadcastStatus,
  Language,
  LiveEventEntry,
  OutputConfig,
  OverlayPreset,
  SongRequestItem,
} from '../types/geozen';
import { SIMULATED_EVENTS } from '../data/catalog';
import {
  CompositedOutputCanvas,
  type CompositedOutputHandle,
} from './CompositedOutputCanvas';

interface StudioDashboardProps {
  language: Language;
  outputPreset: OverlayPreset;
  outputConfig: OutputConfig;
  captureReady: boolean;
  captureStream: MediaStream | null;
  onPrepareCapture: () => void;
  onStopCapture: () => void;
  testEvent: string;
  onTriggerEvent: (
    type: LiveEventEntry['type'],
    user: string,
    message: string,
    label: string
  ) => void;
  broadcastStatus: BroadcastStatus;
  broadcastMessage: string;
  onGoLive: () => void;
  onStopLive: () => void;
  onOpenEditor: () => void;
  onOpenOutputSettings: () => void;
  floatingVisible: boolean;
  onToggleFloating: () => void;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
  songProgress: number;
  onToast: (msg: string) => void;
}

function eventTypeFromLabel(label: string): LiveEventEntry['type'] {
  const upper = label.toUpperCase();
  if (upper.includes('GIFT')) return 'gift';
  if (upper.includes('FOLLOW')) return 'follow';
  if (upper.includes('LIKE')) return 'like';
  if (upper.includes('SHARE')) return 'share';
  if (upper.includes('JOIN')) return 'join';
  return 'other';
}

export function StudioDashboard({
  language,
  outputPreset,
  outputConfig,
  captureReady,
  captureStream,
  onPrepareCapture,
  onStopCapture,
  testEvent,
  onTriggerEvent,
  broadcastStatus,
  broadcastMessage,
  onGoLive,
  onStopLive,
  onOpenEditor,
  onOpenOutputSettings,
  floatingVisible,
  onToggleFloating,
  nowPlaying,
  queue,
  songProgress,
  onToast,
}: StudioDashboardProps) {
  const en = language === 'en';
  const [testComment, setTestComment] = useState('Halo GEOZEN!');
  const [recording, setRecording] = useState(false);
  const [recordSeconds, setRecordSeconds] = useState(0);
  const compositorRef = useRef<CompositedOutputHandle | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);

  useEffect(() => {
    if (!recording) {
      setRecordSeconds(0);
      return;
    }
    const timer = window.setInterval(() => setRecordSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(timer);
  }, [recording]);

  useEffect(() => {
    return () => {
      if (recorderRef.current && recorderRef.current.state !== 'inactive') {
        recorderRef.current.stop();
      }
    };
  }, []);

  const isLive = broadcastStatus === 'live' || broadcastStatus === 'connecting';
  const visibleOverlayCount = outputPreset.layers.filter(
    (l) => l.visible && l.type !== 'Screen Capture' && l.type !== 'Game Capture'
  ).length;

  const statusTone =
    broadcastStatus === 'live'
      ? 'text-emerald-400 bg-emerald-500/10 border-emerald-500/25'
      : broadcastStatus === 'connecting'
        ? 'text-amber-300 bg-amber-500/10 border-amber-500/25'
        : broadcastStatus === 'error' || broadcastStatus === 'permission_required'
          ? 'text-rose-400 bg-rose-500/10 border-rose-500/25'
          : 'text-[var(--geo-muted)] bg-[var(--geo-surface-2)] border-[var(--geo-border)]';

  const handleToggleRecording = () => {
    if (recording) {
      recorderRef.current?.stop();
      setRecording(false);
      return;
    }

    if (typeof MediaRecorder === 'undefined') {
      onToast(
        en
          ? 'MediaRecorder is not supported in this browser.'
          : 'Perekam video tidak didukung di browser ini.'
      );
      return;
    }

    const canvasStream = compositorRef.current?.captureStream(outputConfig.fps === '60' ? 60 : 30);
    if (!canvasStream) {
      onToast(
        en ? 'Compositor canvas is not ready yet.' : 'Kanvas kompositor belum siap.'
      );
      return;
    }

    const combined = new MediaStream(canvasStream.getVideoTracks());
    // Attach audio tracks from screen capture if user shared tab/system audio
    if (captureStream) {
      captureStream.getAudioTracks().forEach((t) => combined.addTrack(t));
    }

    const candidates = [
      'video/webm;codecs=vp9,opus',
      'video/webm;codecs=vp8,opus',
      'video/webm;codecs=vp9',
      'video/webm',
    ];
    const mimeType = candidates.find((m) => MediaRecorder.isTypeSupported(m)) || '';

    try {
      const rec = new MediaRecorder(
        combined,
        mimeType
          ? { mimeType, videoBitsPerSecond: Math.max(800_000, (Number(outputConfig.bitrate) || 2500) * 1000) }
          : undefined
      );
      chunksRef.current = [];
      rec.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) chunksRef.current.push(ev.data);
      };
      rec.onstop = () => {
        const blob = new Blob(chunksRef.current, { type: mimeType || 'video/webm' });
        chunksRef.current = [];
        if (blob.size > 0) {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `geozen-output-${Date.now()}.webm`;
          a.click();
          window.setTimeout(() => URL.revokeObjectURL(url), 1000);
          onToast(
            en
              ? 'Composited output saved (screen + overlays).'
              : 'Output komposisi tersimpan (layar + overlay).'
          );
        }
      };
      rec.start(500);
      recorderRef.current = rec;
      setRecording(true);
      onToast(
        en
          ? 'Recording composited output (screen + overlays)…'
          : 'Merekam output komposisi (layar + overlay)…'
      );
    } catch {
      onToast(
        en ? 'Failed to start composited recording.' : 'Gagal memulai rekaman output.'
      );
    }
  };

  const handleCopyOverlayUrl = async () => {
    const url = `${window.location.origin}${window.location.pathname}?mode=overlay`;
    try {
      await navigator.clipboard.writeText(url);
      onToast(
        en
          ? 'Browser Source URL copied! Paste into OBS or TikTok LIVE Studio.'
          : 'URL Browser Source disalin! Tempel ke OBS / TikTok LIVE Studio.'
      );
    } catch {
      onToast(url);
    }
  };

  const fmtTime = (sec: number) =>
    `${String(Math.floor(sec / 60)).padStart(2, '0')}:${String(sec % 60).padStart(2, '0')}`;

  return (
    <div className="grid grid-cols-1 xl:grid-cols-12 gap-4 items-start">
      {/* Left: Real Composited Output Monitor (Screen Capture + ALL Overlays Baked) */}
      <section className="xl:col-span-5 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-3.5 space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <div className="min-w-0">
            <div className="text-[11px] font-medium text-[var(--geo-accent)] leading-none">
              {en ? 'Composited output' : 'Output komposisi (Layar + Overlay)'}
            </div>
            <div className="text-xs font-semibold text-[var(--geo-text)] mt-1 truncate">
              {outputPreset.name}
              <span className="text-[var(--geo-muted)] font-normal mx-1.5">·</span>
              <span className="font-mono text-[11px] text-[var(--geo-muted)] tabular-nums">
                {outputPreset.width}×{outputPreset.height}
              </span>
            </div>
          </div>
          <button
            type="button"
            onClick={onOpenEditor}
            className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-[var(--geo-border)] text-[11px] font-medium text-[var(--geo-accent)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap shrink-0"
          >
            <Maximize2 className="w-3 h-3" />
            {en ? 'Full Editor' : 'Editor Penuh'}
          </button>
        </div>

        <CompositedOutputCanvas
          ref={compositorRef}
          layers={outputPreset.layers}
          width={outputPreset.width}
          height={outputPreset.height}
          outputResolution={outputConfig.outputResolution}
          fps={outputConfig.fps}
          language={language}
          testEvent={testEvent}
          nowPlaying={nowPlaying}
          queue={queue}
          progressPercent={songProgress}
          captureStream={captureStream}
          maxHeightClass="h-[300px] sm:h-[380px]"
        />

        <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-[var(--geo-muted)]">
          <span className="flex items-center gap-1.5 truncate font-mono tabular-nums">
            <Monitor className="w-3 h-3 shrink-0" />
            {outputConfig.outputResolution} · {outputConfig.fps} FPS · {outputConfig.bitrate} kbps
          </span>
          <span className="flex items-center gap-1 shrink-0 font-mono tabular-nums">
            <Layers className="w-3 h-3 text-[var(--geo-accent)]" />
            {visibleOverlayCount} {en ? 'overlays baked' : 'overlay aktif'}
          </span>
        </div>

        {/* Capture + Baked Recording + Browser Source actions */}
        <div className="grid grid-cols-3 gap-1.5 pt-0.5">
          <button
            type="button"
            onClick={captureReady ? onStopCapture : onPrepareCapture}
            className={`flex items-center justify-center gap-1 px-2 py-1.5 rounded-lg text-[11px] font-medium border transition-colors whitespace-nowrap ${
              captureReady
                ? 'border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
                : 'border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]'
            }`}
          >
            <Monitor className="w-3 h-3 shrink-0" />
            {captureReady ? (en ? 'Stop' : 'Stop Layar') : en ? 'Capture' : 'Layar'}
          </button>

          <button
            type="button"
            onClick={handleToggleRecording}
            className={`flex items-center justify-center gap-1 px-2 py-1.5 rounded-lg text-[11px] font-medium border transition-colors whitespace-nowrap tabular-nums ${
              recording
                ? 'border-rose-500/50 bg-rose-500/15 text-rose-300'
                : 'border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]'
            }`}
          >
            <Circle className={`w-2.5 h-2.5 shrink-0 ${recording ? 'fill-rose-400 text-rose-400' : 'text-[var(--geo-accent)]'}`} />
            {recording ? fmtTime(recordSeconds) : en ? 'Record' : 'Rekam'}
          </button>

          <button
            type="button"
            onClick={handleCopyOverlayUrl}
            className="flex items-center justify-center gap-1 px-2 py-1.5 rounded-lg text-[11px] font-medium border border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap"
          >
            <Copy className="w-3 h-3 shrink-0 text-[var(--geo-accent)]" />
            {en ? 'Overlay URL' : 'URL Overlay'}
          </button>
        </div>
      </section>

      {/* Right: Compact Live Control Center (no Judul/Game/Deskripsi) + Event Simulation */}
      <div className="xl:col-span-7 flex flex-col gap-4">
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold text-[var(--geo-text)] leading-tight">
                {en ? 'LIVE Control Center' : 'Pusat Kontrol LIVE'}
              </h2>
              <p className="text-[11px] text-[var(--geo-muted)] mt-0.5">
                {en
                  ? 'Composited output combines screen capture with all visible overlay layers.'
                  : 'Output komposisi menggabungkan layar dengan semua layer overlay aktif.'}
              </p>
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={onToggleFloating}
                className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-[11px] font-medium transition-colors whitespace-nowrap shrink-0 ${
                  floatingVisible
                    ? 'border-[var(--geo-accent-border)] bg-[var(--geo-accent-soft)] text-[var(--geo-accent)]'
                    : 'border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]'
                }`}
              >
                <Radio className="w-3.5 h-3.5" />
                {floatingVisible ? (en ? 'Bubble On' : 'Bubble Aktif') : en ? 'Floating' : 'Bubble LIVE'}
              </button>
              <button
                type="button"
                onClick={onOpenOutputSettings}
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border border-[var(--geo-border)] text-[11px] font-medium text-[var(--geo-text)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap shrink-0"
              >
                <Settings className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
                {en ? 'Output Settings' : 'Setting Output'}
              </button>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {isLive ? (
              <button
                type="button"
                onClick={onStopLive}
                className="flex-1 min-w-[140px] flex items-center justify-center gap-1.5 px-4 py-2 rounded-lg border border-rose-500/40 text-rose-400 hover:bg-rose-500/10 text-xs font-semibold whitespace-nowrap"
              >
                <Square className="w-3.5 h-3.5 fill-current" />
                {en ? 'End LIVE' : 'Akhiri LIVE'}
              </button>
            ) : (
              <button
                type="button"
                onClick={onGoLive}
                disabled={broadcastStatus === 'stopping'}
                className="flex-1 min-w-[140px] flex items-center justify-center gap-1.5 px-4 py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90 disabled:opacity-50 text-xs font-semibold whitespace-nowrap"
              >
                <Play className="w-3.5 h-3.5 fill-current" />
                {en ? 'Start LIVE' : 'Mulai LIVE'}
              </button>
            )}
            <button
              type="button"
              onClick={onOpenOutputSettings}
              className="flex items-center justify-center gap-1.5 px-4 py-2 rounded-lg border border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] text-xs font-semibold whitespace-nowrap"
            >
              <Settings className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
              {en ? 'Configure Output' : 'Setting Output'}
            </button>
          </div>

          <div className={`border rounded-lg px-3 py-2 flex flex-wrap items-center justify-between gap-2 text-[11px] ${statusTone}`}>
            <span className="font-semibold uppercase tracking-wide shrink-0">
              {broadcastStatus}
            </span>
            <span className="text-[var(--geo-text)] truncate min-w-0 flex-1">
              {broadcastMessage}
            </span>
          </div>

          {/* Honest output pipeline summary */}
          <div className="rounded-lg bg-[var(--geo-surface-2)] border border-[var(--geo-border)] p-3 text-[11px] text-[var(--geo-muted)] space-y-1">
            <div className="font-semibold text-[var(--geo-text)]">
              {en ? 'How to output screen + overlays to RTMP' : 'Cara kirim Layar + Overlay ke RTMP'}
            </div>
            <p className="leading-relaxed">
              {en
                ? '1) Copy "Overlay URL" (?mode=overlay) into OBS / TikTok LIVE Studio as a transparent Browser Source so all overlays appear over your screen and go straight to RTMP. 2) Use "Record" above to export a composited .webm video directly from this canvas. Raw RTMP push straight from a browser requires a backend WebSocket-to-FFmpeg relay.'
                : '1) Klik "URL Overlay" lalu tempel ke OBS / TikTok LIVE Studio sebagai Browser Source transparan agar semua overlay ikut terkirim ke RTMP. 2) Klik "Rekam" untuk menguji & menyimpan hasil video komposisi (layar + semua overlay). Push RTMP langsung dari browser memerlukan relay server WebSocket → FFmpeg.'}
            </p>
          </div>
        </section>

        {/* Compact Event & Comment Simulator */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-2.5">
          <div className="flex items-center justify-between gap-2">
            <h3 className="text-sm font-semibold text-[var(--geo-text)]">
              {en ? 'Event & Comment Test' : 'Uji Event & Komentar'}
            </h3>
            <span className="text-[11px] text-[var(--geo-muted)]">
              {en ? 'Updates alert & floating bubble' : 'Muncul di alert, komposisi & bubble'}
            </span>
          </div>

          <form
            onSubmit={(e) => {
              e.preventDefault();
              const msg = testComment.trim();
              if (!msg) return;
              onTriggerEvent('comment', '@viewer', msg, 'COMMENT');
            }}
            className="flex gap-2"
          >
            <input
              type="text"
              value={testComment}
              onChange={(e) => setTestComment(e.target.value)}
              placeholder={en ? 'Enter test comment' : 'Tulis komentar uji'}
              className="flex-1 bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-1.5 text-xs text-[var(--geo-text)] focus:outline-none focus:ring-1 focus:ring-[var(--geo-accent)]"
            />
            <button
              type="submit"
              disabled={!testComment.trim()}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold disabled:opacity-40 whitespace-nowrap shrink-0"
            >
              <MessageSquare className="w-3.5 h-3.5" />
              {en ? 'Send' : 'Kirim'}
            </button>
          </form>

          <div className="grid grid-cols-3 sm:grid-cols-6 gap-1.5">
            {SIMULATED_EVENTS.flat().map((event) => (
              <button
                key={event}
                type="button"
                onClick={() =>
                  onTriggerEvent(
                    eventTypeFromLabel(event),
                    '@viewer',
                    event === 'GIFT'
                      ? en
                        ? 'Sent Rose (1 coin)'
                        : 'Mengirim Rose (1 koin)'
                      : event === 'FOLLOW'
                        ? en
                          ? 'Started following'
                          : 'Mulai mengikuti'
                        : `${event} · Event simulasi`,
                    event
                  )
                }
                className="px-1.5 py-1.5 text-[10px] font-medium rounded-md border border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] hover:text-[var(--geo-accent)] transition-colors truncate"
              >
                {event}
              </button>
            ))}
          </div>

          <div className="rounded-lg bg-[var(--geo-surface-2)] border border-[var(--geo-border)] px-3 py-2 flex items-center justify-between gap-3 text-xs">
            <span className="text-[11px] font-medium text-[var(--geo-accent)] shrink-0">
              {en ? 'Latest alert' : 'Alert terakhir'}
            </span>
            <span className="text-[var(--geo-text)] truncate">{testEvent}</span>
          </div>
        </section>
      </div>
    </div>
  );
}
