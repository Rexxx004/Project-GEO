import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import {
  ChevronDown,
  ChevronUp,
  Download,
  ExternalLink,
  Heart,
  Network,
  RotateCcw,
  X,
  ZoomIn,
} from 'lucide-react';
import { DEFAULT_OAUTH_BASE_URL, GEOZEN_QRIS_PAYLOAD, LanguageCode } from '../types';
import { AudioMixerState, DEFAULT_AUDIO_MIXER } from '../lib/storage';
import {
  DeviceRuntimeSnapshot,
  readRuntimeDeviceStatus,
  scanDeviceCapabilities,
} from '../lib/deviceCapabilities';

interface SettingsScreenProps {
  language: LanguageCode;
  onLanguageChange: (code: LanguageCode) => void;
  canvasWidth: number;
  canvasHeight: number;
  onOpenResolutionDialog: () => void;
  onReviewSetup: () => void;
  outputResolution: '480p' | '720p' | '1080p';
  onOutputResolutionChange: (v: '480p' | '720p' | '1080p') => void;
  fps: '30' | '60';
  onFpsChange: (v: '30' | '60') => void;
  bitrate: string;
  onBitrateChange: (v: string) => void;
  codec: 'H.264' | 'H.265';
  onCodecChange: (v: 'H.264' | 'H.265') => void;
  encoder: 'Auto' | 'Hardware' | 'Software';
  onEncoderChange: (v: 'Auto' | 'Hardware' | 'Software') => void;
  audioMixer: AudioMixerState;
  onAudioMixerChange: (patch: Partial<AudioMixerState>) => void;
}

const OAUTH_BASE =
  (import.meta.env.VITE_GEOZEN_OAUTH_BASE_URL as string | undefined)?.replace(/\/+$/, '') ||
  DEFAULT_OAUTH_BASE_URL;

