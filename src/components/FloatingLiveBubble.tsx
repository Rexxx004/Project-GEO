import React, { useEffect, useRef, useState } from 'react';
import {
  Bell,
  Copy,
  Gift,
  Heart,
  MessageSquare,
  Mic,
  MicOff,
  Minimize2,
  Music2,
  Pause,
  Play,
  Send,
  SkipBack,
  SkipForward,
  Sliders,
  Square,
  UserPlus,
  Users,
  Volume2,
  X,
} from 'lucide-react';
import type {
  AudioMixerSettings,
  BroadcastStatus,
  FloatingMonitorSettings,
  Language,
  LiveEventEntry,
  SongRequestItem,
} from '../types/geozen';

interface FloatingLiveBubbleProps {
  visible: boolean;
  onClose: () => void;
  language: Language;
  settings: FloatingMonitorSettings;
  broadcastStatus: BroadcastStatus;
  liveSeconds: number;
  events: LiveEventEntry[];
  onSendEvent: (type: LiveEventEntry['type'], user: string, message: string, label: string) => void;
  onGoLive: () => void;
  onStopLive: () => void;
  audioMixer: AudioMixerSettings;
  onUpdateAudioMixer: (patch: Partial<AudioMixerSettings>) => void;
  nowPlaying: SongRequestItem | null;
  songPlaying: boolean;
  onToggleSong: () => void;
  onPrevSong: () => void;
  onNextSong: () => void;
  onToast: (msg: string) => void;
}

