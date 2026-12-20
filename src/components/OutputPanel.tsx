import { useEffect, useState } from 'react';
import {
  Activity,
  ChevronDown,
  ChevronUp,
  Eye,
  EyeOff,
  Gauge,
  Monitor,
  Play,
  Square,
  Volume2,
} from 'lucide-react';
import type {
  AudioMixerSettings,
  BroadcastStatus,
  FloatingMonitorSettings,
  Language,
  NetworkRecommendation,
  OutputCodec,
  OutputConfig,
  OutputEncoder,
  OutputFps,
  OutputOrientation,
  OutputResolution,
  QualityMode,
} from '../types/geozen';

interface OutputPanelProps {
  language: Language;
  broadcastStatus: BroadcastStatus;
  broadcastMessage: string;
  onGoLive: () => void;
  onStopLive: () => void;
  outputConfig: OutputConfig;
  onUpdateOutputConfig: (patch: Partial<OutputConfig>) => void;
  onSaveRtmp: () => void;
  canvasWidth: number;
  canvasHeight: number;
  onCanvasSizeChange: (w: number, h: number) => void;
  captureReady: boolean;
  onPrepareCapture: () => void;
  onStopCapture: () => void;
  audioMixer: AudioMixerSettings;
  onUpdateAudioMixer: (patch: Partial<AudioMixerSettings>) => void;
  floatingMonitor: FloatingMonitorSettings;
  onUpdateFloatingMonitor: (patch: Partial<FloatingMonitorSettings>) => void;
  floatingVisible: boolean;
  onToggleFloating: () => void;
  recommendation: NetworkRecommendation | null;
  onSetRecommendation: (rec: NetworkRecommendation) => void;
  onApplyRecommendation: () => void;
}

