import React, { useState } from 'react';
import {
  Camera,
  CameraOff,
  Check,
  ChevronRight,
  Copy,
  Gauge,
  Layers,
  MessageSquare,
  Mic,
  MicOff,
  MonitorDot,
  MonitorOff,
  MonitorUp,
  Play,
  Square,
} from 'lucide-react';
import {
  BroadcastStatus,
  LanguageCode,
  Layer,
  LiveChatMessage,
  LiveSessionRecord,
  SongRequest,
} from '../types';
import { formatDuration } from '../lib/alertSound';
import { LiveOutputStage } from './LiveOutputStage';

interface HomeDashboardProps {
  outputName: string;
  resolution: string;
  width: number;
  height: number;
  fps: number;
  captureReady: boolean;
  outputPreview: Layer[];
  language: LanguageCode;
  testEvent: string;
  onTestEvent: (eventText: string) => void;
  nowPlaying: SongRequest | null;
  queueCount: number;
  musicProgress: number;
  screenStream: MediaStream | null;
  cameraStream: MediaStream | null;
  micStream: MediaStream | null;
  micLevel: number;
  elapsedSeconds: number;
  chatMessages: LiveChatMessage[];
  sessions: LiveSessionRecord[];
  onToggleScreenCapture: () => void;
  onToggleCamera: () => void;
  onToggleMic: () => void;
  onRecordingChange: (recording: boolean, savedClip?: boolean) => void;
  liveTitle: string;
  onLiveTitleChange: (value: string) => void;
  liveDescription: string;
  onLiveDescriptionChange: (value: string) => void;
  liveGame: string;
  onLiveGameChange: (value: string) => void;
  broadcastStatus: BroadcastStatus;
  broadcastMessage: string;
  tiktokConnected: boolean;
  tiktokDisplayName: string;
  floatingMonitorVisible: boolean;
  onToggleFloatingMonitor: () => void;
  onGoLive: () => void;
  onStopLive: () => void;
  onOpenEditor: () => void;
  onOpenPerformance: () => void;
  onOpenIntegrations: () => void;
  onCopyToast: (msg: string) => void;
}

const QUICK_GAMES = ['Mobile Legends', 'PUBG Mobile', 'Free Fire', 'Genshin Impact'];

const EVENT_ROWS = [
  'GIFT',
  'GIFT COMBO',
  'FOLLOW',
  'LIKE',
  'SHARE',
  'JOIN',
  'SUBSCRIBE',
  'QUESTION',
  'EMOTE',
  'GOAL',
  'FAN CLUB',
  'PK',
];