export function SettingsScreen({
  language,
  onLanguageChange,
  canvasWidth,
  canvasHeight,
  onOpenResolutionDialog,
  onReviewSetup,
  outputResolution,
  onOutputResolutionChange,
  fps,
  onFpsChange,
  bitrate,
  onBitrateChange,
  codec,
  onCodecChange,
  encoder,
  onEncoderChange,
  audioMixer,
  onAudioMixerChange,
}: SettingsScreenProps) {
  const en = language === 'en';
  const [deviceReport, setDeviceReport] = useState<string[]>([]);
  const [runtime, setRuntime] = useState<DeviceRuntimeSnapshot | null>(null);

  const [speedRunning, setSpeedRunning] = useState(false);
  const [speedResult, setSpeedResult] = useState('');
  const [uploadMbps, setUploadMbps] = useState<number | null>(null);
  const [downloadMbps, setDownloadMbps] = useState<number | null>(null);
  const [pingMs, setPingMs] = useState<number | null>(null);
  const [recommended, setRecommended] = useState<{
    res: '480p' | '720p' | '1080p';
    fps: '30' | '60';
    bitrate: string;
  } | null>(null);

  const [mixerExpanded, setMixerExpanded] = useState(false);
  const [micFiltersExpanded, setMicFiltersExpanded] = useState(false);

  useEffect(() => {
    let active = true;
    const poll = async () => {
      const snap = await readRuntimeDeviceStatus();
      if (active) setRuntime(snap);
    };
    void poll();
    const timer = window.setInterval(() => void poll(), 5000);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, []);

  async function runDeviceScan() {
    const lines = await scanDeviceCapabilities();
    setDeviceReport(lines);
    return lines;
  }

  async function runNetworkTest() {
    setSpeedRunning(true);
    setSpeedResult(en ? 'Testing device & network...' : 'Sedang menguji jaringan...');
    await runDeviceScan();

    try {
      let pingTotal = 0;
      for (let i = 0; i < 3; i++) {
        const start = performance.now();
        await fetch('https://speed.cloudflare.com/__down?bytes=0', { cache: 'no-store' });
        pingTotal += performance.now() - start;
      }
      const avgPing = Math.round(pingTotal / 3);

      const downBytes = 2_000_000;
      const downStart = performance.now();
      const downResp = await fetch(`https://speed.cloudflare.com/__down?bytes=${downBytes}`, {
        cache: 'no-store',
      });
      const buf = await downResp.arrayBuffer();
      const downSec = Math.max(0.05, (performance.now() - downStart) / 1000);
      const downMbps = (buf.byteLength * 8) / downSec / 1_000_000;

      const payload = new Uint8Array(500_000);
      const upStart = performance.now();
      const upResp = await fetch('https://speed.cloudflare.com/__up', {
        method: 'POST',
        body: payload,
      });
      if (!upResp.ok) throw new Error(`HTTP ${upResp.status}`);
      const upSec = Math.max(0.05, (performance.now() - upStart) / 1000);
      const upMbps = (payload.byteLength * 8) / upSec / 1_000_000;

      setDownloadMbps(downMbps);
      setUploadMbps(upMbps);
      setPingMs(avgPing);

      const safe = Math.min(8.0, upMbps * 0.65);
      if (safe >= 4.5) {
        setRecommended({
          res: '1080p',
          fps: '30',
          bitrate: String(Math.max(3000, Math.min(6000, Math.round(safe * 1000)))),
        });
      } else if (safe >= 2.0) {
        setRecommended({
          res: '720p',
          fps: '30',
          bitrate: String(Math.max(1500, Math.min(3000, Math.round(safe * 1000)))),
        });
      } else if (safe >= 1.0) {
        setRecommended({
          res: '480p',
          fps: '30',
          bitrate: String(Math.max(800, Math.min(1500, Math.round(safe * 1000)))),
        });
      } else {
        setRecommended({ res: '480p', fps: '30', bitrate: '700' });
      }
      setSpeedResult(
        en
          ? 'Test complete. Recommendation uses 65% of measured upload as headroom.'
          : 'Tes selesai. Rekomendasi memakai 65% dari upload terukur sebagai cadangan.'
      );
    } catch (err) {
      setSpeedResult(
        `${en ? 'Test failed' : 'Tes gagal'}: ${err instanceof Error ? err.message : 'koneksi tidak tersedia'}`
      );
    } finally {
      setSpeedRunning(false);
    }
  }

  const hasHardware = deviceReport.some((line) => line.includes('Hardware/vendor encoder: ada'));
  const has1080p = deviceReport.some((line) => line.includes('1080p30=yes'));
  const hasHevc = deviceReport.some((line) => line.startsWith('H.265: tersedia'));
  const bitrateValue = Number.parseInt(bitrate, 10) || 0;
  const warnings: string[] = [];
  if (outputResolution === '1080p' && deviceReport.length > 0 && !has1080p) {
    warnings.push(
      en
        ? '1080p30 was not detected on scanned encoders. Lower to 720p or 480p.'
        : '1080p30 tidak terdeteksi pada encoder yang diperiksa. Turunkan ke 720p atau 480p.'
    );
  }
  if (outputResolution === '1080p' && fps === '60') {
    warnings.push(
      en
        ? '1080p60 is very demanding. Start with 720p30 and verify stability.'
        : '1080p60 sangat berat untuk banyak perangkat. Mulai dari 720p30 dan uji kestabilan.'
    );
  }
  if (fps === '60' && outputResolution !== '480p') {
    warnings.push(
      en
        ? '60 FPS increases encoder load, heat, and battery usage.'
        : '60 FPS meningkatkan beban encoder, suhu, dan konsumsi baterai.'
    );
  }
  if (encoder === 'Software') {
    warnings.push(
      en
        ? 'Software encoding uses heavy CPU. Avoid if the device warms up.'
        : 'Software encoding dapat membebani CPU secara tinggi. Hindari jika perangkat mulai panas.'
    );
  }
  if (encoder === 'Hardware' && deviceReport.length > 0 && !hasHardware) {
    warnings.push(
      en
        ? 'No hardware/vendor encoder detected. Select Auto or verify compatibility.'
        : 'Encoder hardware/vendor tidak terdeteksi. Pilih Auto atau periksa kompatibilitas.'
    );
  }
  if (codec === 'H.265' && deviceReport.length > 0 && !hasHevc) {
    warnings.push(
      en
        ? 'H.265 encoder support not detected. Use H.264.'
        : 'Dukungan encoder H.265 tidak terdeteksi. Gunakan H.264.'
    );
  }
  if (bitrateValue > 8000) {
    warnings.push(
      en
        ? 'Bitrates above 8000 kbps may strain your upload and platform limits.'
        : 'Bitrate di atas 8000 kbps dapat membebani koneksi dan belum tentu diterima platform.'
    );
  }
  if (bitrateValue >= 1 && bitrateValue <= 999) {
    warnings.push(
      en
        ? 'This bitrate is very low for most live streams; image quality may suffer.'
        : 'Bitrate ini sangat rendah untuk sebagian besar keluaran live; kualitas gambar bisa turun.'
    );
  }
  if (bitrateValue > 6000 && outputResolution === '720p') {
    warnings.push(
      en
        ? 'Bitrate is fairly high for 720p; verify upload stability to avoid buffering.'
        : 'Bitrate cukup tinggi untuk 720p; pastikan upload stabil agar tidak buffering.'
    );
  }

  return (
    <div className="space-y-5 max-w-4xl">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-white">
            {en ? 'Settings & Performance' : 'Pengaturan & Performa'}
          </h2>
          <p className="text-xs text-[#929DB0] mt-0.5">
            {en
              ? 'Manage canvas defaults, video encoding, audio mixer, and network checks.'
              : 'Kelola kanvas default, keluaran video, audio mixer, dan pemeriksaan jaringan.'}
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="flex items-center gap-1 p-1 bg-[#171E2A] rounded-lg border border-[#30394A]">
            <button
              type="button"
              onClick={() => onLanguageChange('id')}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors ${
                language === 'id' ? 'bg-[#30291D] text-[#E0B15A]' : 'text-[#929DB0] hover:text-white'
              }`}
            >
              ID
            </button>
            <button
              type="button"
              onClick={() => onLanguageChange('en')}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors ${
                language === 'en' ? 'bg-[#30291D] text-[#E0B15A]' : 'text-[#929DB0] hover:text-white'
              }`}
            >
              EN
            </button>
          </div>
          <button
            type="button"
            onClick={onReviewSetup}
            className="px-3 py-2 text-xs font-semibold text-[#929DB0] hover:text-white border border-[#30394A] rounded-lg transition-colors whitespace-nowrap"
          >
            {en ? 'Setup guide' : 'Panduan awal'}
          </button>
        </div>
      </div>

      {/* Default Canvas */}
      <div className="bg-[#171E2A] rounded-xl p-4 flex items-center justify-between gap-4">
        <div>
          <p className="text-sm font-medium text-white">
            {en ? 'Default canvas' : 'Kanvas default'}
          </p>
          <p className="text-xs text-[#929DB0] tabular-nums">
            {canvasWidth} × {canvasHeight} px
          </p>
        </div>
        <button
          type="button"
          onClick={onOpenResolutionDialog}
          className="px-4 py-2 text-xs font-semibold text-[#E0B15A] hover:bg-[#202938] rounded-lg transition-colors"
        >
          {en ? 'Change' : 'Ubah'}
        </button>
      </div>

      {/* Network Speed Test */}
      <section className="bg-[#171E2A] rounded-2xl p-5 space-y-4">
        <div className="space-y-1">
          <h3 className="text-sm font-semibold text-white">Network Test</h3>
          <p className="text-xs text-[#929DB0]">
            {en
              ? 'Automatic order: device encoder check, then internet throughput. Ping is approximate HTTP latency; jitter and packet loss are not measured.'
              : 'Urutan otomatis: pemeriksaan encoder perangkat, lalu throughput internet. Ping berupa latensi HTTP perkiraan; jitter dan packet loss belum diukur.'}
          </p>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <MetricBox
            label="Upload"
            value={uploadMbps !== null ? `${uploadMbps.toFixed(2)} Mbps` : '—'}
          />
          <MetricBox
            label="Download"
            value={downloadMbps !== null ? `${downloadMbps.toFixed(2)} Mbps` : '—'}
          />
          <MetricBox label="Ping" value={pingMs !== null ? `${pingMs} ms` : '—'} />
          <MetricBox
            label={en ? 'Connection' : 'Koneksi'}
            value={runtime?.connectionType ? runtime.connectionType.toUpperCase() : '—'}
          />
        </div>

        <button
          type="button"
          disabled={speedRunning}
          onClick={() => void runNetworkTest()}
          className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors disabled:opacity-50"
        >
          <Network className="w-4 h-4" />
          <span>
            {speedRunning
              ? 'Testing device → network...'
              : en
                ? 'Start Device + Network Test'
                : 'Mulai Tes Device + Jaringan'}
          </span>
        </button>
        {speedResult && <p className="text-xs text-[#929DB0]">{speedResult}</p>}

        {recommended && (
          <div className="bg-[#30291D] rounded-xl p-4 space-y-2 border border-[#E0B15A]/30">
            <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
              {en ? 'NETWORK RECOMMENDATION' : 'REKOMENDASI JARINGAN'}
            </p>
            <p className="text-sm font-semibold text-white tabular-nums">
              {recommended.res} · {recommended.fps} FPS · {recommended.bitrate} kbps
            </p>
            <p className="text-xs text-[#929DB0]">
              {en
                ? 'Based on upload speed only. Verify device encoder support separately.'
                : 'Rekomendasi berdasarkan hasil upload speed saja. Kemampuan encoder perangkat tetap harus diperiksa terpisah.'}
            </p>
            <button
              type="button"
              onClick={() => {
                onOutputResolutionChange(recommended.res);
                onFpsChange(recommended.fps);
                onBitrateChange(recommended.bitrate);
              }}
              className="w-full py-2 px-4 rounded-lg bg-[#E0B15A] text-[#17130D] font-bold text-xs hover:bg-[#F3D18A] transition-colors"
            >
              Apply Recommended Settings
            </button>
          </div>
        )}
      </section>

      {/* Video Output */}
      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
            {en ? 'VIDEO OUTPUT' : 'KELUARAN VIDEO'}
          </p>
          <button
            type="button"
            onClick={() => {
              onOutputResolutionChange('720p');
              onFpsChange('30');
              onBitrateChange('4500');
              onCodecChange('H.264');
              onEncoderChange('Auto');
            }}
            className="flex items-center gap-1 text-[11px] font-semibold text-[#929DB0] hover:text-white"
          >
            <RotateCcw className="w-3 h-3" />
            <span>{en ? 'Reset defaults' : 'Reset default'}</span>
          </button>
        </div>

        <section className="bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <div className="flex items-center justify-between gap-4">
            <div>
              <h3 className="text-sm font-semibold text-white">
                {en ? 'Device capability scan' : 'Analisis kemampuan perangkat'}
              </h3>
              <p className="text-xs text-[#929DB0]">
                {en
                  ? 'Check H.264/H.265 encoder support in this browser.'
                  : 'Periksa dukungan encoder H.264/H.265 dan ukuran video yang didukung browser.'}
              </p>
            </div>
            <button
              type="button"
              onClick={() => void runDeviceScan()}
              className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] font-bold text-xs hover:bg-[#F3D18A] transition-colors shrink-0"
            >
              {en ? 'Scan' : 'Pindai'}
            </button>
          </div>

          {deviceReport.length > 0 && (
            <div className="bg-[#202938] rounded-xl p-3.5 space-y-1">
              <p className="text-xs font-bold text-[#E0B15A]">{deviceReport[0]}</p>
              {deviceReport.slice(1).map((line, idx) => (
                <p key={idx} className="text-[11px] text-[#929DB0] font-mono">
                  {line}
                </p>
              ))}
            </div>
          )}

          {/* DeviceRuntimePanel */}
          <div className="bg-[#202938] rounded-xl p-4 space-y-2">
            <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
              {en ? 'CURRENT DEVICE STATUS' : 'KONDISI PERANGKAT SAAT INI'}
            </p>
            <RuntimeLine
              label={en ? 'Available memory' : 'Memori tersedia'}
              value={
                runtime?.availableRamMb !== null &&
                runtime?.totalRamMb !== null &&
                runtime
                  ? `${runtime.availableRamMb} MB / ${runtime.totalRamMb} MB`
                  : runtime?.totalRamMb
                    ? `~${runtime.totalRamMb} MB total`
                    : en
                      ? 'Unavailable'
                      : 'Tidak tersedia'
              }
            />
            <RuntimeLine
              label={en ? 'CPU threads' : 'Thread CPU'}
              value={
                runtime?.hardwareThreads
                  ? `${runtime.hardwareThreads} cores`
                  : en
                    ? 'Unavailable'
                    : 'Tidak tersedia'
              }
            />
            <RuntimeLine
              label={en ? 'Battery' : 'Baterai'}
              value={
                runtime?.batteryLevel !== null && runtime
                  ? `${runtime.batteryLevel}%${runtime.batteryCharging ? ' (charging)' : ''}`
                  : en
                    ? 'Unavailable'
                    : 'Tidak tersedia'
              }
            />
            <RuntimeLine
              label={en ? 'Network status' : 'Status jaringan'}
              value={runtime?.online ? 'Online' : 'Offline'}
            />
            <p className="text-[10px] text-[#929DB0] pt-1">
              {en
                ? 'Updates automatically every 5 seconds while open.'
                : 'Diperbarui otomatis tiap 5 detik saat panel ini terbuka.'}
            </p>
          </div>

          <div className="space-y-2">
            <h4 className="text-xs font-semibold text-white">
              {en ? 'Resolution' : 'Resolusi'}
            </h4>
            <div className="flex flex-wrap gap-2">
              {(['480p', '720p', '1080p'] as const).map((opt) => (
                <ChipButton
                  key={opt}
                  active={outputResolution === opt}
                  onClick={() => onOutputResolutionChange(opt)}
                >
                  {opt}
                </ChipButton>
              ))}
            </div>
            <p className="text-[11px] text-[#929DB0]">
              {outputResolution === '480p'
                ? en
                  ? '480p · Lightest load; good for limited devices or unstable networks.'
                  : '480p · Paling ringan; cocok untuk perangkat terbatas atau jaringan kurang stabil.'
                : outputResolution === '720p'
                  ? en
                    ? '720p · Balanced sharpness, device load, and upload demand.'
                    : '720p · Seimbang antara ketajaman, beban perangkat, dan kebutuhan upload.'
                  : en
                    ? '1080p · Higher detail; heavier encoder load, heat, and bandwidth.'
                    : '1080p · Detail lebih tinggi; beban encoder, panas, baterai, dan kebutuhan upload lebih besar.'}
            </p>
          </div>

          <div className="h-px bg-[#30394A]" />

          <div className="space-y-2">
            <h4 className="text-xs font-semibold text-white">Frame rate (FPS)</h4>
            <div className="flex flex-wrap gap-2">
              {(['30', '60'] as const).map((opt) => (
                <ChipButton key={opt} active={fps === opt} onClick={() => onFpsChange(opt)}>
                  {opt} FPS
                </ChipButton>
              ))}
            </div>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="bitrate-input" className="block text-xs font-semibold text-white">
              Bitrate (kbps)
            </label>
            <input
              id="bitrate-input"
              type="text"
              inputMode="numeric"
              value={bitrate}
              onChange={(e) => onBitrateChange(e.target.value.replace(/\D/g, '').slice(0, 5))}
              className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono tabular-nums focus:outline-none focus:border-[#E0B15A]"
            />
            <p className="text-[11px] text-[#929DB0]">
              {en
                ? 'Starting guide: 2500–4500 kbps for 720p30. Adjust to your stable upload.'
                : 'Contoh awal: 2500–4500 kbps untuk 720p30. Sesuaikan dengan upload stabil dan batas platform.'}
            </p>
          </div>

          <div className="h-px bg-[#30394A]" />

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="space-y-2">
              <h4 className="text-xs font-semibold text-white">Codec</h4>
              <div className="flex flex-wrap gap-2">
                {(['H.264', 'H.265'] as const).map((opt) => (
                  <ChipButton key={opt} active={codec === opt} onClick={() => onCodecChange(opt)}>
                    {opt}
                  </ChipButton>
                ))}
              </div>
            </div>
            <div className="space-y-2">
              <h4 className="text-xs font-semibold text-white">
                {en ? 'Encoder method' : 'Metode encoder'}
              </h4>
              <div className="flex flex-wrap gap-2">
                {(['Auto', 'Hardware', 'Software'] as const).map((opt) => (
                  <ChipButton
                    key={opt}
                    active={encoder === opt}
                    onClick={() => onEncoderChange(opt)}
                  >
                    {opt}
                  </ChipButton>
                ))}
              </div>
            </div>
          </div>

          {warnings.length > 0 ? (
            <div className="bg-[#3A3020] rounded-xl p-3.5 space-y-1">
              <p className="text-[11px] font-bold tracking-wider text-[#FFC16B]">
                {en ? 'SETTINGS WARNING' : 'PERINGATAN SETELAN'}
              </p>
              {warnings.map((w, idx) => (
                <p key={idx} className="text-xs text-white">
                  · {w}
                </p>
              ))}
            </div>
          ) : (
            <p className="text-xs text-[#929DB0]">
              {deviceReport.length === 0
                ? en
                  ? 'Scan device capabilities for compatibility warnings. Without a scan, these are general guidelines.'
                  : 'Pindai kemampuan perangkat untuk mendapatkan peringatan kompatibilitas. Tanpa hasil pindai, ini hanya panduan umum.'
                : en
                  ? 'No basic conflicts detected. Always run a test stream to verify real-world stability.'
                  : 'Tidak ada konflik yang terdeteksi dari aturan dasar. Tetap lakukan uji LIVE karena performa nyata dapat berbeda.'}
            </p>
          )}
        </section>
      </div>

      {/* Audio Mixer (Persisted & Synced to Song Request player volume!) */}
      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
            {en ? 'AUDIO MIXER' : 'MIXER AUDIO'}
          </p>
          <button
            type="button"
            onClick={() => onAudioMixerChange(DEFAULT_AUDIO_MIXER)}
            className="flex items-center gap-1 text-[11px] font-semibold text-[#929DB0] hover:text-white"
          >
            <RotateCcw className="w-3 h-3" />
            <span>{en ? 'Reset mixer' : 'Reset mixer'}</span>
          </button>
        </div>

        <section className="bg-[#171E2A] rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-semibold text-white">Audio Mixer</h3>
              <p className="text-xs text-[#929DB0]">
                {en
                  ? 'Microphone, game audio, music (music channel controls local player volume)'
                  : 'Microphone, game audio, music (channel musik terhubung ke volume pemutar lokal)'}
              </p>
            </div>
            <button
              type="button"
              onClick={() => setMixerExpanded((v) => !v)}
              className="flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-semibold text-[#E0B15A] hover:bg-[#202938]"
            >
              <span>{mixerExpanded ? (en ? 'Close' : 'Tutup') : en ? 'Open' : 'Buka'}</span>
              {mixerExpanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
            </button>
          </div>

          {mixerExpanded && (
            <div className="space-y-4 pt-2 border-t border-[#30394A]">
              <MixerChannel
                label="Microphone"
                value={audioMixer.micVolume}
                muted={audioMixer.micMuted}
                onValue={(v) => onAudioMixerChange({ micVolume: v })}
                onToggleMute={() => onAudioMixerChange({ micMuted: !audioMixer.micMuted })}
              />

              <div className="bg-[#202938] rounded-xl p-3.5 space-y-3">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-white">Microphone filters</span>
                  <button
                    type="button"
                    onClick={() => setMicFiltersExpanded((v) => !v)}
                    className="flex items-center gap-1 text-xs font-semibold text-[#E0B15A]"
                  >
                    <span>
                      {micFiltersExpanded
                        ? en
                          ? 'Close'
                          : 'Tutup'
                        : en
                          ? 'Configure'
                          : 'Atur'}
                    </span>
                    {micFiltersExpanded ? (
                      <ChevronUp className="w-3.5 h-3.5" />
                    ) : (
                      <ChevronDown className="w-3.5 h-3.5" />
                    )}
                  </button>
                </div>

                {micFiltersExpanded && (
                  <div className="space-y-2.5 pt-1">
                    <FilterSelect
                      label="Noise Reduction"
                      value={audioMixer.noiseReduction}
                      options={['Automatic', 'Low', 'Medium', 'High', 'Off']}
                      onChange={(v) => onAudioMixerChange({ noiseReduction: v })}
                    />
                    <FilterSelect
                      label="Noise Gate"
                      value={audioMixer.noiseGate}
                      options={['Automatic', 'Low', 'Medium', 'High', 'Off']}
                      onChange={(v) => onAudioMixerChange({ noiseGate: v })}
                    />
                    <FilterSelect
                      label="Compressor"
                      value={audioMixer.compressor}
                      options={['Light', 'Medium', 'Strong', 'Off']}
                      onChange={(v) => onAudioMixerChange({ compressor: v })}
                    />
                    <FilterSelect
                      label="Microphone Amplifier"
                      value={audioMixer.micAmplifier}
                      options={['Off', 'Low', 'Medium', 'High']}
                      onChange={(v) => onAudioMixerChange({ micAmplifier: v })}
                    />
                    <p className="text-[11px] text-[#929DB0]">
                      {en
                        ? 'Filter selections are saved as UI settings. Real-time DSP is not active yet.'
                        : 'Pilihan filter tersimpan sebagai pengaturan UI. DSP audio nyata belum aktif.'}
                    </p>
                  </div>
                )}
              </div>

              <MixerChannel
                label="Game audio"
                value={audioMixer.gameVolume}
                muted={audioMixer.gameMuted}
                onValue={(v) => onAudioMixerChange({ gameVolume: v })}
                onToggleMute={() => onAudioMixerChange({ gameMuted: !audioMixer.gameMuted })}
              />
              <MixerChannel
                label="Music"
                value={audioMixer.musicVolume}
                muted={audioMixer.musicMuted}
                onValue={(v) => onAudioMixerChange({ musicVolume: v })}
                onToggleMute={() => onAudioMixerChange({ musicMuted: !audioMixer.musicMuted })}
              />
            </div>
          )}
        </section>
      </div>

      {/* Support Developer QRIS */}
      <SupportDeveloperSection english={en} />

      {/* Footer Info & Legal Links */}
      <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-white/10 text-xs text-[#929DB0]">
        <span>GEOZEN · 0.3.0-dev</span>
        <div className="flex items-center gap-4">
          <a
            href={`${OAUTH_BASE}/terms`}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1 hover:text-[#E0B15A] transition-colors"
          >
            <span>Terms</span>
            <ExternalLink className="w-3 h-3" />
          </a>
          <a
            href={`${OAUTH_BASE}/privacy`}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1 hover:text-[#E0B15A] transition-colors"
          >
            <span>Privacy</span>
            <ExternalLink className="w-3 h-3" />
          </a>
        </div>
      </div>
    </div>
  );
}

function MetricBox({ label, value }: { label: string; value: string }) {
  return (
    <div className="bg-[#202938] rounded-xl p-3">
      <p className="text-[11px] text-[#929DB0]">{label}</p>
      <p className="text-sm font-bold text-[#E0B15A] tabular-nums mt-0.5">{value}</p>
    </div>
  );
}

function RuntimeLine({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between text-xs gap-4">
      <span className="text-white/90">{label}</span>
      <span className="text-white font-medium tabular-nums text-right">{value}</span>
    </div>
  );
}

function ChipButton({
  active,
  onClick,
  children,
}: {
  active: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`px-3.5 py-2 text-xs font-semibold rounded-lg border transition-colors whitespace-nowrap shrink-0 ${
        active
          ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
          : 'bg-[#202938] border-[#30394A] text-white/80 hover:text-white'
      }`}
    >
      {children}
    </button>
  );
}

function MixerChannel({
  label,
  value,
  muted,
  onValue,
  onToggleMute,
}: {
  label: string;
  value: number;
  muted: boolean;
  onValue: (val: number) => void;
  onToggleMute: () => void;
}) {
  return (
    <div className="space-y-1.5">
      <div className="flex items-center justify-between gap-3">
        <span className="text-xs font-medium text-white">{label}</span>
        <div className="flex items-center gap-3">
          <span className="text-xs font-bold text-[#E0B15A] tabular-nums">{value}%</span>
          <button
            type="button"
            onClick={onToggleMute}
            className={`text-[11px] font-bold px-2.5 py-1 rounded-md transition-colors ${
              muted
                ? 'bg-[#FF8585]/20 text-[#FF8585]'
                : 'text-[#E0B15A] hover:bg-[#202938]'
            }`}
          >
            {muted ? 'UNMUTE' : 'MUTE'}
          </button>
        </div>
      </div>
      <input
        type="range"
        min={0}
        max={100}
        value={value}
        disabled={muted}
        onChange={(e) => onValue(Number(e.target.value))}
        className="w-full disabled:opacity-40"
      />
    </div>
  );
}

function FilterSelect({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: string[];
  onChange: (value: string) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-4">
      <span className="text-xs text-white">{label}</span>
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white focus:outline-none focus:border-[#E0B15A]"
      >
        {options.map((opt) => (
          <option key={opt} value={opt}>
            {opt}
          </option>
        ))}
      </select>
    </div>
  );
}

function SupportDeveloperSection({ english }: { english: boolean }) {
  const [qrDataUrl, setQrDataUrl] = useState('');
  const [showLargeQr, setShowLargeQr] = useState(false);
  const [saveMessage, setSaveMessage] = useState('');

  useEffect(() => {
    QRCode.toDataURL(GEOZEN_QRIS_PAYLOAD, {
      width: 640,
      margin: 2,
      errorCorrectionLevel: 'M',
      color: { dark: '#000000', light: '#FFFFFF' },
    })
      .then(setQrDataUrl)
      .catch(() => setQrDataUrl(''));
  }, []);

  function downloadQris() {
    if (!qrDataUrl) return;
    const link = document.createElement('a');
    link.href = qrDataUrl;
    link.download = 'GEOZEN_QRIS.png';
    link.click();
    setSaveMessage(
      english
        ? 'QRIS downloaded as GEOZEN_QRIS.png.'
        : 'QRIS berhasil diunduh sebagai GEOZEN_QRIS.png.'
    );
  }

  return (
    <>
      <section className="bg-[#171E2A] rounded-2xl p-5 space-y-3 max-w-md">
        <div className="flex items-center gap-2 text-[#E0B15A]">
          <Heart className="w-4 h-4" />
          <span className="text-[11px] font-bold tracking-wider">SUPPORT GEOZEN</span>
        </div>
        <h3 className="text-base font-bold text-white">
          {english ? 'Support GEOZEN development' : 'Dukung pengembangan GEOZEN'}
        </h3>
        <p className="text-xs text-[#929DB0]">
          {english
            ? 'Donations are voluntary. Thank you for supporting development.'
            : 'Donasi bersifat sukarela. Terima kasih sudah membantu pengembangan aplikasi ini.'}
        </p>

        {qrDataUrl && (
          <button
            type="button"
            onClick={() => setShowLargeQr(true)}
            className="block w-full max-w-[260px] bg-white rounded-xl p-2.5 cursor-zoom-in"
          >
            <img src={qrDataUrl} alt="QRIS Kuli Teyvat" className="w-full aspect-square" />
          </button>
        )}

        <p className="text-xs font-semibold text-white">
          {english ? 'Recipient' : 'Penerima'}: Kuli Teyvat · QRIS
        </p>

        <div className="flex gap-2.5">
          <button
            type="button"
            onClick={() => setShowLargeQr(true)}
            className="flex-1 flex items-center justify-center gap-1.5 py-2.5 px-3 rounded-xl border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A]"
          >
            <ZoomIn className="w-4 h-4" />
            <span>{english ? 'Zoom' : 'Perbesar'}</span>
          </button>
          <button
            type="button"
            onClick={downloadQris}
            className="flex-1 flex items-center justify-center gap-1.5 py-2.5 px-3 rounded-xl bg-[#E0B15A] text-[#17130D] text-xs font-bold hover:bg-[#F3D18A]"
          >
            <Download className="w-4 h-4" />
            <span>{english ? 'Save QRIS' : 'Simpan QRIS'}</span>
          </button>
        </div>
        {saveMessage && <p className="text-xs text-[#E0B15A]">{saveMessage}</p>}
        <p className="text-[11px] text-[#929DB0]">
          {english
            ? 'Verify the recipient name in your payment app before completing the transaction.'
            : 'Pastikan nama penerima yang tampil di aplikasi pembayaran sesuai sebelum menyelesaikan transaksi.'}
        </p>
      </section>

      {showLargeQr && (
        <div
          className="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4"
          onClick={() => setShowLargeQr(false)}
        >
          <div
            className="bg-[#171E2A] rounded-2xl p-6 max-w-sm w-full space-y-4 text-center"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between">
              <span className="text-sm font-bold text-[#E0B15A]">QRIS · Kuli Teyvat</span>
              <button
                type="button"
                onClick={() => setShowLargeQr(false)}
                className="p-1 text-[#929DB0] hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
            {qrDataUrl && (
              <div className="bg-white rounded-xl p-3">
                <img src={qrDataUrl} alt="QRIS diperbesar" className="w-full aspect-square" />
              </div>
            )}
            <p className="text-xs text-[#929DB0]">
              {english
                ? 'Scan using any payment app that supports QRIS.'
                : 'Scan menggunakan aplikasi pembayaran yang mendukung QRIS.'}
            </p>
            <button
              type="button"
              onClick={() => setShowLargeQr(false)}
              className="w-full py-2.5 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm"
            >
              {english ? 'Close' : 'Tutup'}
            </button>
          </div>
        </div>
      )}
    </>
  );
}