export function OutputPanel({
  language,
  broadcastStatus,
  broadcastMessage,
  onGoLive,
  onStopLive,
  outputConfig,
  onUpdateOutputConfig,
  onSaveRtmp,
  canvasWidth,
  canvasHeight,
  onCanvasSizeChange,
  captureReady,
  onPrepareCapture,
  onStopCapture,
  audioMixer,
  onUpdateAudioMixer,
  floatingMonitor,
  onUpdateFloatingMonitor,
  floatingVisible,
  onToggleFloating,
  recommendation,
  onSetRecommendation,
  onApplyRecommendation,
}: OutputPanelProps) {
  const en = language === 'en';
  const [revealKey, setRevealKey] = useState(false);
  const [canvasW, setCanvasW] = useState(String(canvasWidth));
  const [canvasH, setCanvasH] = useState(String(canvasHeight));
  const [editingCanvas, setEditingCanvas] = useState(false);
  const [testingPerf, setTestingPerf] = useState(false);
  const [testStage, setTestStage] = useState<'idle' | 'device' | 'network' | 'done'>('idle');
  const [uploadMbps, setUploadMbps] = useState<number | null>(null);
  const [deviceReport, setDeviceReport] = useState<string[]>([]);
  const [testMessage, setTestMessage] = useState('');
  const [expandedGroup, setExpandedGroup] = useState<string | null>('bubble');

  // Browser runtime device info (honest, real APIs only)
  const [runtimeInfo, setRuntimeInfo] = useState<{
    cores: number | null;
    memoryGb: number | null;
    batteryLevel: number | null;
    charging: boolean | null;
  }>({
    cores: typeof navigator !== 'undefined' ? navigator.hardwareConcurrency || null : null,
    memoryGb:
      typeof navigator !== 'undefined' && 'deviceMemory' in navigator
        ? Number((navigator as unknown as { deviceMemory?: number }).deviceMemory) || null
        : null,
    batteryLevel: null,
    charging: null,
  });

  useEffect(() => {
    setCanvasW(String(canvasWidth));
    setCanvasH(String(canvasHeight));
  }, [canvasWidth, canvasHeight]);

  useEffect(() => {
    const nav = navigator as unknown as {
      getBattery?: () => Promise<{ level: number; charging: boolean }>;
    };
    if (!nav.getBattery) return;
    let active = true;
    const poll = () => {
      nav
        .getBattery?.()
        .then((b) => {
          if (active) {
            setRuntimeInfo((prev) => ({
              ...prev,
              batteryLevel: Math.round(b.level * 100),
              charging: b.charging,
            }));
          }
        })
        .catch(() => {});
    };
    poll();
    const timer = setInterval(poll, 5000);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, []);

  const isLive = broadcastStatus === 'live' || broadcastStatus === 'connecting';

  const bitrateNum = Number(outputConfig.bitrate) || 0;
  const warnings: string[] = [];
  if (outputConfig.outputResolution === '1080p' && outputConfig.fps === '60') {
    warnings.push(
      en
        ? '1080p60 is demanding on many devices; start with 720p30.'
        : '1080p60 berat untuk banyak perangkat; mulai dengan 720p30.'
    );
  }
  if (outputConfig.encoder === 'Software') {
    warnings.push(
      en
        ? 'Software encoding can increase device heat and CPU load.'
        : 'Software encoder dapat meningkatkan panas dan beban CPU.'
    );
  }
  if (outputConfig.codec === 'H.265') {
    warnings.push(
      en
        ? 'H.265 is not supported by all LIVE destinations; H.264 is more compatible.'
        : 'H.265 belum didukung semua tujuan LIVE; H.264 lebih kompatibel.'
    );
  }
  if (bitrateNum > 8000) {
    warnings.push(
      en
        ? 'Bitrates above 8000 kbps may be rejected or overload upload bandwidth.'
        : 'Bitrate di atas 8000 kbps bisa ditolak atau membebani upload.'
    );
  }
  if (bitrateNum > 0 && bitrateNum < 1000) {
    warnings.push(
      en
        ? 'Very low bitrate; video quality may degrade significantly.'
        : 'Bitrate sangat rendah; kualitas video bisa turun.'
    );
  }

  const runPerformanceTest = async () => {
    setTestingPerf(true);
    setTestStage('device');
    setTestMessage('');
    setUploadMbps(null);

    const report: string[] = [];
    report.push(`User Agent: ${navigator.userAgent.slice(0, 72)}...`);
    report.push(`CPU Cores: ${navigator.hardwareConcurrency || 'Unavailable'}`);
    const hasMediaRecorder = typeof MediaRecorder !== 'undefined';
    if (hasMediaRecorder) {
      const avc = MediaRecorder.isTypeSupported('video/webm;codecs=h264') ||
        MediaRecorder.isTypeSupported('video/mp4;codecs=avc1');
      const vp9 = MediaRecorder.isTypeSupported('video/webm;codecs=vp9');
      const vp8 = MediaRecorder.isTypeSupported('video/webm;codecs=vp8');
      report.push(`MediaRecorder H.264/AVC: ${avc ? 'supported' : 'not reported'}`);
      report.push(`MediaRecorder VP9/VP8: VP9=${vp9 ? 'yes' : 'no'}, VP8=${vp8 ? 'yes' : 'no'}`);
    } else {
      report.push('MediaRecorder API: unavailable in this browser');
    }
    report.push(
      `getDisplayMedia: ${typeof navigator.mediaDevices?.getDisplayMedia === 'function' ? 'available' : 'unavailable'}`
    );
    setDeviceReport(report);

    setTestStage('network');
    try {
      const payload = new Uint8Array(500_000);
      const start = performance.now();
      const response = await fetch('https://speed.cloudflare.com/__up', {
        method: 'POST',
        body: payload,
        headers: { 'Content-Type': 'application/octet-stream' },
      });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const seconds = Math.max(0.05, (performance.now() - start) / 1000);
      const mbps = (payload.byteLength * 8) / seconds / 1_000_000;
      setUploadMbps(mbps);
      const safe = Math.min(8, mbps * 0.65);
      const rec: NetworkRecommendation =
        safe >= 4.5
          ? {
              resolution: '1080p',
              fps: '30',
              bitrate: String(Math.round(Math.max(3000, Math.min(6000, safe * 1000)))),
            }
          : safe >= 2.0
            ? {
                resolution: '720p',
                fps: '30',
                bitrate: String(Math.round(Math.max(1500, Math.min(3000, safe * 1000)))),
              }
            : {
                resolution: '480p',
                fps: '30',
                bitrate: String(Math.round(Math.max(700, Math.min(1500, safe * 1000)))),
              };
      onSetRecommendation(rec);
      setTestMessage(
        en
          ? 'Upload test complete. Recommendation uses 65% of measured upload as headroom.'
          : 'Tes upload selesai. Rekomendasi memakai 65% upload sebagai cadangan.'
      );
    } catch (err) {
      setTestMessage(
        en
          ? `Network upload test could not reach the test endpoint (${err instanceof Error ? err.message : 'blocked'}). Browser capability scan completed above.`
          : `Tes upload tidak dapat menjangkau endpoint (${err instanceof Error ? err.message : 'diblokir'}). Pemeriksaan kompatibilitas browser selesai di atas.`
      );
    } finally {
      setTestStage('done');
      setTestingPerf(false);
    }
  };

  const applyQualityMode = (mode: QualityMode) => {
    if (mode === 'Automatic') {
      onUpdateOutputConfig({
        qualityMode: mode,
        outputResolution: recommendation?.resolution ?? '720p',
        fps: recommendation?.fps ?? '30',
        bitrate: recommendation?.bitrate ?? '2500',
      });
    } else if (mode === 'Light') {
      onUpdateOutputConfig({ qualityMode: mode, outputResolution: '480p', fps: '30', bitrate: '1200' });
    } else if (mode === 'Heavy') {
      onUpdateOutputConfig({ qualityMode: mode, outputResolution: '1080p', fps: '30', bitrate: '4500' });
    }
  };

  return (
    <div className="space-y-4">
      {/* Broadcast status banner */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="text-xs font-semibold uppercase tracking-wider text-[var(--geo-accent)]">
            {broadcastStatus}
          </div>
          <div className="text-sm text-[var(--geo-text)]">{broadcastMessage}</div>
          <p className="text-xs text-[var(--geo-muted)]">
            {en
              ? 'TikTok profile login does not publish a stream. Output is configured for an authorized RTMP/RTMPS destination.'
              : 'Login profil TikTok tidak mengirim siaran. Konfigurasi ini menggunakan tujuan RTMP/RTMPS yang diizinkan.'}
          </p>
        </div>
        <button
          type="button"
          onClick={isLive ? onStopLive : onGoLive}
          className={`flex items-center justify-center gap-2 px-5 py-2.5 rounded-lg text-sm font-semibold whitespace-nowrap shrink-0 ${
            isLive
              ? 'border border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
              : 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90'
          }`}
        >
          {isLive ? <Square className="w-4 h-4 fill-current" /> : <Play className="w-4 h-4 fill-current" />}
          {isLive ? (en ? 'Stop LIVE' : 'Hentikan LIVE') : en ? 'Start LIVE' : 'Mulai LIVE'}
        </button>
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 items-start">
        {/* Stream Destination */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div>
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Broadcast destination' : 'Destinasi siaran'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)] mt-0.5">
              {en ? 'RTMP/RTMPS server URL and stream key.' : 'URL dan stream key RTMP/RTMPS.'}
            </p>
          </div>

          <label className="block space-y-1.5">
            <span className="text-xs text-[var(--geo-muted)]">Server URL (rtmp:// / rtmps://)</span>
            <input
              type="text"
              value={outputConfig.rtmpUrl}
              onChange={(e) => onUpdateOutputConfig({ rtmpUrl: e.target.value, rtmpSaved: false })}
              placeholder="rtmps://example.com/live"
              className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2 text-sm font-mono text-[var(--geo-text)]"
            />
          </label>

          <label className="block space-y-1.5">
            <span className="text-xs text-[var(--geo-muted)]">Stream key</span>
            <div className="relative">
              <input
                type={revealKey ? 'text' : 'password'}
                value={outputConfig.streamKey}
                onChange={(e) =>
                  onUpdateOutputConfig({ streamKey: e.target.value, rtmpSaved: false })
                }
                placeholder="••••••••••••"
                className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg pl-3.5 pr-10 py-2 text-sm font-mono text-[var(--geo-text)]"
              />
              <button
                type="button"
                onClick={() => setRevealKey((v) => !v)}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
                aria-label={revealKey ? 'Hide key' : 'Show key'}
              >
                {revealKey ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
          </label>

          <button
            type="button"
            onClick={onSaveRtmp}
            className="w-full py-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold hover:opacity-90"
          >
            {outputConfig.rtmpSaved
              ? en
                ? 'Output saved'
                : 'Output tersimpan'
              : en
                ? 'Save RTMP output'
                : 'Simpan output RTMP'}
          </button>
          <p className="text-[11px] text-[var(--geo-muted)]">
            {en
              ? 'Note: Browsers cannot send raw RTMP sockets directly. This saves your validated destination config locally for relay or companion encoder use.'
              : 'Catatan: Browser tidak dapat mengirim RTMP langsung. Konfigurasi ini disimpan secara lokal untuk relay atau encoder pendamping.'}
          </p>
        </section>

        {/* Capture & Canvas */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div>
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Capture & Canvas' : 'Capture & Kanvas'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)] mt-0.5">
              {en
                ? 'Overlay design dimensions and browser screen capture permission.'
                : 'Ukuran desain overlay dan izin capture layar browser.'}
            </p>
          </div>

          <div className="flex items-center justify-between gap-3 py-2 border-b border-[var(--geo-border)]">
            <div>
              <div className="text-sm font-medium text-[var(--geo-text)]">
                {en ? 'Overlay canvas' : 'Kanvas overlay'}
              </div>
              <div className="text-xs font-mono tabular-nums text-[var(--geo-muted)]">
                {canvasWidth} × {canvasHeight} px
              </div>
            </div>
            <button
              type="button"
              onClick={() => setEditingCanvas((v) => !v)}
              className="px-3 py-1.5 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]"
            >
              {en ? 'Resize' : 'Ukuran'}
            </button>
          </div>

          {editingCanvas && (
            <div className="grid grid-cols-3 gap-2 items-end">
              <label className="text-xs space-y-1">
                <span className="text-[var(--geo-muted)]">W</span>
                <input
                  type="number"
                  value={canvasW}
                  onChange={(e) => setCanvasW(e.target.value)}
                  className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-1.5 font-mono text-xs text-[var(--geo-text)]"
                />
              </label>
              <label className="text-xs space-y-1">
                <span className="text-[var(--geo-muted)]">H</span>
                <input
                  type="number"
                  value={canvasH}
                  onChange={(e) => setCanvasH(e.target.value)}
                  className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-1.5 font-mono text-xs text-[var(--geo-text)]"
                />
              </label>
              <button
                type="button"
                onClick={() => {
                  const w = Number(canvasW);
                  const h = Number(canvasH);
                  if (w >= 240 && w <= 7680 && h >= 240 && h <= 7680) {
                    onCanvasSizeChange(Math.round(w), Math.round(h));
                    setEditingCanvas(false);
                  }
                }}
                className="py-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold"
              >
                {en ? 'Save' : 'Simpan'}
              </button>
            </div>
          )}

          <div className="flex items-center justify-between gap-3 py-2">
            <div className="min-w-0">
              <div className="text-sm font-medium text-[var(--geo-text)] flex items-center gap-2">
                <Monitor className="w-4 h-4 text-[var(--geo-accent)] shrink-0" />
                {en ? 'Screen capture' : 'Capture layar'}
              </div>
              <div className="text-xs text-[var(--geo-muted)] mt-0.5">
                {captureReady
                  ? en
                    ? 'Active browser screen share is streaming into preview.'
                    : 'Berbagi layar aktif dan ditampilkan di preview.'
                  : en
                    ? 'Share a display, window, or browser tab to preview under your overlays.'
                    : 'Bagikan layar, jendela, atau tab untuk preview di bawah overlay.'}
              </div>
            </div>
            {captureReady ? (
              <button
                type="button"
                onClick={onStopCapture}
                className="px-3.5 py-2 text-xs font-medium rounded-lg border border-rose-500/40 text-rose-400 hover:bg-rose-500/10 whitespace-nowrap shrink-0"
              >
                {en ? 'Stop' : 'Berhenti'}
              </button>
            ) : (
              <button
                type="button"
                onClick={onPrepareCapture}
                className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-[var(--geo-accent-border)] text-[var(--geo-accent)] hover:bg-[var(--geo-accent-soft)] whitespace-nowrap shrink-0"
              >
                {en ? 'Prepare' : 'Siapkan'}
              </button>
            )}
          </div>
        </section>

        {/* Video Profile */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div>
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Video profile' : 'Profil video'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)] mt-0.5">
              {en
                ? 'Choose a lighter initial profile to reduce heat and dropped frames.'
                : 'Profil awal yang lebih ringan untuk mengurangi panas dan putus siaran.'}
            </p>
          </div>

          <SegmentedRow<OutputOrientation>
            label={en ? 'Orientation' : 'Orientasi output'}
            value={outputConfig.outputOrientation}
            options={[
              { value: 'Portrait', label: en ? 'Portrait' : 'Vertikal' },
              { value: 'Landscape', label: en ? 'Landscape' : 'Horizontal' },
              { value: 'Follow preset', label: en ? 'Follow canvas' : 'Ikuti canvas' },
            ]}
            onChange={(v) => onUpdateOutputConfig({ outputOrientation: v })}
          />

          <SegmentedRow<QualityMode>
            label={en ? 'Quality preset' : 'Kualitas'}
            value={outputConfig.qualityMode}
            options={[
              { value: 'Automatic', label: en ? 'Automatic' : 'Otomatis' },
              { value: 'Light', label: en ? 'Light' : 'Ringan' },
              { value: 'Heavy', label: en ? 'High' : 'Tinggi' },
            ]}
            onChange={applyQualityMode}
          />

          <SegmentedRow<OutputResolution>
            label={en ? 'Resolution' : 'Resolusi output'}
            value={outputConfig.outputResolution}
            options={[
              { value: '480p', label: '480p' },
              { value: '720p', label: '720p' },
              { value: '1080p', label: '1080p' },
            ]}
            onChange={(v) => onUpdateOutputConfig({ outputResolution: v, qualityMode: 'Custom' })}
          />

          <SegmentedRow<OutputFps>
            label="FPS"
            value={outputConfig.fps}
            options={[
              { value: '30', label: '30 FPS' },
              { value: '60', label: '60 FPS' },
            ]}
            onChange={(v) => onUpdateOutputConfig({ fps: v, qualityMode: 'Custom' })}
          />

          <label className="block space-y-1.5">
            <span className="text-xs font-medium text-[var(--geo-muted)]">Bitrate (kbps)</span>
            <input
              type="number"
              value={outputConfig.bitrate}
              onChange={(e) =>
                onUpdateOutputConfig({
                  bitrate: e.target.value.replace(/\D/g, '').slice(0, 5),
                  qualityMode: 'Custom',
                })
              }
              className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2 text-sm font-mono tabular-nums text-[var(--geo-text)]"
            />
          </label>

          <div className="grid grid-cols-2 gap-3">
            <SegmentedRow<OutputCodec>
              label="Codec"
              value={outputConfig.codec}
              options={[
                { value: 'H.264', label: 'H.264' },
                { value: 'H.265', label: 'H.265' },
              ]}
              onChange={(v) => onUpdateOutputConfig({ codec: v })}
            />
            <SegmentedRow<OutputEncoder>
              label="Encoder"
              value={outputConfig.encoder}
              options={[
                { value: 'Auto', label: 'Auto' },
                { value: 'Hardware', label: 'HW' },
                { value: 'Software', label: 'SW' },
              ]}
              onChange={(v) => onUpdateOutputConfig({ encoder: v })}
            />
          </div>

          {warnings.length > 0 && (
            <ul className="space-y-1 pt-2 border-t border-[var(--geo-border)]">
              {warnings.map((w) => (
                <li key={w} className="text-xs text-amber-300">
                  · {w}
                </li>
              ))}
            </ul>
          )}
        </section>

        {/* Audio Output & Mixer */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div className="flex items-start gap-2.5">
            <Volume2 className="w-4 h-4 text-[var(--geo-accent)] mt-0.5 shrink-0" />
            <div>
              <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
                {en ? 'Audio Output & Mixer' : 'Audio Output & Mixer'}
              </h3>
              <p className="text-xs text-[var(--geo-muted)] mt-0.5">
                {en
                  ? 'Broadcast music level is independent from local headphone monitor level.'
                  : 'Level musik siaran berbeda dari level monitor headphone.'}
              </p>
            </div>
          </div>

          <div className="space-y-3.5">
            <AudioLevelRow
              label={en ? 'Microphone' : 'Mikrofon'}
              value={audioMixer.microphone}
              onChange={(v) => onUpdateAudioMixer({ microphone: v })}
            />
            <AudioLevelRow
              label={en ? 'Device / game audio' : 'Audio perangkat / game'}
              value={audioMixer.gameAudio}
              onChange={(v) => onUpdateAudioMixer({ gameAudio: v })}
            />
            <AudioLevelRow
              label={en ? 'Music to broadcast' : 'Musik ke siaran'}
              value={audioMixer.liveMusic}
              onChange={(v) => onUpdateAudioMixer({ liveMusic: v })}
            />
            <AudioLevelRow
              label={en ? 'Local music monitor' : 'Monitor musik lokal'}
              value={audioMixer.localMusic}
              onChange={(v) => onUpdateAudioMixer({ localMusic: v })}
            />
          </div>

          <div className="pt-3 border-t border-[var(--geo-border)] space-y-2 text-xs">
            <label className="flex items-center justify-between gap-2 cursor-pointer">
              <div>
                <div className="font-medium text-[var(--geo-text)]">Echo cancellation</div>
                <div className="text-[11px] text-[var(--geo-muted)]">
                  {en ? 'Reduces microphone echo.' : 'Mengurangi gema mikrofon.'}
                </div>
              </div>
              <input
                type="checkbox"
                checked={audioMixer.echoCancellation}
                onChange={(e) => onUpdateAudioMixer({ echoCancellation: e.target.checked })}
                className="w-4 h-4 accent-[var(--geo-accent)]"
              />
            </label>
            <label className="flex items-center justify-between gap-2 cursor-pointer">
              <div>
                <div className="font-medium text-[var(--geo-text)]">Noise suppression</div>
                <div className="text-[11px] text-[var(--geo-muted)]">
                  {en ? 'Reduces background noise.' : 'Mengurangi suara latar mikrofon.'}
                </div>
              </div>
              <input
                type="checkbox"
                checked={audioMixer.noiseSuppression}
                onChange={(e) => onUpdateAudioMixer({ noiseSuppression: e.target.checked })}
                className="w-4 h-4 accent-[var(--geo-accent)]"
              />
            </label>
          </div>
        </section>
      </div>

      {/* Device Health & Speed Test */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 items-start">
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-2.5">
          <div className="flex items-center gap-2">
            <Activity className="w-4 h-4 text-[var(--geo-accent)]" />
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Device Health' : 'Kondisi Perangkat'}
            </h3>
          </div>
          <div className="divide-y divide-[var(--geo-border)] text-xs">
            <div className="flex justify-between py-2">
              <span className="text-[var(--geo-muted)]">{en ? 'CPU logical cores' : 'Core CPU logis'}</span>
              <span className="font-mono tabular-nums text-[var(--geo-text)]">
                {runtimeInfo.cores ?? (en ? 'Unavailable' : 'Tidak tersedia')}
              </span>
            </div>
            <div className="flex justify-between py-2">
              <span className="text-[var(--geo-muted)]">{en ? 'Reported RAM' : 'RAM terdeteksi'}</span>
              <span className="font-mono tabular-nums text-[var(--geo-text)]">
                {runtimeInfo.memoryGb ? `~${runtimeInfo.memoryGb} GB` : en ? 'Unavailable' : 'Tidak tersedia'}
              </span>
            </div>
            <div className="flex justify-between py-2">
              <span className="text-[var(--geo-muted)]">{en ? 'Battery' : 'Baterai'}</span>
              <span className="font-mono tabular-nums text-[var(--geo-text)]">
                {runtimeInfo.batteryLevel !== null
                  ? `${runtimeInfo.batteryLevel}%${runtimeInfo.charging ? (en ? ' (Charging)' : ' (Mengisi)') : ''}`
                  : en
                    ? 'Unavailable'
                    : 'Tidak tersedia'}
              </span>
            </div>
          </div>
          <p className="text-[11px] text-[var(--geo-muted)]">
            {en
              ? 'Browser runtime values only. Thermal status and hardware battery temperature require native Android access.'
              : 'Nilai runtime browser saja. Status termal dan suhu baterai fisik memerlukan akses Android native.'}
          </p>
        </section>

        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3">
          <div className="flex items-center gap-2">
            <Gauge className="w-4 h-4 text-[var(--geo-accent)]" />
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Performance & Compatibility Test' : 'Tes Performa & Kompatibilitas'}
            </h3>
          </div>
          <p className="text-xs text-[var(--geo-muted)]">
            {en
              ? 'Checks browser codec support and runs a small upload test.'
              : 'Cek dukungan codec browser lalu uji kecepatan upload.'}
          </p>
          <div className="flex items-center justify-between py-2 px-3 rounded-lg bg-[var(--geo-surface-2)]">
            <span className="text-xs text-[var(--geo-muted)]">
              {en ? 'Internet upload' : 'Upload internet'}
            </span>
            <span className="text-sm font-mono font-semibold tabular-nums text-[var(--geo-accent)]">
              {uploadMbps !== null ? `${uploadMbps.toFixed(2)} Mbps` : '—'}
            </span>
          </div>

          {deviceReport.length > 0 && (
            <div className="text-[11px] font-mono text-[var(--geo-muted)] space-y-1 bg-[var(--geo-surface-2)] p-3 rounded-lg">
              {deviceReport.map((line) => (
                <div key={line} className="truncate">
                  {line}
                </div>
              ))}
            </div>
          )}

          {testingPerf && (
            <div className="text-xs text-[var(--geo-accent)]">
              {testStage === 'device'
                ? en
                  ? 'Step 1/2 · Checking browser codecs…'
                  : 'Tahap 1/2 · Memeriksa codec browser…'
                : en
                  ? 'Step 2/2 · Testing upload speed…'
                  : 'Tahap 2/2 · Menguji kecepatan upload…'}
            </div>
          )}

          <button
            type="button"
            disabled={testingPerf}
            onClick={runPerformanceTest}
            className="w-full py-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold hover:opacity-90 disabled:opacity-50"
          >
            {testingPerf
              ? en
                ? 'Testing…'
                : 'Sedang menguji…'
              : en
                ? 'Run Performance Test'
                : 'Test Performa'}
          </button>

          {testMessage && <p className="text-xs text-[var(--geo-muted)]">{testMessage}</p>}

          {recommendation && (
            <div className="rounded-lg border border-[var(--geo-accent-border)] bg-[var(--geo-accent-soft)] p-3.5 flex flex-wrap items-center justify-between gap-3">
              <div>
                <div className="text-[11px] font-medium text-[var(--geo-accent)]">
                  {en ? 'Recommended profile' : 'Saran perangkat & jaringan'}
                </div>
                <div className="text-sm font-mono font-semibold text-[var(--geo-text)] tabular-nums">
                  {recommendation.resolution} · {recommendation.fps} FPS · {recommendation.bitrate} kbps
                </div>
              </div>
              <button
                type="button"
                onClick={onApplyRecommendation}
                className="px-3 py-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold whitespace-nowrap"
              >
                {en ? 'Apply' : 'Pakai'}
              </button>
            </div>
          )}
        </section>
      </div>

      {/* Floating Monitor & LIVE Bubble Settings */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3.5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'Floating Monitor & LIVE Bubble' : 'Floating Monitor & Gelembung LIVE'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)] mt-0.5">
              {en
                ? 'Launch the draggable TikTok LIVE-style bubble and configure its layout.'
                : 'Tampilkan gelembung mengambang ala TikTok LIVE dan atur tampilannya.'}
            </p>
          </div>
          <button
            type="button"
            onClick={onToggleFloating}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
              floatingVisible
                ? 'border border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
                : 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90'
            }`}
          >
            {floatingVisible
              ? en
                ? 'Hide Floating Bubble'
                : 'Tutup Floating'
              : en
                ? 'Show Floating Bubble'
                : 'Buka Floating'}
          </button>
        </div>

        {/* Simulated live preview */}
        <div className="rounded-xl bg-[#0C121D] border border-slate-800 p-4 space-y-3">
          <div className="text-[11px] font-medium text-[var(--geo-accent)]">
            {en ? 'Simulated preview' : 'Simulasi tampilan'}
          </div>
          <div className="flex items-center gap-4">
            <div
              className="rounded-full flex items-center justify-center border border-[var(--geo-accent)] text-[#151923] font-bold text-xs shrink-0"
              style={{
                width: `${floatingMonitor.bubbleSize}px`,
                height: `${floatingMonitor.bubbleSize}px`,
                backgroundColor: `rgba(224, 177, 90, ${floatingMonitor.bubbleIdleAlpha})`,
              }}
            >
              GZ
            </div>
            <div
              className="rounded-lg p-2.5 space-y-1 max-w-full overflow-hidden border border-white/10"
              style={{
                width: `${Math.min(340, floatingMonitor.popupWidth)}px`,
                backgroundColor: `rgba(23, 30, 42, ${floatingMonitor.popupBackground})`,
                fontSize: `${floatingMonitor.popupTextSize}px`,
              }}
            >
              {floatingMonitor.popupEnabled && floatingMonitor.popupComments && (
                <div className="text-white truncate" style={{ opacity: floatingMonitor.popupOpacity }}>
                  Komentar · @viewer: Halo bre!
                </div>
              )}
              {floatingMonitor.popupEnabled && floatingMonitor.popupGifts && (
                <div className="text-amber-300 truncate" style={{ opacity: floatingMonitor.popupOpacity }}>
                  Gift · @viewer mengirim Rose
                </div>
              )}
              {floatingMonitor.popupEnabled && floatingMonitor.popupFollows && (
                <div className="text-emerald-400 truncate" style={{ opacity: floatingMonitor.popupOpacity }}>
                  Follow · @viewer mengikuti
                </div>
              )}
              {(!floatingMonitor.popupEnabled ||
                (!floatingMonitor.popupComments &&
                  !floatingMonitor.popupGifts &&
                  !floatingMonitor.popupFollows)) && (
                <div className="text-slate-400 text-xs">
                  {en ? 'Event popups hidden' : 'Popup event disembunyikan'}
                </div>
              )}
            </div>
          </div>
          <div
            className="rounded-lg p-3 space-y-1 border border-white/10"
            style={{
              backgroundColor: `rgba(23, 30, 42, ${floatingMonitor.masterOpacity})`,
              fontSize: `${floatingMonitor.masterTextSize}px`,
            }}
          >
            <div className="font-semibold text-[var(--geo-accent)]">GEOZEN · LIVE MONITOR</div>
            <div className="text-white">Komentar masuk: Halo, suaranya jelas!</div>
            <div className="text-slate-300">
              {floatingMonitor.maxEvents} event · {floatingMonitor.masterWidth} ×{' '}
              {floatingMonitor.masterHeight} dp
            </div>
          </div>
        </div>

        <div className="space-y-2">
          <CollapsibleGroup
            title={en ? 'LIVE Bubble' : 'Gelembung LIVE'}
            open={expandedGroup === 'bubble'}
            onToggle={() => setExpandedGroup(expandedGroup === 'bubble' ? null : 'bubble')}
          >
            <AudioLevelRow
              label={en ? 'Bubble size' : 'Ukuran gelembung'}
              value={(floatingMonitor.bubbleSize - 42) / (82 - 42)}
              display={`${floatingMonitor.bubbleSize} dp`}
              onChange={(v) =>
                onUpdateFloatingMonitor({ bubbleSize: Math.round(42 + v * (82 - 42)) })
              }
            />
            <AudioLevelRow
              label={en ? 'Idle opacity' : 'Opacity saat diam'}
              value={floatingMonitor.bubbleIdleAlpha}
              onChange={(v) => onUpdateFloatingMonitor({ bubbleIdleAlpha: v })}
            />
          </CollapsibleGroup>

          <CollapsibleGroup
            title={en ? 'Event Popups' : 'Notifikasi komentar, gift & follow'}
            open={expandedGroup === 'popup'}
            onToggle={() => setExpandedGroup(expandedGroup === 'popup' ? null : 'popup')}
          >
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-xs pb-2">
              <label className="flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={floatingMonitor.popupEnabled}
                  onChange={(e) => onUpdateFloatingMonitor({ popupEnabled: e.target.checked })}
                  className="accent-[var(--geo-accent)]"
                />
                <span>{en ? 'Enabled' : 'Aktif'}</span>
              </label>
              <label className="flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={floatingMonitor.popupComments}
                  onChange={(e) => onUpdateFloatingMonitor({ popupComments: e.target.checked })}
                  className="accent-[var(--geo-accent)]"
                />
                <span>{en ? 'Comments' : 'Komentar'}</span>
              </label>
              <label className="flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={floatingMonitor.popupGifts}
                  onChange={(e) => onUpdateFloatingMonitor({ popupGifts: e.target.checked })}
                  className="accent-[var(--geo-accent)]"
                />
                <span>Gift</span>
              </label>
              <label className="flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={floatingMonitor.popupFollows}
                  onChange={(e) => onUpdateFloatingMonitor({ popupFollows: e.target.checked })}
                  className="accent-[var(--geo-accent)]"
                />
                <span>Follow</span>
              </label>
            </div>
            <AudioLevelRow
              label={en ? 'Popup duration' : 'Lama tampil'}
              value={(floatingMonitor.popupDuration - 1) / 11}
              display={`${floatingMonitor.popupDuration}s`}
              onChange={(v) => onUpdateFloatingMonitor({ popupDuration: Math.round(1 + v * 11) })}
            />
            <AudioLevelRow
              label={en ? 'Background opacity' : 'Kekuatan latar popup'}
              value={floatingMonitor.popupBackground}
              onChange={(v) => onUpdateFloatingMonitor({ popupBackground: v })}
            />
          </CollapsibleGroup>

          <CollapsibleGroup
            title={en ? 'Master LIVE Panel' : 'Panel master LIVE'}
            open={expandedGroup === 'master'}
            onToggle={() => setExpandedGroup(expandedGroup === 'master' ? null : 'master')}
          >
            <AudioLevelRow
              label={en ? 'Panel opacity' : 'Opacity panel'}
              value={floatingMonitor.masterOpacity}
              onChange={(v) => onUpdateFloatingMonitor({ masterOpacity: v })}
            />
            <AudioLevelRow
              label={en ? 'Visible events' : 'Jumlah event terlihat'}
              value={(floatingMonitor.maxEvents - 5) / 20}
              display={`${floatingMonitor.maxEvents}`}
              onChange={(v) => onUpdateFloatingMonitor({ maxEvents: Math.round(5 + v * 20) })}
            />
          </CollapsibleGroup>
        </div>
      </section>
    </div>
  );
}

function SegmentedRow<T extends string>({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: T;
  options: { value: T; label: string }[];
  onChange: (val: T) => void;
}) {
  return (
    <div className="space-y-1.5">
      <div className="text-xs font-medium text-[var(--geo-muted)]">{label}</div>
      <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
        {options.map((opt) => (
          <button
            key={opt.value}
            type="button"
            onClick={() => onChange(opt.value)}
            className={`flex-1 py-1.5 px-2 rounded-md text-xs font-medium transition-colors whitespace-nowrap ${
              value === opt.value
                ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                : 'text-[var(--geo-muted)] hover:text-[var(--geo-text)]'
            }`}
          >
            {opt.label}
          </button>
        ))}
      </div>
    </div>
  );
}

function AudioLevelRow({
  label,
  value,
  display,
  onChange,
}: {
  label: string;
  value: number;
  display?: string;
  onChange: (val: number) => void;
}) {
  const clamped = Math.max(0, Math.min(1, value));
  return (
    <label className="block space-y-1">
      <div className="flex items-center justify-between text-xs">
        <span className="text-[var(--geo-text)]">{label}</span>
        <span className="font-mono tabular-nums text-[var(--geo-accent)] font-medium">
          {display ?? `${Math.round(clamped * 100)}%`}
        </span>
      </div>
      <input
        type="range"
        min={0}
        max={1}
        step={0.01}
        value={clamped}
        onChange={(e) => onChange(Number(e.target.value))}
        className="w-full geo-slider"
      />
    </label>
  );
}

function CollapsibleGroup({
  title,
  open,
  onToggle,
  children,
}: {
  title: string;
  open: boolean;
  onToggle: () => void;
  children: React.ReactNode;
}) {
  return (
    <div className="border border-[var(--geo-border)] rounded-lg bg-[var(--geo-surface-2)]/50">
      <button
        type="button"
        onClick={onToggle}
        className="w-full flex items-center justify-between px-4 py-3 text-xs font-semibold text-[var(--geo-text)]"
      >
        <span>{title}</span>
        {open ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
      </button>
      {open && <div className="px-4 pb-4 space-y-3">{children}</div>}
    </div>
  );
}
