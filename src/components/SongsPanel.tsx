import React, { useRef } from 'react';
import {
  ArrowDown,
  ArrowUp,
  FolderOpen,
  ListMusic,
  Pause,
  Play,
  Send,
  SkipBack,
  SkipForward,
  Trash2,
  X,
} from 'lucide-react';
import type { Language, SongRequestItem, SongRole } from '../types/geozen';

interface SongsPanelProps {
  language: Language;
  queue: SongRequestItem[];
  nowPlaying: SongRequestItem | null;
  playing: boolean;
  enabled: boolean;
  onEnabledChange: (val: boolean) => void;
  role: SongRole;
  onRoleChange: (role: SongRole) => void;
  commandInput: string;
  onCommandInputChange: (val: string) => void;
  commandResult: string;
  searching: boolean;
  onRunCommand: () => void;
  onTogglePlaying: () => void;
  onPrevious: () => void;
  onNext: () => void;
  onClear: () => void;
  onRemoveItem: (id: string) => void;
  onMoveItem: (id: string, dir: 'up' | 'down') => void;
  onPickLocalFile: (file: File) => void;
  maxQueue: number;
  onMaxQueueChange: (val: number) => void;
  cooldown: number;
  onCooldownChange: (val: number) => void;
  rejectDuplicates: boolean;
  onRejectDuplicatesChange: (val: boolean) => void;
  progressPercent: number;
  volume: number;
  onVolumeChange: (val: number) => void;
}

const ROLES: SongRole[] = [
  'Host',
  'Moderator',
  'Viewer sudah follow',
  'Viewer belum follow',
];

