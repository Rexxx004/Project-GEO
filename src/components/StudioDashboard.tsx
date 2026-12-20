import { useMemo, useState } from 'react';
import {
  ChevronDown,
  ChevronUp,
  MessageSquare,
  Play,
  Search,
  Settings,
  Square,
} from 'lucide-react';
import type {
  BroadcastStatus,
  Language,
  LiveSessionNotes,
  OverlayPreset,
  SongRequestItem,
} from '../types/geozen';
import { POPULAR_LIVE_GAMES, SIMULATED_EVENTS } from '../data/catalog';
import { OverlayPreviewCanvas } from './OverlayPreviewCanvas';

interface StudioDashboardProps {
  language: Language;
  outputPreset: OverlayPreset;
  captureReady: boolean;
  captureStream: MediaStream | null;
  sessionNotes: LiveSessionNotes;
  onSessionNotesChange: (next: LiveSessionNotes) => void;
  testEvent: string;
  onTestEvent: (event: string) => void;
  broadcastStatus: BroadcastStatus;
  broadcastMessage: string;
  onGoLive: () => void;
  onStopLive: () => void;
  onOpenEditor: () => void;
  onOpenOutputSettings: () => void;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
}

export function StudioDashboard({
  language,
  outputPreset,
  captureReady,
  captureStream,
  sessionNotes,
  onSessionNotesChange,
  testEvent,
  onTestEvent,
  broadcastStatus,
  broadcastMessage,
  onGoLive,
  onStopLive,
  onOpenEditor,
  onOpenOutputSettings,
  nowPlaying,
  queue,
}: StudioDashboardProps) {
  const en = language === 'en';
  const [testComment, setTestComment] = useState('Halo GEOZEN!');
  const [gameOpen, setGameOpen] = useState(false);
  const [gameSearch, setGameSearch] = useState('');

  const filteredGames = useMemo(
    () =>
      POPULAR_LIVE_GAMES.filter((g) =>
        g.toLowerCase().includes(gameSearch.trim().toLowerCase())
      ),
    [gameSearch]
  );

  const isLive = broadcastStatus === 'live' || broadcastStatus === 'connecting';

  const statusTone =
    broadcastStatus === 'live'
      ? 'text-emerald-400 bg-emerald-500/10 border-emerald-500/30'
      : broadcastStatus === 'connecting'
        ? 'text-amber-300 bg-amber-500/10 border-amber-500/30'
        : broadcastStatus === 'error' || broadcastStatus === 'permission_required'
          ? 'text-rose-400 bg-rose-500/10 border-rose-500/30'
          : 'text-[var(--geo-muted)] bg-[var(--geo-surface-2)] border-[var(--geo-border)]';

  return (
    <div className="grid grid-cols-1 xl:grid-cols-12 gap-6 items-start">
      {/* Left: Output Preview Monitor */}
      <section className="xl:col-span-5 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
        <div className="flex items-start justify-between gap-4">
          <div className="min-w-0">
            <div className="text-xs font-medium text-[var(--geo-accent)]">
              {en ? 'Output preview' : 'Preview output'}
            </div>
            <h2 className="text-base font-semibold text-[var(--geo-text)] mt-0.5 truncate">
              {outputPreset.name}
              <span className="text-[var(--geo-muted)] font-normal mx-2">·</span>
              <span className="font-mono text-sm text-[var(--geo-muted)] tabular-nums">
                {outputPreset.width} × {outputPreset.height}
              </span>
            </h2>
          </div>
          <button
            type="button"
            onClick={onOpenEditor}
            className="flex items-center gap-1 text-xs font-medium text-[var(--geo-accent)] hover:underline whitespace-nowrap shrink-0 py-1"
          >
            {en ? 'Edit Preset' : 'Edit Preset'}
            <ChevronUp className="w-3.5 h-3.5" />
          </button>
        </div>

        <OverlayPreviewCanvas
          layers={outputPreset.layers}
          width={outputPreset.width}
          height={outputPreset.height}
          language={language}
          testEvent={testEvent}
          nowPlaying={nowPlaying}
          queue={queue}
          captureStream={captureStream}
          maxHeightClass="h-[380px] sm:h-[440px]"
        />

        <p className="text-xs text-[var(--geo-muted)] leading-relaxed">
          {en
            ? 'Layout preview only; live screen capture and event data appear when their sources are active.'
            : 'Simulasi susunan overlay. Capture layar dan event asli tampil saat sumbernya aktif.'}
        </p>
      </section>

      {/* Right: Live Control Center + Event Simulation */}
      <div className="xl:col-span-7 flex flex-col gap-6">
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
          <div>
            <div className="text-xs font-medium text-[var(--geo-accent)]">
              {en ? 'LIVE Control Center' : 'Pusat Kontrol LIVE'}
            </div>
            <h2 className="text-xl font-semibold text-[var(--geo-text)] mt-1 text-balance">
              {en ? 'Ready to go LIVE?' : 'Siap untuk LIVE?'}
            </h2>
            <p className="text-xs text-[var(--geo-muted)] mt-1">
              {en
                ? 'Session notes are stored on this device; RTMP destinations do not receive this metadata.'
                : 'Catatan sesi disimpan di perangkat ini; tujuan RTMP tidak menerima metadata ini.'}
            </p>
          </div>

          <div className="space-y-3">
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-[var(--geo-muted)]">
                {en ? 'LIVE title' : 'Judul LIVE'}
              </span>
              <input
                type="text"
                value={sessionNotes.title}
                onChange={(e) =>
                  onSessionNotesChange({ ...sessionNotes, title: e.target.value })
                }
                placeholder={
                  en ? 'Example: Rank push with viewers' : 'Contoh: Push rank bareng viewer'
                }
                className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2.5 text-sm text-[var(--geo-text)] placeholder:text-[var(--geo-muted)]/60 focus:outline-none focus:ring-2 focus:ring-[var(--geo-accent)]"
              />
            </label>

            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-[var(--geo-muted)]">
                {en ? 'LIVE description' : 'Deskripsi LIVE'}
              </span>
              <textarea
                rows={2}
                value={sessionNotes.description}
                onChange={(e) =>
                  onSessionNotesChange({ ...sessionNotes, description: e.target.value })
                }
                placeholder={
                  en
                    ? 'Write a description for viewers...'
                    : 'Tulis deskripsi untuk penonton...'
                }
                className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2.5 text-sm text-[var(--geo-text)] placeholder:text-[var(--geo-muted)]/60 focus:outline-none focus:ring-2 focus:ring-[var(--geo-accent)] resize-none"
              />
            </label>

            {/* Searchable Game / Category picker */}
            <div className="relative space-y-1.5">
              <span className="text-xs font-medium text-[var(--geo-muted)] block">
                {en ? 'Game / category' : 'Game / kategori'}
              </span>
              <button
                type="button"
                onClick={() => setGameOpen((o) => !o)}
                className="w-full flex items-center justify-between bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2.5 text-sm text-left hover:border-[var(--geo-accent)] transition-colors"
              >
                <span
                  className={
                    sessionNotes.game
                      ? 'text-[var(--geo-text)] truncate'
                      : 'text-[var(--geo-muted)]/70'
                  }
                >
                  {sessionNotes.game ||
                    (en ? 'Choose a game or search' : 'Pilih atau cari game')}
                </span>
                <ChevronDown className="w-4 h-4 text-[var(--geo-muted)] shrink-0" />
              </button>

              {gameOpen && (
                <div className="absolute z-30 left-0 right-0 mt-1 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl shadow-xl p-3 space-y-2">
                  <div className="relative">
                    <Search className="w-4 h-4 text-[var(--geo-muted)] absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      type="text"
                      value={gameSearch}
                      onChange={(e) => setGameSearch(e.target.value)}
                      placeholder={en ? 'Search game...' : 'Cari game...'}
                      className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg pl-9 pr-3 py-2 text-xs text-[var(--geo-text)] focus:outline-none focus:ring-2 focus:ring-[var(--geo-accent)]"
                      autoFocus
                    />
                  </div>
                  <div className="max-h-56 overflow-y-auto divide-y divide-[var(--geo-border)]/50">
                    {filteredGames.map((game) => (
                      <button
                        key={game}
                        type="button"
                        onClick={() => {
                          onSessionNotesChange({
                            ...sessionNotes,
                            game: game === 'Other / Custom' ? '' : game,
                          });
                          setGameOpen(false);
                          setGameSearch('');
                        }}
                        className="w-full text-left px-3 py-2 text-xs text-[var(--geo-text)] hover:bg-[var(--geo-surface-2)] transition-colors"
                      >
                        {game}
                      </button>
                    ))}
                    {filteredGames.length === 0 && (
                      <button
                        type="button"
                        onClick={() => {
                          onSessionNotesChange({
                            ...sessionNotes,
                            game: gameSearch.trim(),
                          });
                          setGameOpen(false);
                          setGameSearch('');
                        }}
                        className="w-full text-left px-3 py-2 text-xs font-medium text-[var(--geo-accent)] hover:bg-[var(--geo-surface-2)]"
                      >
                        {en
                          ? `Use custom: ${gameSearch}`
                          : `Gunakan kategori: ${gameSearch}`}
                      </button>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-3 pt-1">
            {isLive ? (
              <button
                type="button"
                onClick={onStopLive}
                className="flex-1 min-w-[160px] flex items-center justify-center gap-2 px-5 py-2.5 rounded-lg border border-rose-500/40 text-rose-400 hover:bg-rose-500/10 text-sm font-semibold transition-colors whitespace-nowrap"
              >
                <Square className="w-4 h-4 fill-current" />
                {en ? 'End LIVE' : 'Akhiri LIVE'}
              </button>
            ) : (
              <button
                type="button"
                onClick={onGoLive}
                disabled={broadcastStatus === 'stopping'}
                className="flex-1 min-w-[160px] flex items-center justify-center gap-2 px-5 py-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90 disabled:opacity-50 text-sm font-semibold transition-opacity whitespace-nowrap"
              >
                <Play className="w-4 h-4 fill-current" />
                {en ? 'Start LIVE' : 'Mulai LIVE'}
              </button>
            )}

            <button
              type="button"
              onClick={onOpenOutputSettings}
              className="flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] text-sm font-medium transition-colors whitespace-nowrap shrink-0"
            >
              <Settings className="w-4 h-4 text-[var(--geo-accent)]" />
              {en ? 'Output Settings' : 'Setelan Output'}
            </button>
          </div>

          <div className={`border rounded-lg p-3.5 space-y-1 ${statusTone}`}>
            <div className="text-xs font-semibold uppercase tracking-wider">
              {en ? 'Output status' : 'Status output'} · {broadcastStatus}
            </div>
            <div className="text-xs text-[var(--geo-text)]">{broadcastMessage}</div>
            <div className="text-[11px] text-[var(--geo-muted)]">
              {captureReady
                ? en
                  ? 'Screen capture permission is active for this session.'
                  : 'Izin screen capture tersedia pada sesi ini.'
                : en
                  ? 'Screen capture permission is requested when preparing or starting a session.'
                  : 'Izin screen capture diminta saat memulai jalur output yang didukung.'}
            </div>
          </div>
        </section>

        {/* Event & Comment Simulator */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
          <div className="flex items-center justify-between gap-4">
            <div>
              <h3 className="text-base font-semibold text-[var(--geo-text)]">
                {en ? 'Event & Comment Simulation' : 'Simulasi Event & Komentar'}
              </h3>
              <p className="text-xs text-[var(--geo-muted)] mt-0.5">
                {en
                  ? 'Simulated events only. Real events require a connected event source.'
                  : 'Event simulasi saja. Event asli memerlukan sumber event yang terhubung.'}
              </p>
            </div>
            <span className="text-xs font-medium text-[var(--geo-accent)] whitespace-nowrap shrink-0">
              {en ? 'Test only' : 'Uji coba'}
            </span>
          </div>

          <div className="flex flex-col sm:flex-row gap-2.5">
            <input
              type="text"
              value={testComment}
              onChange={(e) => setTestComment(e.target.value)}
              placeholder={en ? 'Enter a test comment' : 'Tulis komentar uji'}
              className="flex-1 bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3.5 py-2 text-sm text-[var(--geo-text)] focus:outline-none focus:ring-2 focus:ring-[var(--geo-accent)]"
            />
            <button
              type="button"
              disabled={!testComment.trim()}
              onClick={() => onTestEvent(`COMMENT · ${testComment.trim()}`)}
              className="flex items-center justify-center gap-2 px-4 py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold hover:opacity-90 disabled:opacity-40 whitespace-nowrap shrink-0"
            >
              <MessageSquare className="w-3.5 h-3.5" />
              {en ? 'Test comment' : 'Uji komentar'}
            </button>
          </div>

          <div className="grid grid-cols-3 sm:grid-cols-4 md:grid-cols-6 gap-2">
            {SIMULATED_EVENTS.flat().map((event) => (
              <button
                key={event}
                type="button"
                onClick={() => onTestEvent(`${event} · Event simulasi`)}
                className="px-2 py-2 text-[11px] font-medium rounded-lg border border-[var(--geo-border)] bg-[var(--geo-surface-2)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] hover:text-[var(--geo-accent)] transition-colors truncate"
              >
                {event}
              </button>
            ))}
          </div>

          <div className="rounded-lg bg-[var(--geo-surface-2)] border border-[var(--geo-border)] p-3.5">
            <div className="text-[11px] font-medium text-[var(--geo-accent)]">
              {en ? 'Alert preview' : 'Preview alert'}
            </div>
            <div className="text-sm font-medium text-[var(--geo-text)] mt-1">{testEvent}</div>
          </div>
        </section>
      </div>
    </div>
  );
}