function formatDuration(totalSec: number): string {
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`;
}

export function FloatingLiveBubble({
  visible,
  onClose,
  language,
  settings,
  broadcastStatus,
  liveSeconds,
  events,
  onSendEvent,
  onGoLive,
  onStopLive,
  audioMixer,
  onUpdateAudioMixer,
  nowPlaying,
  songPlaying,
  onToggleSong,
  onPrevSong,
  onNextSong,
  onToast,
}: FloatingLiveBubbleProps) {
  const en = language === 'en';
  const [expanded, setExpanded] = useState(false);
  const [activeTab, setActiveTab] = useState<'feed' | 'controls'>('feed');
  const [commentDraft, setCommentDraft] = useState('');
  const [unreadCount, setUnreadCount] = useState(0);
  const [activePopup, setActivePopup] = useState<LiveEventEntry | null>(null);
  const [isInteracting, setIsInteracting] = useState(false);
  const [lastMicBeforeMute, setLastMicBeforeMute] = useState(0.8);

  // Position (right/bottom edge default like TikTok LIVE mobile)
  const [pos, setPos] = useState<{ x: number; y: number }>(() => ({
    x: typeof window !== 'undefined' ? Math.max(16, window.innerWidth - 76) : 300,
    y: typeof window !== 'undefined' ? Math.max(90, window.innerHeight - 200) : 400,
  }));
  const [panelSize, setPanelSize] = useState<{ w: number; h: number }>({
    w: Math.min(340, settings.masterWidth),
    h: Math.min(430, settings.masterHeight),
  });

  const dragRef = useRef<{
    startX: number;
    startY: number;
    origX: number;
    origY: number;
    moved: boolean;
  } | null>(null);

  const resizeRef = useRef<{
    startX: number;
    startY: number;
    origW: number;
    origH: number;
  } | null>(null);

  const prevEventIdRef = useRef<string | null>(events[0]?.id ?? null);
  const popupTimerRef = useRef<number | null>(null);
  const feedEndRef = useRef<HTMLDivElement | null>(null);

  // Keep panel dimensions synced when settings change dramatically
  useEffect(() => {
    setPanelSize({
      w: Math.max(260, Math.min(window.innerWidth - 24, settings.masterWidth)),
      h: Math.max(280, Math.min(window.innerHeight - 48, settings.masterHeight)),
    });
  }, [settings.masterWidth, settings.masterHeight]);

  // Trigger popup notification when a new event arrives
  useEffect(() => {
    const latest = events[0];
    if (!latest || latest.id === prevEventIdRef.current) return;
    prevEventIdRef.current = latest.id;

    if (!expanded) setUnreadCount((c) => Math.min(99, c + 1));

    const allowedByType =
      (latest.type === 'comment' && settings.popupComments) ||
      (latest.type === 'gift' && settings.popupGifts) ||
      (latest.type === 'follow' && settings.popupFollows) ||
      (latest.type !== 'comment' && latest.type !== 'gift' && latest.type !== 'follow');

    if (settings.popupEnabled && allowedByType && !expanded) {
      setActivePopup(latest);
      if (popupTimerRef.current) window.clearTimeout(popupTimerRef.current);
      popupTimerRef.current = window.setTimeout(
        () => setActivePopup(null),
        Math.max(1, settings.popupDuration) * 1000
      );
    }
  }, [events, expanded, settings.popupEnabled, settings.popupComments, settings.popupGifts, settings.popupFollows, settings.popupDuration]);

  // Clamp position inside viewport on resize or expand
  useEffect(() => {
    const clamp = () => {
      const targetW = expanded ? panelSize.w : settings.bubbleSize;
      const targetH = expanded ? panelSize.h : settings.bubbleSize;
      setPos((p) => ({
        x: Math.max(8, Math.min(window.innerWidth - targetW - 8, p.x)),
        y: Math.max(8, Math.min(window.innerHeight - targetH - 8, p.y)),
      }));
    };
    clamp();
    window.addEventListener('resize', clamp);
    return () => window.removeEventListener('resize', clamp);
  }, [expanded, panelSize.w, panelSize.h, settings.bubbleSize]);

  if (!visible) return null;

  const isLive = broadcastStatus === 'live' || broadcastStatus === 'connecting';
  const micMuted = audioMixer.microphone <= 0.01;
  const visibleEvents = events.slice(0, Math.max(5, settings.maxEvents));
  const giftCount = events.filter((e) => e.type === 'gift').length;
  const likeCount = events.filter((e) => e.type === 'like').length;

  const handleDragStart = (e: React.PointerEvent) => {
    e.stopPropagation();
    setIsInteracting(true);
    dragRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origX: pos.x,
      origY: pos.y,
      moved: false,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };

  const handleDragMove = (e: React.PointerEvent) => {
    const d = dragRef.current;
    if (!d) return;
    const dx = e.clientX - d.startX;
    const dy = e.clientY - d.startY;
    if (Math.abs(dx) > 4 || Math.abs(dy) > 4) d.moved = true;
    const w = expanded ? panelSize.w : settings.bubbleSize;
    const h = expanded ? panelSize.h : settings.bubbleSize;
    setPos({
      x: Math.max(8, Math.min(window.innerWidth - w - 8, d.origX + dx)),
      y: Math.max(8, Math.min(window.innerHeight - h - 8, d.origY + dy)),
    });
  };

  const handleDragEnd = (toggleOnClick: boolean) => {
    const d = dragRef.current;
    dragRef.current = null;
    setIsInteracting(false);
    if (d && !d.moved && toggleOnClick) {
      setExpanded(true);
      setUnreadCount(0);
      setActivePopup(null);
    }
  };

  const handleResizeStart = (e: React.PointerEvent) => {
    e.stopPropagation();
    resizeRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origW: panelSize.w,
      origH: panelSize.h,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };

  const handleResizeMove = (e: React.PointerEvent) => {
    const r = resizeRef.current;
    if (!r) return;
    const nextW = Math.max(260, Math.min(Math.min(520, window.innerWidth - 20), r.origW + (e.clientX - r.startX)));
    const nextH = Math.max(280, Math.min(Math.min(680, window.innerHeight - 28), r.origH + (e.clientY - r.startY)));
    setPanelSize({ w: nextW, h: nextH });
  };

  const handleResizeEnd = () => {
    resizeRef.current = null;
  };

  const handleSendComment = (e: React.FormEvent) => {
    e.preventDefault();
    const msg = commentDraft.trim();
    if (!msg) return;
    onSendEvent('comment', 'Host', msg, 'HOST');
    setCommentDraft('');
  };

  const handleCopyComment = () => {
    const msg = commentDraft.trim();
    if (!msg) return;
    navigator.clipboard
      ?.writeText(msg)
      .then(() => onToast(en ? 'Comment copied to clipboard.' : 'Komentar disalin ke clipboard.'))
      .catch(() => onToast(en ? 'Could not copy comment.' : 'Gagal menyalin komentar.'));
  };

  const toggleMicMute = () => {
    if (micMuted) {
      onUpdateAudioMixer({ microphone: lastMicBeforeMute > 0.05 ? lastMicBeforeMute : 0.8 });
    } else {
      setLastMicBeforeMute(audioMixer.microphone);
      onUpdateAudioMixer({ microphone: 0 });
    }
  };

  // Collapsed TikTok LIVE Mobile style bubble
  if (!expanded) {
    const onLeftHalf = pos.x < (typeof window !== 'undefined' ? window.innerWidth / 2 : 200);
    return (
      <div
        className="fixed z-50 select-none"
        style={{ left: `${pos.x}px`, top: `${pos.y}px` }}
      >
        {/* Popup notification toast anchored beside bubble */}
        {activePopup && (
          <div
            onClick={() => {
              setExpanded(true);
              setUnreadCount(0);
              setActivePopup(null);
            }}
            className={`absolute top-1/2 -translate-y-1/2 rounded-xl border border-white/15 px-3 py-2 shadow-2xl cursor-pointer transition-opacity ${
              onLeftHalf ? 'left-full ml-2.5' : 'right-full mr-2.5'
            }`}
            style={{
              width: `${Math.min(260, settings.popupWidth)}px`,
              backgroundColor: `rgba(17, 23, 34, ${settings.popupBackground})`,
              fontSize: `${settings.popupTextSize}px`,
            }}
          >
            <div
              className="flex items-center gap-1.5 font-semibold"
              style={{ opacity: settings.popupOpacity }}
            >
              {activePopup.type === 'gift' ? (
                <Gift className="w-3.5 h-3.5 text-amber-300 shrink-0" />
              ) : activePopup.type === 'follow' ? (
                <UserPlus className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
              ) : (
                <MessageSquare className="w-3.5 h-3.5 text-[var(--geo-accent)] shrink-0" />
              )}
              <span className="truncate text-white">{activePopup.user}</span>
            </div>
            <div
              className="text-slate-200 truncate mt-0.5"
              style={{ opacity: settings.popupOpacity }}
            >
              {activePopup.message}
            </div>
          </div>
        )}

        {/* Draggable Bubble */}
        <button
          type="button"
          aria-label="Open Floating LIVE Monitor"
          onPointerDown={handleDragStart}
          onPointerMove={handleDragMove}
          onPointerUp={() => handleDragEnd(true)}
          onPointerCancel={() => handleDragEnd(false)}
          className="relative rounded-full flex flex-col items-center justify-center shadow-2xl border-2 cursor-grab active:cursor-grabbing touch-none transition-opacity"
          style={{
            width: `${settings.bubbleSize}px`,
            height: `${settings.bubbleSize}px`,
            backgroundColor: '#131924',
            borderColor: isLive ? '#EF4444' : 'var(--geo-accent, #E0B15A)',
            opacity: isInteracting || unreadCount > 0 || isLive ? 1 : settings.bubbleIdleAlpha,
          }}
        >
          <span
            className="text-[11px] font-bold tracking-tight"
            style={{ color: isLive ? '#F87171' : 'var(--geo-accent, #E0B15A)' }}
          >
            {isLive ? 'LIVE' : 'GZ'}
          </span>
          {isLive && (
            <span className="text-[8px] font-mono tabular-nums text-white/90 leading-none mt-0.5">
              {formatDuration(liveSeconds)}
            </span>
          )}
          {unreadCount > 0 && (
            <span className="absolute -top-1 -right-1 min-w-[18px] h-[18px] px-1 rounded-full bg-rose-500 text-white text-[10px] font-bold flex items-center justify-center tabular-nums">
              {unreadCount}
            </span>
          )}
        </button>
      </div>
    );
  }

  // Expanded TikTok LIVE Mobile style Master Monitor Panel
  return (
    <div
      className="fixed z-50 rounded-2xl border border-white/15 shadow-2xl flex flex-col overflow-hidden backdrop-blur-md text-white select-none"
      style={{
        left: `${pos.x}px`,
        top: `${pos.y}px`,
        width: `${panelSize.w}px`,
        height: `${panelSize.h}px`,
        backgroundColor: `rgba(15, 21, 31, ${Math.max(0.7, settings.masterOpacity)})`,
      }}
    >
      {/* Drag Handle Header (TikTok LIVE mobile top bar) */}
      <div
        onPointerDown={handleDragStart}
        onPointerMove={handleDragMove}
        onPointerUp={() => handleDragEnd(false)}
        onPointerCancel={() => handleDragEnd(false)}
        className="flex items-center justify-between gap-2 px-3 py-2.5 bg-black/40 border-b border-white/10 cursor-grab active:cursor-grabbing touch-none shrink-0"
      >
        <div className="flex items-center gap-2 min-w-0">
          <span
            className={`px-1.5 py-0.5 rounded text-[10px] font-bold tracking-wide shrink-0 ${
              isLive ? 'bg-rose-500 text-white' : 'bg-white/10 text-slate-300'
            }`}
          >
            {isLive ? 'LIVE' : 'STANDBY'}
          </span>
          <span className="text-xs font-mono tabular-nums text-slate-200 truncate">
            {isLive ? formatDuration(liveSeconds) : '00:00'}
          </span>
        </div>

        <div className="flex items-center gap-2.5 text-[11px] text-slate-300 font-mono tabular-nums shrink-0">
          <span className="flex items-center gap-1" title="Likes">
            <Heart className="w-3 h-3 text-rose-400" />
            {likeCount}
          </span>
          <span className="flex items-center gap-1" title="Gifts">
            <Gift className="w-3 h-3 text-amber-300" />
            {giftCount}
          </span>
          <span className="flex items-center gap-1" title="Events">
            <Users className="w-3 h-3 text-sky-300" />
            {events.length}
          </span>
          <button
            type="button"
            onPointerDown={(e) => e.stopPropagation()}
            onClick={() => setExpanded(false)}
            title={en ? 'Minimize to bubble' : 'Perkecil ke bubble'}
            className="p-1 rounded hover:bg-white/10 text-slate-300"
          >
            <Minimize2 className="w-3.5 h-3.5" />
          </button>
          <button
            type="button"
            onPointerDown={(e) => e.stopPropagation()}
            onClick={onClose}
            title={en ? 'Hide monitor' : 'Sembunyikan monitor'}
            className="p-1 rounded hover:bg-white/10 text-slate-300"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      {/* Mode Switcher */}
      <div className="flex items-center gap-1 p-1.5 bg-black/25 border-b border-white/10 shrink-0">
        <button
          type="button"
          onClick={() => setActiveTab('feed')}
          className={`flex-1 flex items-center justify-center gap-1.5 py-1.5 rounded-lg text-[11px] font-semibold transition-colors ${
            activeTab === 'feed'
              ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]'
              : 'text-slate-300 hover:bg-white/10'
          }`}
        >
          <MessageSquare className="w-3.5 h-3.5" />
          {en ? 'Chat & Events' : 'Chat & Event'}
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('controls')}
          className={`flex-1 flex items-center justify-center gap-1.5 py-1.5 rounded-lg text-[11px] font-semibold transition-colors ${
            activeTab === 'controls'
              ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]'
              : 'text-slate-300 hover:bg-white/10'
          }`}
        >
          <Sliders className="w-3.5 h-3.5" />
          {en ? 'Quick Controls' : 'Kontrol Cepat'}
        </button>
      </div>

      {/* Body */}
      {activeTab === 'feed' ? (
        <div className="flex-1 flex flex-col min-h-0">
          {/* Quick simulate strip */}
          <div className="flex items-center gap-1 px-2.5 py-1.5 border-b border-white/10 shrink-0">
            <button
              type="button"
              onClick={() => onSendEvent('gift', '@viewer', en ? 'Sent Rose (1 coin)' : 'Mengirim Rose (1 koin)', 'GIFT')}
              className="flex-1 py-1 rounded bg-amber-500/15 hover:bg-amber-500/25 text-amber-300 text-[10px] font-semibold"
            >
              + Gift
            </button>
            <button
              type="button"
              onClick={() => onSendEvent('follow', '@viewer', en ? 'Started following' : 'Mulai mengikuti', 'FOLLOW')}
              className="flex-1 py-1 rounded bg-emerald-500/15 hover:bg-emerald-500/25 text-emerald-300 text-[10px] font-semibold"
            >
              + Follow
            </button>
            <button
              type="button"
              onClick={() => onSendEvent('like', '@viewer', en ? 'Liked the LIVE' : 'Menyukai LIVE', 'LIKE')}
              className="flex-1 py-1 rounded bg-rose-500/15 hover:bg-rose-500/25 text-rose-300 text-[10px] font-semibold"
            >
              + Like
            </button>
          </div>

          {/* Live Scroll Feed */}
          <div className="flex-1 overflow-y-auto px-3 py-2 space-y-1.5 select-text">
            {visibleEvents.length === 0 ? (
              <div className="h-full flex flex-col items-center justify-center text-center text-xs text-slate-400 px-3">
                <Bell className="w-5 h-5 mb-1.5 opacity-50" />
                <span>
                  {en
                    ? 'No events yet. Use the simulator or quick buttons above.'
                    : 'Belum ada event. Gunakan tombol uji atau simulator di Home.'}
                </span>
              </div>
            ) : (
              visibleEvents.map((ev) => (
                <div
                  key={ev.id}
                  className="rounded-lg bg-white/5 px-2.5 py-1.5 leading-snug"
                  style={{ fontSize: `${Math.max(10, settings.masterTextSize)}px` }}
                >
                  <span
                    className={`font-semibold mr-1.5 ${
                      ev.type === 'gift'
                        ? 'text-amber-300'
                        : ev.type === 'follow'
                          ? 'text-emerald-400'
                          : ev.type === 'like'
                            ? 'text-rose-400'
                            : 'text-[var(--geo-accent)]'
                    }`}
                  >
                    {ev.user}
                  </span>
                  <span className="text-slate-100 break-words">{ev.message}</span>
                </div>
              ))
            )}
            <div ref={feedEndRef} />
          </div>

          {/* Host Comment Input (Send locally + Copy for TikTok) */}
          <form
            onSubmit={handleSendComment}
            className="flex items-center gap-1.5 p-2 border-t border-white/10 bg-black/30 shrink-0"
          >
            <input
              type="text"
              value={commentDraft}
              onChange={(e) => setCommentDraft(e.target.value)}
              placeholder={en ? 'Write host note / comment…' : 'Tulis komentar / catatan…'}
              className="flex-1 min-w-0 bg-white/10 border border-white/10 rounded-lg px-2.5 py-1.5 text-xs text-white placeholder:text-slate-400 focus:outline-none focus:border-[var(--geo-accent)]"
            />
            <button
              type="button"
              onClick={handleCopyComment}
              disabled={!commentDraft.trim()}
              title={en ? 'Copy comment' : 'Salin komentar'}
              className="p-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-slate-200 disabled:opacity-35"
            >
              <Copy className="w-3.5 h-3.5" />
            </button>
            <button
              type="submit"
              disabled={!commentDraft.trim()}
              title={en ? 'Post to monitor' : 'Kirim ke monitor'}
              className="p-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] disabled:opacity-35"
            >
              <Send className="w-3.5 h-3.5" />
            </button>
          </form>
        </div>
      ) : (
        <div className="flex-1 overflow-y-auto p-3 space-y-3 text-xs">
          {/* LIVE Toggle & Mic Quick Button */}
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={isLive ? onStopLive : onGoLive}
              className={`flex items-center justify-center gap-1.5 py-2.5 rounded-xl font-semibold ${
                isLive
                  ? 'bg-rose-500/20 text-rose-300 border border-rose-500/40'
                  : 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]'
              }`}
            >
              {isLive ? <Square className="w-3.5 h-3.5 fill-current" /> : <Play className="w-3.5 h-3.5 fill-current" />}
              {isLive ? (en ? 'End LIVE' : 'Akhiri') : en ? 'Start LIVE' : 'Mulai'}
            </button>

            <button
              type="button"
              onClick={toggleMicMute}
              className={`flex items-center justify-center gap-1.5 py-2.5 rounded-xl font-semibold border ${
                micMuted
                  ? 'bg-rose-500/15 border-rose-500/40 text-rose-300'
                  : 'bg-white/10 border-white/15 text-white'
              }`}
            >
              {micMuted ? <MicOff className="w-3.5 h-3.5" /> : <Mic className="w-3.5 h-3.5" />}
              {micMuted ? (en ? 'Muted' : 'Bisu') : 'Mic On'}
            </button>
          </div>

          {/* Quick Audio Sliders */}
          <div className="rounded-xl bg-white/5 p-3 space-y-2.5">
            <div className="flex items-center gap-1.5 text-[11px] font-semibold text-[var(--geo-accent)]">
              <Volume2 className="w-3.5 h-3.5" />
              Audio Mixer
            </div>
            <QuickSlider
              label={en ? 'Mic' : 'Mikrofon'}
              value={audioMixer.microphone}
              onChange={(v) => onUpdateAudioMixer({ microphone: v })}
            />
            <QuickSlider
              label={en ? 'Game' : 'Game'}
              value={audioMixer.gameAudio}
              onChange={(v) => onUpdateAudioMixer({ gameAudio: v })}
            />
            <QuickSlider
              label={en ? 'Music' : 'Musik'}
              value={audioMixer.liveMusic}
              onChange={(v) => onUpdateAudioMixer({ liveMusic: v })}
            />
          </div>

          {/* Quick Music Player */}
          <div className="rounded-xl bg-white/5 p-3 space-y-2">
            <div className="flex items-center gap-1.5 text-[11px] font-semibold text-[var(--geo-accent)]">
              <Music2 className="w-3.5 h-3.5" />
              {en ? 'Music Control' : 'Kontrol Musik'}
            </div>
            <div className="truncate text-slate-200 font-medium">
              {nowPlaying?.title || (en ? 'No track playing' : 'Tidak ada lagu aktif')}
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={onPrevSong}
                className="flex-1 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 flex items-center justify-center"
              >
                <SkipBack className="w-3.5 h-3.5" />
              </button>
              <button
                type="button"
                onClick={onToggleSong}
                className="flex-1 py-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] flex items-center justify-center"
              >
                {songPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
              </button>
              <button
                type="button"
                onClick={onNextSong}
                className="flex-1 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 flex items-center justify-center"
              >
                <SkipForward className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Corner Resize Handle ↘ */}
      <div
        onPointerDown={handleResizeStart}
        onPointerMove={handleResizeMove}
        onPointerUp={handleResizeEnd}
        onPointerCancel={handleResizeEnd}
        title={en ? 'Drag to resize' : 'Geser untuk ubah ukuran'}
        className="h-3.5 flex items-center justify-end pr-2 text-[9px] text-slate-500 cursor-nwse-resize touch-none bg-black/25 shrink-0"
      >
        ↘
      </div>
    </div>
  );
}

function QuickSlider({
  label,
  value,
  onChange,
}: {
  label: string;
  value: number;
  onChange: (v: number) => void;
}) {
  return (
    <label className="flex items-center gap-2 text-[11px]">
      <span className="w-12 text-slate-300 shrink-0">{label}</span>
      <input
        type="range"
        min={0}
        max={1}
        step={0.01}
        value={Math.max(0, Math.min(1, value))}
        onChange={(e) => onChange(Number(e.target.value))}
        className="flex-1 geo-slider"
      />
      <span className="w-8 text-right font-mono tabular-nums text-slate-200">
        {Math.round(value * 100)}%
      </span>
    </label>
  );
}