export function SongsPanel({
  language,
  queue,
  nowPlaying,
  playing,
  enabled,
  onEnabledChange,
  role,
  onRoleChange,
  commandInput,
  onCommandInputChange,
  commandResult,
  searching,
  onRunCommand,
  onTogglePlaying,
  onPrevious,
  onNext,
  onClear,
  onRemoveItem,
  onMoveItem,
  onPickLocalFile,
  maxQueue,
  onMaxQueueChange,
  cooldown,
  onCooldownChange,
  rejectDuplicates,
  onRejectDuplicatesChange,
  progressPercent,
  volume,
  onVolumeChange,
}: SongsPanelProps) {
  const en = language === 'en';
  const fileRef = useRef<HTMLInputElement | null>(null);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) onPickLocalFile(file);
    e.target.value = '';
  };

  return (
    <div className="space-y-6 max-w-5xl">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h2 className="text-xl font-semibold text-[var(--geo-text)]">Song Request</h2>
          <p className="text-xs text-[var(--geo-muted)] mt-1">
            {en
              ? 'Music playback, queue controls, and viewer chat commands.'
              : 'Kontrol musik, antrean, dan command penonton.'}
          </p>
        </div>

        <label className="flex items-center gap-2.5 cursor-pointer text-xs font-medium text-[var(--geo-text)]">
          <span>{enabled ? (en ? 'Requests enabled' : 'Fitur aktif') : en ? 'Requests disabled' : 'Fitur nonaktif'}</span>
          <input
            type="checkbox"
            checked={enabled}
            onChange={(e) => onEnabledChange(e.target.checked)}
            className="w-4 h-4 accent-[var(--geo-accent)]"
          />
        </label>
      </div>

      {/* Now Playing */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3.5 min-w-0">
            <div className="w-12 h-12 rounded-lg bg-[var(--geo-accent-soft)] text-[var(--geo-accent)] flex items-center justify-center shrink-0">
              <ListMusic className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <div className="text-xs font-medium text-[var(--geo-accent)]">
                {nowPlaying
                  ? playing
                    ? en
                      ? 'Now playing'
                      : 'Sedang diputar'
                    : en
                      ? 'Paused'
                      : 'Dijeda'
                  : en
                    ? 'No active track'
                    : 'Belum ada lagu aktif'}
              </div>
              <div className="text-base font-semibold text-[var(--geo-text)] truncate">
                {nowPlaying?.title || (en ? 'Pick a local file or run !play' : 'Pilih file lokal atau jalankan !play')}
              </div>
              <div className="text-xs text-[var(--geo-muted)] truncate">
                {nowPlaying
                  ? `${nowPlaying.artist} · ${en ? 'Requested by' : 'Diminta oleh'} ${nowPlaying.requester}`
                  : en
                    ? 'Supports Audius search and local audio files.'
                    : 'Mendukung pencarian Audius dan file audio lokal.'}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <input
              ref={fileRef}
              type="file"
              accept="audio/*"
              className="hidden"
              onChange={handleFileChange}
            />
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              className="flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-[var(--geo-text)] hover:border-[var(--geo-accent)] whitespace-nowrap"
            >
              <FolderOpen className="w-3.5 h-3.5" />
              {en ? 'Local audio' : 'File lokal'}
            </button>
            <button
              type="button"
              onClick={onPrevious}
              aria-label="Previous"
              className="p-2 rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]"
            >
              <SkipBack className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={onTogglePlaying}
              aria-label={playing ? 'Pause' : 'Play'}
              className="p-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90"
            >
              {playing ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4" />}
            </button>
            <button
              type="button"
              onClick={onNext}
              aria-label="Next"
              className="p-2 rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)]"
            >
              <SkipForward className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="flex items-center gap-4">
          <div className="flex-1 h-1.5 bg-[var(--geo-surface-2)] rounded-full overflow-hidden">
            <div
              className="h-full bg-[var(--geo-accent)] transition-all"
              style={{ width: `${Math.max(0, Math.min(100, progressPercent))}%` }}
            />
          </div>
          <label className="flex items-center gap-2 text-xs text-[var(--geo-muted)] shrink-0">
            <span className="font-mono tabular-nums w-9 text-right">{Math.round(volume * 100)}%</span>
            <input
              type="range"
              min={0}
              max={1}
              step={0.01}
              value={volume}
              onChange={(e) => onVolumeChange(Number(e.target.value))}
              className="w-24 geo-slider"
            />
          </label>
        </div>
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Command Tester */}
        <section className="lg:col-span-5 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
          <div>
            <h3 className="text-sm font-semibold text-[var(--geo-accent)]">
              {en ? 'LIVE command test' : 'Uji command LIVE'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)] mt-1 leading-relaxed">
              {en
                ? 'This role selector is for local simulation only. The backend checks host, configured moderators, and listener follow status.'
                : 'Pemilih role ini hanya untuk simulasi lokal. Backend memeriksa host, moderator, dan status follow dari listener.'}
            </p>
          </div>

          <label className="block space-y-1.5 text-xs">
            <span className="text-[var(--geo-muted)]">{en ? 'Simulated role' : 'Role uji'}</span>
            <select
              value={role}
              onChange={(e) => onRoleChange(e.target.value as SongRole)}
              className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm text-[var(--geo-text)]"
            >
              {ROLES.map((r) => (
                <option key={r} value={r}>
                  {r}
                </option>
              ))}
            </select>
          </label>

          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (enabled && !searching && commandInput.trim()) onRunCommand();
            }}
            className="flex gap-2"
          >
            <input
              type="text"
              value={commandInput}
              onChange={(e) => onCommandInputChange(e.target.value)}
              placeholder={en ? 'Example: !play song title' : 'Contoh: !play judul lagu'}
              className="flex-1 bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm font-mono text-[var(--geo-text)]"
            />
            <button
              type="submit"
              disabled={!enabled || searching || !commandInput.trim()}
              className="px-3.5 py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] font-semibold text-xs disabled:opacity-40 flex items-center gap-1.5 shrink-0"
            >
              <Send className="w-3.5 h-3.5" />
              {searching ? '…' : en ? 'Run' : 'Kirim'}
            </button>
          </form>

          <div className="flex flex-wrap gap-1.5">
            {['!help', '!queue', '!np', '!skip', '!pause', '!resume', '!clear'].map((cmd) => (
              <button
                key={cmd}
                type="button"
                onClick={() => onCommandInputChange(cmd)}
                className="px-2 py-1 text-[11px] font-mono rounded-md border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-accent)] hover:border-[var(--geo-accent)]"
              >
                {cmd}
              </button>
            ))}
          </div>

          {commandResult && (
            <div className="p-3 rounded-lg bg-[var(--geo-surface-2)] border border-[var(--geo-border)] text-xs text-[var(--geo-text)]">
              {commandResult}
            </div>
          )}

          {/* Queue Rules */}
          <div className="pt-3 border-t border-[var(--geo-border)] space-y-3 text-xs">
            <div className="font-semibold text-[var(--geo-muted)]">
              {en ? 'Queue rules' : 'Aturan antrean'}
            </div>
            <label className="block space-y-1">
              <div className="flex justify-between">
                <span className="text-[var(--geo-text)]">{en ? 'Max queue size' : 'Maksimal antrean'}</span>
                <span className="font-mono tabular-nums text-[var(--geo-accent)]">{maxQueue}</span>
              </div>
              <input
                type="range"
                min={1}
                max={20}
                step={1}
                value={maxQueue}
                onChange={(e) => onMaxQueueChange(Number(e.target.value))}
                className="w-full geo-slider"
              />
            </label>
            <label className="block space-y-1">
              <div className="flex justify-between">
                <span className="text-[var(--geo-text)]">{en ? 'Request cooldown' : 'Cooldown request'}</span>
                <span className="font-mono tabular-nums text-[var(--geo-accent)]">{cooldown}s</span>
              </div>
              <input
                type="range"
                min={0}
                max={120}
                step={5}
                value={cooldown}
                onChange={(e) => onCooldownChange(Number(e.target.value))}
                className="w-full geo-slider"
              />
            </label>
            <label className="flex items-center justify-between cursor-pointer">
              <span className="text-[var(--geo-text)]">
                {en ? 'Reject duplicate tracks' : 'Tolak lagu duplikat'}
              </span>
              <input
                type="checkbox"
                checked={rejectDuplicates}
                onChange={(e) => onRejectDuplicatesChange(e.target.checked)}
                className="w-4 h-4 accent-[var(--geo-accent)]"
              />
            </label>
          </div>
        </section>

        {/* Queue List */}
        <section className="lg:col-span-7 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-semibold text-[var(--geo-text)]">
                {en ? 'Up next' : 'Antrean berikutnya'}
              </h3>
              <p className="text-xs text-[var(--geo-muted)] tabular-nums">
                {queue.length} / {maxQueue} {en ? 'tracks' : 'lagu'}
              </p>
            </div>
            <button
              type="button"
              disabled={queue.length === 0 && !nowPlaying}
              onClick={onClear}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-rose-500/30 text-rose-400 text-xs font-medium hover:bg-rose-500/10 disabled:opacity-35"
            >
              <Trash2 className="w-3.5 h-3.5" />
              {en ? 'Clear queue' : 'Kosongkan'}
            </button>
          </div>

          {queue.length === 0 ? (
            <div className="py-14 text-center text-xs text-[var(--geo-muted)]">
              {en
                ? 'Queue is empty. Use !play <title> or pick a local audio file.'
                : 'Antrean kosong. Gunakan !play <judul> atau pilih file audio lokal.'}
            </div>
          ) : (
            <div className="divide-y divide-[var(--geo-border)]">
              {queue.map((item, idx) => (
                <div
                  key={item.id}
                  className="py-3 flex items-center justify-between gap-3"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <span className="font-mono text-xs text-[var(--geo-muted)] w-5 tabular-nums shrink-0">
                      {idx + 1}.
                    </span>
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-[var(--geo-text)] truncate">
                        {item.title}
                      </div>
                      <div className="text-xs text-[var(--geo-muted)] truncate">
                        {item.artist} · {item.requester} · {item.source}
                      </div>
                    </div>
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      type="button"
                      disabled={idx === 0}
                      onClick={() => onMoveItem(item.id, 'up')}
                      className="p-1.5 text-[var(--geo-muted)] hover:text-[var(--geo-text)] disabled:opacity-30"
                      aria-label="Move up"
                    >
                      <ArrowUp className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      disabled={idx === queue.length - 1}
                      onClick={() => onMoveItem(item.id, 'down')}
                      className="p-1.5 text-[var(--geo-muted)] hover:text-[var(--geo-text)] disabled:opacity-30"
                      aria-label="Move down"
                    >
                      <ArrowDown className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => onRemoveItem(item.id)}
                      className="p-1.5 text-rose-400 hover:bg-rose-500/10 rounded"
                      aria-label="Remove"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
