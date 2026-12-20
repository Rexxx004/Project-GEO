import React, { useRef } from 'react';
import {
  ArrowDown,
  ArrowUp,
  ExternalLink,
  FolderOpen,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  Trash2,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { LanguageCode, SongRequest } from '../types';

interface SongRequestScreenProps {
  language: LanguageCode;
  queue: SongRequest[];
  nowPlaying: SongRequest | null;
  commandInput: string;
  onCommandInput: (value: string) => void;
  commandResult: string;
  role: string;
  onRole: (role: string) => void;
  playing: boolean;
  onTogglePlaying: () => void;
  currentTime: number;
  duration: number;
  onSeek: (time: number) => void;
  volume: number;
  muted: boolean;
  onVolumeChange: (val: number) => void;
  onToggleMute: () => void;
  enabled: boolean;
  onEnabled: (enabled: boolean) => void;
  maxQueue: number;
  onMaxQueue: (val: number) => void;
  cooldown: number;
  onCooldown: (val: number) => void;
  rejectDuplicates: boolean;
  onRejectDuplicates: (val: boolean) => void;
  onPrevious: () => void;
  onNext: () => void;
  onMoveQueueItem: (index: number, delta: number) => void;
  onRemoveFromQueue: (id: string) => void;
  onClearQueue: () => void;
  onPickLocalFile: (file: File) => void;
  onRunCommand: () => void;
}

const ROLES = ['Host', 'Moderator', 'Viewer sudah follow', 'Viewer belum follow'];

function formatTime(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '0:00';
  const m = Math.floor(seconds / 60);
  const s = Math.floor(seconds % 60);
  return `${m}:${String(s).padStart(2, '0')}`;
}

export function SongRequestScreen({
  language,
  queue,
  nowPlaying,
  commandInput,
  onCommandInput,
  commandResult,
  role,
  onRole,
  playing,
  onTogglePlaying,
  currentTime,
  duration,
  onSeek,
  volume,
  muted,
  onVolumeChange,
  onToggleMute,
  enabled,
  onEnabled,
  maxQueue,
  onMaxQueue,
  cooldown,
  onCooldown,
  rejectDuplicates,
  onRejectDuplicates,
  onPrevious,
  onNext,
  onMoveQueueItem,
  onRemoveFromQueue,
  onClearQueue,
  onPickLocalFile,
  onRunCommand,
}: SongRequestScreenProps) {
  const en = language === 'en';
  const fileInputRef = useRef<HTMLInputElement>(null);

  const isYtMusic = nowPlaying?.sourceUri.startsWith('ytmusic:') ?? false;
  const isLocalAudio = Boolean(nowPlaying && !isYtMusic);

  return (
    <div className="space-y-4">
      <div>
        <h2 className="text-xl font-bold text-white">Song Request</h2>
        <p className="text-xs text-[#929DB0] mt-0.5">
          {en
            ? 'Viewer chat commands and music request queue.'
            : 'Command penonton dan antrean lagu.'}
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
        {/* Command Simulator */}
        <section className="lg:col-span-6 bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <div className="flex items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-semibold text-white">Song Request</h3>
              <p className="text-xs text-[#929DB0]">
                {enabled
                  ? en
                    ? 'Active (local demo)'
                    : 'Aktif (demo lokal)'
                  : en
                    ? 'Disabled'
                    : 'Nonaktif'}
              </p>
            </div>
            <ToggleSwitch checked={enabled} onChange={onEnabled} label="Toggle Song Request" />
          </div>

          <div className="space-y-1">
            <h4 className="text-xs font-semibold text-white">
              {en ? 'Command permissions' : 'Hak akses command'}
            </h4>
            <p className="text-[11px] text-[#929DB0]">
              {en
                ? 'Host & moderator: full access. Followers: full access. Non-followers: !play only.'
                : 'Host dan moderator: full akses. Viewer yang follow: full akses. Viewer belum follow: hanya !play.'}
            </p>
          </div>

          <div>
            <label htmlFor="song-role" className="block text-xs text-[#929DB0] mb-1.5">
              {en ? 'Simulate role' : 'Simulasi role'}
            </label>
            <select
              id="song-role"
              value={role}
              onChange={(e) => onRole(e.target.value)}
              className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white focus:outline-none focus:border-[#E0B15A]"
            >
              {ROLES.map((item) => (
                <option key={item} value={item}>
                  {item}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="song-cmd" className="block text-xs text-[#929DB0] mb-1.5">
              {en ? 'Test LIVE command' : 'Tes command LIVE'}
            </label>
            <input
              id="song-cmd"
              type="text"
              value={commandInput}
              onChange={(e) => onCommandInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') onRunCommand();
              }}
              className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono focus:outline-none focus:border-[#E0B15A]"
            />
          </div>

          <button
            type="button"
            onClick={onRunCommand}
            className="w-full py-2.5 px-4 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors"
          >
            {en ? 'Run simulated command' : 'Jalankan simulasi command'}
          </button>

          <p className="text-xs text-[#E0B15A]">{commandResult}</p>
          <p className="text-[11px] text-[#929DB0]">
            {en
              ? 'Requests open YouTube Music search results. Playback stays in YouTube Music.'
              : 'Request membuka hasil pencarian YouTube Music. Pemutaran lagu dikendalikan oleh YouTube Music.'}
          </p>
        </section>

        {/* Music Player & Queue */}
        <section className="lg:col-span-6 bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <div className="space-y-1">
            <h3 className="text-sm font-semibold text-white">Music player & queue</h3>
            <p className="text-sm font-medium text-white truncate">
              {nowPlaying
                ? `NOW PLAYING · ${nowPlaying.title} — ${nowPlaying.artist}`
                : en
                  ? 'No active track'
                  : 'Belum ada lagu aktif'}
            </p>
            <p className="text-xs text-[#929DB0]">
              {isYtMusic
                ? en
                  ? 'Selected · open and play in YouTube Music'
                  : 'Dipilih · buka dan putar melalui YouTube Music'
                : playing
                  ? en
                    ? 'Playing local audio file'
                    : 'File lokal sedang diputar'
                  : en
                    ? 'No local audio playing'
                    : 'Tidak ada audio lokal yang sedang diputar'}
            </p>
          </div>

          {/* Local Audio Progress Scrubber */}
          {isLocalAudio && (
            <div className="space-y-1">
              <input
                type="range"
                min={0}
                max={Math.max(1, duration)}
                step={0.1}
                value={Math.min(currentTime, Math.max(1, duration))}
                onChange={(e) => onSeek(Number(e.target.value))}
                className="w-full"
                aria-label="Audio progress"
              />
              <div className="flex items-center justify-between text-[11px] text-[#929DB0] tabular-nums font-mono">
                <span>{formatTime(currentTime)}</span>
                <span>{formatTime(duration)}</span>
              </div>
            </div>
          )}

          <input
            ref={fileInputRef}
            type="file"
            accept="audio/*"
            className="hidden"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) onPickLocalFile(file);
              e.target.value = '';
            }}
          />

          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl border border-[#30394A] text-sm font-semibold text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
          >
            <FolderOpen className="w-4 h-4" />
            <span>
              {en
                ? 'Play local audio file · Full track'
                : 'Putar file musik lokal · Full track'}
            </span>
          </button>

          <p className="text-[11px] text-[#929DB0]">
            {en
              ? 'YouTube Music opens via search link. GEOZEN does not extract audio from third-party services.'
              : 'YouTube Music dibuka melalui tautan pencarian. GEOZEN tidak mengekstrak audio dari layanan tersebut.'}
          </p>

          <div className="flex items-center justify-center gap-6 py-1">
            <button
              type="button"
              onClick={onPrevious}
              aria-label="Previous"
              className="w-11 h-11 rounded-full bg-[#202938] flex items-center justify-center text-white hover:bg-[#30394A] transition-colors"
            >
              <SkipBack className="w-5 h-5" />
            </button>
            <button
              type="button"
              onClick={onTogglePlaying}
              aria-label={isYtMusic ? 'Open YouTube Music' : playing ? 'Pause' : 'Resume'}
              className="w-14 h-14 rounded-full bg-[#E0B15A] flex items-center justify-center text-[#17130D] hover:bg-[#F3D18A] transition-colors"
            >
              {isYtMusic ? (
                <ExternalLink className="w-5 h-5" />
              ) : playing ? (
                <Pause className="w-6 h-6 fill-current" />
              ) : (
                <Play className="w-6 h-6 fill-current ml-0.5" />
              )}
            </button>
            <button
              type="button"
              onClick={onNext}
              aria-label="Next"
              className="w-11 h-11 rounded-full bg-[#202938] flex items-center justify-center text-white hover:bg-[#30394A] transition-colors"
            >
              <SkipForward className="w-5 h-5" />
            </button>
          </div>

          {/* Volume synced with Audio Mixer Music Channel */}
          <div className="flex items-center gap-3 pt-1">
            <button
              type="button"
              onClick={onToggleMute}
              aria-label="Toggle music mute"
              className="text-[#E0B15A] hover:text-[#F3D18A]"
            >
              {muted || volume === 0 ? (
                <VolumeX className="w-4 h-4" />
              ) : (
                <Volume2 className="w-4 h-4" />
              )}
            </button>
            <input
              type="range"
              min={0}
              max={100}
              value={muted ? 0 : volume}
              onChange={(e) => onVolumeChange(Number(e.target.value))}
              className="flex-1"
              aria-label="Music volume"
            />
            <span className="text-[11px] font-semibold text-[#E0B15A] tabular-nums w-9 text-right">
              {muted ? '0%' : `${volume}%`}
            </span>
          </div>

          <div className="h-px bg-[#30394A]" />

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <p className="text-[11px] font-bold tracking-wider text-[#E0B15A] tabular-nums">
                UP NEXT · {queue.length}
              </p>
              {queue.length > 0 && (
                <button
                  type="button"
                  onClick={onClearQueue}
                  className="text-[11px] font-semibold text-[#FF8585] hover:underline"
                >
                  {en ? 'Clear queue' : 'Kosongkan'}
                </button>
              )}
            </div>
            {queue.length === 0 ? (
              <p className="text-xs text-[#929DB0]">
                {en ? 'No requests in queue.' : 'Belum ada request.'}
              </p>
            ) : (
              <ul className="space-y-2 max-h-56 overflow-y-auto pr-1">
                {queue.map((item, idx) => (
                  <li
                    key={item.id}
                    className="flex items-center gap-2 py-2 px-3 rounded-lg bg-[#202938]"
                  >
                    <span className="text-xs text-[#929DB0] tabular-nums w-5 shrink-0">
                      {idx + 1}.
                    </span>
                    <div className="flex-1 min-w-0">
                      <p className="text-xs font-medium text-white truncate">{item.title}</p>
                      <p className="text-[11px] text-[#929DB0] truncate">
                        {item.artist} · {item.requester}
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={idx === 0}
                      onClick={() => onMoveQueueItem(idx, -1)}
                      aria-label="Move up"
                      className="p-1 text-[#929DB0] hover:text-white disabled:opacity-30 shrink-0"
                    >
                      <ArrowUp className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      disabled={idx === queue.length - 1}
                      onClick={() => onMoveQueueItem(idx, 1)}
                      aria-label="Move down"
                      className="p-1 text-[#929DB0] hover:text-white disabled:opacity-30 shrink-0"
                    >
                      <ArrowDown className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => onRemoveFromQueue(item.id)}
                      aria-label="Remove song"
                      className="p-1 text-[#929DB0] hover:text-[#FF8585] transition-colors shrink-0"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </section>
      </div>

      {/* Rules + Commands reference */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <section className="lg:col-span-6 bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <h3 className="text-sm font-semibold text-white">Request rules</h3>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between text-xs">
              <span className="text-[#929DB0]">
                {en ? 'Max queue size' : 'Maksimal antrean'}
              </span>
              <span className="text-[#E0B15A] font-semibold tabular-nums">{maxQueue}</span>
            </div>
            <input
              type="range"
              min={1}
              max={30}
              value={maxQueue}
              onChange={(e) => onMaxQueue(Number(e.target.value))}
              className="w-full"
            />
          </div>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between text-xs">
              <span className="text-[#929DB0]">Cooldown</span>
              <span className="text-[#E0B15A] font-semibold tabular-nums">
                {cooldown} {en ? 'sec' : 'detik'}
              </span>
            </div>
            <input
              type="range"
              min={0}
              max={120}
              value={cooldown}
              onChange={(e) => onCooldown(Number(e.target.value))}
              className="w-full"
            />
          </div>

          <div className="flex items-center justify-between">
            <span className="text-xs text-white">
              {en ? 'Reject duplicate songs' : 'Tolak lagu duplikat'}
            </span>
            <ToggleSwitch
              checked={rejectDuplicates}
              onChange={onRejectDuplicates}
              label="Reject duplicate songs"
            />
          </div>
        </section>

        <section className="lg:col-span-6 bg-[#171E2A] rounded-2xl p-5 space-y-2.5">
          <h3 className="text-sm font-semibold text-white">Commands</h3>
          <p className="text-xs text-[#929DB0] font-mono leading-relaxed">
            !play Judul Lagu - Penyanyi · !play Judul Lagu
            <br />
            !req / !request / !song · !skip · !next
            <br />
            !queue · !np · !clear · !pause · !resume · !help
          </p>
          <p className="text-[11px] text-[#929DB0]">
            {en
              ? 'Commands other than !play require host, moderator, or follower role.'
              : 'Selain !play, command memerlukan role host, moderator, atau viewer yang sudah follow.'}
          </p>
        </section>
      </div>
    </div>
  );
}

function ToggleSwitch({
  checked,
  onChange,
  label,
}: {
  checked: boolean;
  onChange: (value: boolean) => void;
  label: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      onClick={() => onChange(!checked)}
      className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition-colors ${
        checked ? 'bg-[#E0B15A]' : 'bg-[#30394A]'
      }`}
    >
      <span
        className={`inline-block h-4 w-4 transform rounded-full bg-white transition-transform ${
          checked ? 'translate-x-6' : 'translate-x-1'
        }`}
      />
    </button>
  );
}