export function HomeDashboard({
  outputName,
  resolution,
  width,
  height,
  fps,
  captureReady,
  outputPreview,
  language,
  testEvent,
  onTestEvent,
  nowPlaying,
  queueCount,
  musicProgress,
  screenStream,
  cameraStream,
  micStream,
  micLevel,
  elapsedSeconds,
  chatMessages,
  sessions,
  onToggleScreenCapture,
  onToggleCamera,
  onToggleMic,
  onRecordingChange,
  liveTitle,
  onLiveTitleChange,
  liveDescription,
  onLiveDescriptionChange,
  liveGame,
  onLiveGameChange,
  broadcastStatus,
  broadcastMessage,
  tiktokConnected,
  tiktokDisplayName,
  floatingMonitorVisible,
  onToggleFloatingMonitor,
  onGoLive,
  onStopLive,
  onOpenEditor,
  onOpenPerformance,
  onOpenIntegrations,
  onCopyToast,
}: HomeDashboardProps) {
  const en = language === 'en';
  const [testComment, setTestComment] = useState('Halo GEOZEN!');
  const [copiedLiveInfo, setCopiedLiveInfo] = useState(false);
  const [outputFullscreen, setOutputFullscreen] = useState(false);

  const lastSession = sessions[0] || null;
  const screenActive = Boolean(screenStream && screenStream.getVideoTracks().some((t) => t.readyState === 'live'));
  const cameraActive = Boolean(cameraStream && cameraStream.getVideoTracks().some((t) => t.readyState === 'live'));
  const micActive = Boolean(micStream && micStream.getAudioTracks().some((t) => t.readyState === 'live'));

  async function copyLiveDetails() {
    const lines = [
      liveTitle.trim() && `${en ? 'Title' : 'Judul'}: ${liveTitle.trim()}`,
      liveGame.trim() && `${en ? 'Game' : 'Kategori'}: ${liveGame.trim()}`,
      liveDescription.trim() && `${en ? 'Description' : 'Deskripsi'}: ${liveDescription.trim()}`,
    ].filter(Boolean);
    const text = lines.join('\n');
    if (!text) return;
    try {
      await navigator.clipboard.writeText(text);
      setCopiedLiveInfo(true);
      onCopyToast(
        en
          ? 'LIVE details copied for TikTok LIVE Center.'
          : 'Detail LIVE disalin untuk TikTok LIVE Center.'
      );
      window.setTimeout(() => setCopiedLiveInfo(false), 2000);
    } catch {
      onCopyToast(en ? 'Clipboard access unavailable.' : 'Akses clipboard tidak tersedia.');
    }
  }

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
        {/* Primary Live Control Center */}
        <section className="lg:col-span-7 bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div className="space-y-1">
              <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
                {en ? 'LIVE CONTROL CENTER' : 'PUSAT KONTROL LIVE'}
              </p>
              <h2 className="text-2xl font-extrabold text-white tracking-tight">
                {broadcastStatus === 'live'
                  ? en
                    ? 'LIVE Output Active'
                    : 'Output LIVE Aktif'
                  : en
                    ? 'Ready to go LIVE?'
                    : 'Siap untuk LIVE?'}
              </h2>
              <p className="text-xs text-[#929DB0] tabular-nums">
                Preset output: {outputName} · {resolution} · {fps} FPS
                {broadcastStatus === 'live' ? ` · ${formatDuration(elapsedSeconds)}` : ''}
              </p>
            </div>
            <button
              type="button"
              onClick={onToggleFloatingMonitor}
              className={`flex items-center gap-1.5 px-3 py-2 rounded-xl border text-xs font-semibold transition-colors whitespace-nowrap shrink-0 ${
                floatingMonitorVisible
                  ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
                  : 'bg-[#202938] border-[#30394A] text-white hover:border-[#E0B15A]'
              }`}
            >
              <MonitorDot className="w-4 h-4" />
              <span>
                {floatingMonitorVisible
                  ? en
                    ? 'Hide monitor'
                    : 'Tutup monitor'
                  : en
                    ? 'Floating monitor'
                    : 'Monitor mengambang'}
              </span>
            </button>
          </div>

          {/* Quick Live Input Sources */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
            <button
              type="button"
              onClick={onToggleScreenCapture}
              className={`flex items-center justify-center gap-2 py-2.5 px-3 rounded-xl border text-xs font-bold transition-colors whitespace-nowrap ${
                screenActive
                  ? 'bg-[#1f3328] border-[#80D6A2] text-[#80D6A2]'
                  : 'bg-[#202938] border-[#30394A] text-white hover:border-[#E0B15A]'
              }`}
            >
              {screenActive ? <MonitorOff className="w-4 h-4" /> : <MonitorUp className="w-4 h-4 text-[#E0B15A]" />}
              <span>
                {screenActive
                  ? en ? 'Stop Screen' : 'Hentikan Layar'
                  : en ? 'Capture Screen' : 'Tangkap Layar'}
              </span>
            </button>

            <button
              type="button"
              onClick={onToggleCamera}
              className={`flex items-center justify-center gap-2 py-2.5 px-3 rounded-xl border text-xs font-bold transition-colors whitespace-nowrap ${
                cameraActive
                  ? 'bg-[#1c2d3d] border-[#38BDF8] text-[#38BDF8]'
                  : 'bg-[#202938] border-[#30394A] text-white hover:border-[#E0B15A]'
              }`}
            >
              {cameraActive ? <CameraOff className="w-4 h-4" /> : <Camera className="w-4 h-4 text-[#E0B15A]" />}
              <span>
                {cameraActive
                  ? en ? 'Stop Camera' : 'Tutup Kamera'
                  : en ? 'Open Camera' : 'Buka Kamera'}
              </span>
            </button>

            <button
              type="button"
              onClick={onToggleMic}
              className={`flex items-center justify-center gap-2 py-2.5 px-3 rounded-xl border text-xs font-bold transition-colors whitespace-nowrap ${
                micActive
                  ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
                  : 'bg-[#202938] border-[#30394A] text-white hover:border-[#E0B15A]'
              }`}
            >
              {micActive ? <Mic className="w-4 h-4" /> : <MicOff className="w-4 h-4 text-[#929DB0]" />}
              <span>
                {micActive
                  ? en ? 'Mute Mic' : 'Matikan Mic'
                  : en ? 'Enable Mic' : 'Aktifkan Mic'}
              </span>
            </button>
          </div>

          {micActive && (
            <div className="bg-[#0B0F16] rounded-lg px-3 py-2 flex items-center gap-3">
              <span className="text-[10px] font-bold tracking-wider text-[#E0B15A] whitespace-nowrap">
                MIC LEVEL
              </span>
              <div className="flex-1 h-2 bg-white/10 rounded-full overflow-hidden">
                <div
                  className="h-full rounded-full transition-all duration-75"
                  style={{
                    width: `${Math.min(100, Math.round(micLevel * 100))}%`,
                    backgroundColor: micLevel > 0.85 ? '#FF8585' : micLevel > 0.6 ? '#FFC16B' : '#80D6A2',
                  }}
                />
              </div>
              <span className="text-[10px] text-[#929DB0] tabular-nums w-8 text-right">
                {Math.round(micLevel * 100)}%
              </span>
            </div>
          )}

          <div className="h-px bg-white/10" />

          <div className="space-y-3">
            <div className="flex items-center justify-between gap-2">
              <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
                {en ? 'LIVE SETTINGS' : 'PENGATURAN LIVE'}
              </p>
              <button
                type="button"
                disabled={!liveTitle.trim() && !liveGame.trim() && !liveDescription.trim()}
                onClick={() => void copyLiveDetails()}
                className="flex items-center gap-1.5 text-xs font-semibold text-[#E0B15A] hover:text-[#F3D18A] disabled:opacity-40 transition-colors whitespace-nowrap shrink-0"
              >
                {copiedLiveInfo ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                <span>
                  {copiedLiveInfo
                    ? en ? 'Copied' : 'Disalin'
                    : en ? 'Copy to LIVE Center' : 'Salin ke LIVE Center'}
                </span>
              </button>
            </div>

            <div>
              <label className="block text-xs text-[#929DB0] mb-1.5" htmlFor="live-title">
                {en ? 'LIVE title' : 'Judul LIVE'}
              </label>
              <input
                id="live-title"
                type="text"
                value={liveTitle}
                onChange={(e) => onLiveTitleChange(e.target.value)}
                placeholder={en ? 'Example: Rank push with viewers' : 'Contoh: Push rank bareng viewer'}
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white placeholder-[#929DB0]/60 focus:outline-none focus:border-[#E0B15A]"
              />
            </div>

            <div>
              <label className="block text-xs text-[#929DB0] mb-1.5" htmlFor="live-description">
                {en ? 'LIVE description' : 'Deskripsi LIVE'}
              </label>
              <textarea
                id="live-description"
                rows={2}
                value={liveDescription}
                onChange={(e) => onLiveDescriptionChange(e.target.value)}
                placeholder={en ? 'Write a description for viewers...' : 'Tulis deskripsi untuk penonton...'}
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white placeholder-[#929DB0]/60 focus:outline-none focus:border-[#E0B15A] resize-y"
              />
            </div>

            <div>
              <label className="block text-xs text-[#929DB0] mb-1.5" htmlFor="live-game">
                {en ? 'Game / category (copy to TikTok LIVE Center)' : 'Game / kategori TikTok (salin ke LIVE Center)'}
              </label>
              <input
                id="live-game"
                type="text"
                value={liveGame}
                onChange={(e) => onLiveGameChange(e.target.value)}
                placeholder={en ? 'Game category for this LIVE session' : 'Kategori game untuk sesi LIVE'}
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white placeholder-[#929DB0]/60 focus:outline-none focus:border-[#E0B15A]"
              />
              <div className="flex flex-wrap gap-2 mt-2">
                {QUICK_GAMES.map((game) => (
                  <button
                    key={game}
                    type="button"
                    onClick={() => onLiveGameChange(game)}
                    className={`px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap shrink-0 ${
                      liveGame === game
                        ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
                        : 'bg-[#202938] border-[#30394A] text-white/90 hover:border-[#E0B15A]/60'
                    }`}
                  >
                    {game}
                  </button>
                ))}
              </div>
            </div>

            {broadcastStatus === 'live' || broadcastStatus === 'connecting' ? (
              <button
                type="button"
                onClick={onStopLive}
                className="w-full flex items-center justify-center gap-2 py-3 px-4 rounded-xl border border-[#FF8585]/60 text-[#FF8585] font-bold text-sm hover:bg-[#FF8585]/10 transition-colors"
              >
                <Square className="w-4 h-4 fill-current" />
                <span>{en ? 'END LIVE SESSION' : 'AKHIRI SESI LIVE'}</span>
              </button>
            ) : (
              <button
                type="button"
                onClick={onGoLive}
                disabled={broadcastStatus === 'stopping'}
                className="w-full flex items-center justify-center gap-2 py-3 px-4 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
              >
                <Play className="w-4 h-4 fill-current" />
                <span>{en ? 'START LIVE OUTPUT' : 'MULAI LIVE OUTPUT'}</span>
              </button>
            )}

            <div className="bg-[#202938] rounded-xl p-3.5 space-y-1">
              <p
                className={`text-[11px] font-bold tracking-wider ${
                  broadcastStatus === 'live'
                    ? 'text-[#80D6A2]'
                    : broadcastStatus === 'error'
                      ? 'text-[#FF8585]'
                      : 'text-[#E0B15A]'
                }`}
              >
                OUTPUT STATUS · {broadcastStatus.toUpperCase()}
              </p>
              <p className="text-xs text-white">{broadcastMessage}</p>
              <p className="text-[11px] text-[#929DB0]">
                {captureReady
                  ? en
                    ? 'Use Clean Output / PiP for OBS or TikTok LIVE Studio window capture, or Record .webm locally.'
                    : 'Gunakan Output Bersih / PiP untuk Window Capture di OBS / TikTok LIVE Studio, atau Rekam .webm lokal.'
                  : en
                    ? 'Tip: Direct RTMP push from a browser requires a relay server. Click Capture Screen, Record .webm, or Clean Output for instant local output.'
                    : 'Tips: Pengiriman RTMP langsung dari browser butuh relay server. Gunakan Tangkap Layar, Rekam .webm, atau Output Bersih untuk output live lokal.'}
              </p>
            </div>
          </div>
        </section>

        {/* Right column: Real Live Canvas Output Stage */}
        <section className="lg:col-span-5 space-y-4">
          <div className="flex items-center justify-between">
            <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
              {en ? 'LIVE OUTPUT CANVAS' : 'CANVAS LIVE OUTPUT'}
            </p>
            <button
              type="button"
              onClick={onOpenEditor}
              className="flex items-center gap-1 text-xs font-semibold text-[#E0B15A] hover:text-[#F3D18A] transition-colors whitespace-nowrap shrink-0"
            >
              <span>{en ? 'Edit overlay' : 'Edit overlay'}</span>
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          <div className="bg-[#171E2A] rounded-2xl p-4 space-y-3">
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <h3 className="text-sm font-semibold text-white truncate">{outputName}</h3>
                <p className="text-xs text-[#929DB0] tabular-nums">
                  {resolution} px · {outputPreview.filter((l) => l.visible).length} {en ? 'active layers' : 'layer aktif'}
                </p>
              </div>
              <Layers className="w-5 h-5 text-[#E0B15A] shrink-0" />
            </div>

            <LiveOutputStage
              language={language}
              width={width}
              height={height}
              fps={fps}
              layers={outputPreview}
              testEvent={testEvent}
              nowPlaying={nowPlaying}
              queueCount={queueCount}
              screenStream={screenStream}
              cameraStream={cameraStream}
              micStream={micStream}
              micLevel={micLevel}
              musicProgress={musicProgress}
              elapsedSeconds={elapsedSeconds}
              chatMessages={chatMessages}
              fullscreen={outputFullscreen}
              onFullscreenChange={setOutputFullscreen}
              onRecordingChange={onRecordingChange}
              onToast={onCopyToast}
            />
          </div>

          {/* System Status */}
          <div className="space-y-2">
            <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
              {en ? 'SYSTEM STATUS' : 'STATUS SISTEM'}
            </p>
            <div className="bg-[#171E2A] rounded-xl p-4 space-y-2.5 text-xs">
              <StatusLine label={en ? 'Network' : 'Koneksi'} value={navigator.onLine ? (en ? 'Online' : 'Aktif') : 'Offline'} />
              <StatusLine label={en ? 'Overlay preset' : 'Preset overlay'} value={outputName} />
              <StatusLine
                label={en ? 'Live inputs' : 'Sumber live'}
                value={[
                  screenActive ? 'Screen' : null,
                  cameraActive ? 'Camera' : null,
                  micActive ? 'Mic' : null,
                ]
                  .filter(Boolean)
                  .join(' · ') || (en ? 'Standby' : 'Siaga')}
              />
              <StatusLine
                label={en ? 'TikTok publishing' : 'Publikasi TikTok'}
                value={en ? 'Relay / LIVE Studio required' : 'Perlu Relay / LIVE Studio'}
              />
              <StatusLine
                label={en ? 'TikTok account' : 'Akun TikTok'}
                value={
                  tiktokConnected
                    ? tiktokDisplayName || (en ? 'Connected' : 'Terhubung')
                    : en ? 'Not connected' : 'Belum terhubung'
                }
              />
            </div>
          </div>
        </section>
      </div>

      {/* TikTok Event & Comment Test */}
      <section className="space-y-2">
        <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
          {en ? 'TIKTOK EVENT & COMMENT TEST' : 'UJI EVENT & KOMENTAR TIKTOK'}
        </p>
        <div className="bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <div className="flex items-center justify-between gap-2">
            <h3 className="text-sm font-semibold text-white">
              {en ? 'EVENT SIMULATION (LIVE OVERLAY TEST)' : 'SIMULASI EVENT (TES OVERLAY LIVE)'}
            </h3>
            <span className="text-[11px] font-bold text-[#E0B15A]">TEST ONLY</span>
          </div>

          <div className="flex flex-col sm:flex-row gap-2">
            <input
              type="text"
              value={testComment}
              onChange={(e) => setTestComment(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && testComment.trim()) {
                  onTestEvent(`COMMENT • ${testComment}`);
                }
              }}
              placeholder={en ? 'Enter a test comment' : 'Tulis komentar uji'}
              className="flex-1 px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white placeholder-[#929DB0]/60 focus:outline-none focus:border-[#E0B15A]"
            />
            <button
              type="button"
              onClick={() => onTestEvent(`COMMENT • ${testComment}`)}
              disabled={!testComment.trim()}
              className="flex items-center justify-center gap-2 px-5 py-2.5 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors disabled:opacity-40 whitespace-nowrap shrink-0"
            >
              <MessageSquare className="w-4 h-4" />
              <span>{en ? 'Send to overlay' : 'Kirim ke overlay'}</span>
            </button>
          </div>

          <div className="grid grid-cols-3 sm:grid-cols-6 gap-2">
            {EVENT_ROWS.map((event) => (
              <button
                key={event}
                type="button"
                onClick={() => onTestEvent(`${event} • Event simulasi`)}
                className="py-2 px-2 rounded-lg border border-[#30394A] text-[11px] font-semibold text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors whitespace-nowrap truncate"
              >
                {event}
              </button>
            ))}
          </div>

          <div className="bg-[#202938] rounded-xl p-3.5 space-y-1">
            <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
              {en ? 'LATEST ALERT' : 'ALERT TERBARU'}
            </p>
            <p className="text-sm font-semibold text-white">{testEvent}</p>
            <p className="text-[11px] text-[#929DB0]">
              {en
                ? 'Simulated events update the Live Output Canvas, LIVE Alert, Goal Bar, Live Chat overlay, and sound chime.'
                : 'Event simulasi langsung mengupdate Canvas Live Output, LIVE Alert, Goal Bar, Live Chat overlay, dan suara alert.'}
            </p>
          </div>
        </div>
      </section>

      {/* Last Live Session + Quick Actions */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-stretch">
        <div className="lg:col-span-8 bg-[#171E2A] rounded-xl p-4 space-y-2">
          <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
            {en ? 'LAST LIVE SESSION' : 'HASIL SESI LIVE TERAKHIR'}
          </p>
          {lastSession ? (
            <div className="space-y-1.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-sm font-bold text-white">
                  {lastSession.title || lastSession.presetName}
                </p>
                <span className="text-[11px] text-[#929DB0] tabular-nums">
                  {new Date(lastSession.endedAt).toLocaleString()}
                </span>
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-xs pt-1">
                <div className="bg-[#202938] rounded-lg px-3 py-2">
                  <p className="text-[10px] text-[#929DB0]">{en ? 'Duration' : 'Durasi'}</p>
                  <p className="font-bold text-white tabular-nums">
                    {formatDuration(lastSession.durationSeconds)}
                  </p>
                </div>
                <div className="bg-[#202938] rounded-lg px-3 py-2">
                  <p className="text-[10px] text-[#929DB0]">{en ? 'Events' : 'Event'}</p>
                  <p className="font-bold text-[#E0B15A] tabular-nums">{lastSession.eventsCount}</p>
                </div>
                <div className="bg-[#202938] rounded-lg px-3 py-2">
                  <p className="text-[10px] text-[#929DB0]">{en ? 'Gifts' : 'Gift'}</p>
                  <p className="font-bold text-[#80D6A2] tabular-nums">{lastSession.gifts}</p>
                </div>
                <div className="bg-[#202938] rounded-lg px-3 py-2">
                  <p className="text-[10px] text-[#929DB0]">{en ? 'Recording' : 'Rekaman'}</p>
                  <p className="font-bold text-white">
                    {lastSession.recorded ? '.webm' : en ? 'None' : 'Tidak'}
                  </p>
                </div>
              </div>
            </div>
          ) : (
            <>
              <p className="text-sm font-semibold text-white">
                {en ? 'No LIVE session history yet.' : 'Belum ada riwayat LIVE.'}
              </p>
              <p className="text-xs text-[#929DB0]">
                {en
                  ? 'Duration, event counts, and recording status are saved automatically when a session ends.'
                  : 'Durasi, jumlah event, dan status rekaman akan tersimpan otomatis setelah sesi selesai.'}
              </p>
            </>
          )}
        </div>

        <div className="lg:col-span-4 flex flex-col sm:flex-row lg:flex-col gap-2.5 justify-center">
          <button
            type="button"
            onClick={onOpenPerformance}
            className="flex-1 flex items-center justify-center gap-2 py-3 px-4 rounded-xl border border-[#30394A] bg-[#171E2A] text-sm font-semibold text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors whitespace-nowrap"
          >
            <Gauge className="w-4 h-4" />
            <span>{en ? 'Device & Wi-Fi' : 'Perangkat & Wi-Fi'}</span>
          </button>
          <button
            type="button"
            onClick={onOpenIntegrations}
            className="flex-1 flex items-center justify-center gap-2 py-3 px-4 rounded-xl border border-[#30394A] bg-[#171E2A] text-sm font-semibold text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors whitespace-nowrap"
          >
            <Layers className="w-4 h-4" />
            <span>{en ? 'Integrations' : 'Integrasi'}</span>
          </button>
        </div>
      </div>

      <p className="text-center text-[11px] text-[#929DB0] pt-1">
        GEOZEN · Mobile Streaming Studio
      </p>
    </div>
  );
}

function StatusLine({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <span className="text-[#929DB0]">{label}</span>
      <span className="text-white font-medium text-right truncate">{value}</span>
    </div>
  );
}
