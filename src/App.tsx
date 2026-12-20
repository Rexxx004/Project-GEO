import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Home,
  Layers,
  Music2,
  Play,
  Radio,
  Settings,
  Square,
  UserCircle2,
  X,
} from 'lucide-react';
import type {
  AccentName,
  AppTab,
  AudioMixerSettings,
  BroadcastStatus,
  EditorSnapshot,
  FloatingMonitorSettings,
  Language,
  Layer,
  LiveEventEntry,
  LiveSessionNotes,
  NetworkRecommendation,
  OutputConfig,
  OverlayPreset,
  SongRequestItem,
  SongRole,
} from './types/geozen';
import {
  clearAllGeozenData,
  createDefaultLayer,
  createDefaultPresets,
  DEFAULT_AUDIO_MIXER,
  DEFAULT_FLOATING_MONITOR,
  DEFAULT_OUTPUT_CONFIG,
  DEFAULT_SESSION_NOTES,
  loadAccent,
  loadActivePresetIndex,
  loadAudioMixer,
  loadDarkTheme,
  loadFloatingMonitor,
  loadLanguage,
  loadOutputConfig,
  loadOutputPresetIndex,
  loadPresets,
  loadSessionNotes,
  saveAccent,
  saveActivePresetIndex,
  saveAudioMixer,
  saveDarkTheme,
  saveFloatingMonitor,
  saveLanguage,
  saveOutputConfig,
  saveOutputPresetIndex,
  savePresets,
  saveSessionNotes,
} from './utils/storage';
import { getNavLabel } from './utils/i18n';
import { parseLiveChatCommand } from './utils/commandParser';
import { isValidRtmpServerUrl } from './utils/validation';
import { GeozenLogo } from './components/GeozenLogo';
import { StudioDashboard } from './components/StudioDashboard';
import { OverlayEditor } from './components/OverlayEditor';
import { OutputPanel } from './components/OutputPanel';
import { SongsPanel } from './components/SongsPanel';
import { AccountPanel } from './components/AccountPanel';
import { SettingsPanel } from './components/SettingsPanel';
import { FloatingLiveBubble } from './components/FloatingLiveBubble';
import { OverlaySourceMode } from './components/OverlaySourceMode';

const NAV_TABS: { tab: AppTab; icon: React.ComponentType<{ className?: string }> }[] = [
  { tab: 'Studio', icon: Home },
  { tab: 'Editor', icon: Layers },
  { tab: 'Songs', icon: Music2 },
  { tab: 'Account Management', icon: UserCircle2 },
  { tab: 'Settings', icon: Settings },
];

export function App() {
  const isOverlayMode =
    typeof window !== 'undefined' &&
    new URLSearchParams(window.location.search).get('mode') === 'overlay';

  if (isOverlayMode) {
    return <OverlaySourceMode />;
  }

  return <GeozenStudioApp />;
}

function GeozenStudioApp() {
  const [tab, setTab] = useState<AppTab>('Studio');
  const [language, setLanguage] = useState<Language>(() => loadLanguage());
  const [darkTheme, setDarkTheme] = useState<boolean>(() => loadDarkTheme());
  const [accent, setAccent] = useState<AccentName>(() => loadAccent());

  const [presets, setPresets] = useState<OverlayPreset[]>(() => loadPresets());
  const [activePresetIndex, setActivePresetIndex] = useState<number>(() => {
    const p = loadPresets();
    const saved = loadActivePresetIndex();
    return Math.max(0, Math.min(p.length - 1, saved));
  });
  const [outputPresetIndex, setOutputPresetIndex] = useState<number>(() => {
    const p = loadPresets();
    const saved = loadOutputPresetIndex();
    return Math.max(0, Math.min(p.length - 1, saved));
  });
  const [selectedLayerId, setSelectedLayerId] = useState<number>(-1);
  const [undoStack, setUndoStack] = useState<EditorSnapshot[]>([]);
  const [redoStack, setRedoStack] = useState<EditorSnapshot[]>([]);

  const [outputConfig, setOutputConfig] = useState<OutputConfig>(() => loadOutputConfig());
  const [audioMixer, setAudioMixer] = useState<AudioMixerSettings>(() => loadAudioMixer());
  const [floatingMonitor, setFloatingMonitor] = useState<FloatingMonitorSettings>(() =>
    loadFloatingMonitor()
  );
  const [sessionNotes, setSessionNotes] = useState<LiveSessionNotes>(() => loadSessionNotes());
  const [recommendation, setRecommendation] = useState<NetworkRecommendation | null>(null);

  const [broadcastStatus, setBroadcastStatus] = useState<BroadcastStatus>('offline');
  const [broadcastMessage, setBroadcastMessage] = useState<string>('Belum ada sesi siaran.');
  const [testEvent, setTestEvent] = useState<string>('Belum ada event uji.');
  const [liveEvents, setLiveEvents] = useState<LiveEventEntry[]>([]);
  const [liveSeconds, setLiveSeconds] = useState<number>(0);
  const [floatingVisible, setFloatingVisible] = useState<boolean>(false);
  const [outputSettingsOpen, setOutputSettingsOpen] = useState<boolean>(false);

  const [captureStream, setCaptureStream] = useState<MediaStream | null>(null);

  // Song Request state
  const [songQueue, setSongQueue] = useState<SongRequestItem[]>([]);
  const [songHistory, setSongHistory] = useState<SongRequestItem[]>([]);
  const [songNowPlaying, setSongNowPlaying] = useState<SongRequestItem | null>(null);
  const [songPlaying, setSongPlaying] = useState<boolean>(false);
  const [songEnabled, setSongEnabled] = useState<boolean>(true);
  const [songRole, setSongRole] = useState<SongRole>('Host');
  const [songCommandInput, setSongCommandInput] = useState<string>('');
  const [songCommandResult, setSongCommandResult] = useState<string>('');
  const [songSearching, setSongSearching] = useState<boolean>(false);
  const [songMaxQueue, setSongMaxQueue] = useState<number>(20);
  const [songCooldown, setSongCooldown] = useState<number>(10);
  const [songRejectDuplicates, setSongRejectDuplicates] = useState<boolean>(true);
  const [songProgress, setSongProgress] = useState<number>(0);

  const [toast, setToast] = useState<string>('');
  const toastTimerRef = useRef<number | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const nextIdRef = useRef<number>(
    Math.max(1, ...presets.flatMap((p) => p.layers.map((l) => l.id))) + 1
  );

  const showToast = useCallback((msg: string) => {
    setToast(msg);
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToast(''), 3200);
  }, []);

  const triggerLiveEvent = useCallback(
    (type: LiveEventEntry['type'], user: string, message: string, label: string) => {
      const entry: LiveEventEntry = {
        id: `evt-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        type,
        label,
        user,
        message,
        timestamp: Date.now(),
      };
      setLiveEvents((prev) => [entry, ...prev].slice(0, 100));
      setTestEvent(`${label} · ${user}: ${message}`);
    },
    []
  );

  // Elapsed LIVE timer
  useEffect(() => {
    if (broadcastStatus !== 'live') {
      setLiveSeconds(0);
      return;
    }
    const timer = window.setInterval(() => setLiveSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(timer);
  }, [broadcastStatus]);

  // Theme & Accent DOM sync
  useEffect(() => {
    const root = document.documentElement;
    root.classList.toggle('dark', darkTheme);
    root.setAttribute('data-accent', accent);
    root.lang = language;
  }, [darkTheme, accent, language]);

  // Persistence
  useEffect(() => saveLanguage(language), [language]);
  useEffect(() => saveDarkTheme(darkTheme), [darkTheme]);
  useEffect(() => saveAccent(accent), [accent]);
  useEffect(() => savePresets(presets), [presets]);
  useEffect(() => saveActivePresetIndex(activePresetIndex), [activePresetIndex]);
  useEffect(() => saveOutputPresetIndex(outputPresetIndex), [outputPresetIndex]);
  useEffect(() => saveOutputConfig(outputConfig), [outputConfig]);
  useEffect(() => saveAudioMixer(audioMixer), [audioMixer]);
  useEffect(() => saveFloatingMonitor(floatingMonitor), [floatingMonitor]);
  useEffect(() => saveSessionNotes(sessionNotes), [sessionNotes]);

  // Audio playback element wiring
  useEffect(() => {
    const el = audioRef.current;
    if (!el) return;
    el.volume = Math.max(0, Math.min(1, audioMixer.localMusic));
  }, [audioMixer.localMusic]);

  useEffect(() => {
    const el = audioRef.current;
    if (!el) return;
    if (!songNowPlaying || !songNowPlaying.sourceUri) {
      el.pause();
      el.removeAttribute('src');
      setSongPlaying(false);
      setSongProgress(0);
      return;
    }
    if (el.src !== songNowPlaying.sourceUri) {
      el.src = songNowPlaying.sourceUri;
      el.load();
    }
    if (songPlaying) {
      void el.play().catch((err) => {
        setSongPlaying(false);
        setSongCommandResult(
          language === 'en'
            ? `Playback could not start: ${err?.message || 'blocked by browser'}`
            : `Pemutaran tidak bisa dimulai: ${err?.message || 'diblokir browser'}`
        );
      });
    } else {
      el.pause();
    }
  }, [songNowPlaying, songPlaying, language]);

  const activePreset = presets[activePresetIndex] || presets[0];
  const outputPreset = presets[outputPresetIndex] || presets[0];
  const en = language === 'en';

  // Live sync to ?mode=overlay Browser Source tabs/windows via BroadcastChannel
  const syncChannelRef = useRef<BroadcastChannel | null>(null);
  const latestOverlayStateRef = useRef({
    preset: outputPreset,
    testEvent,
    nowPlaying: songNowPlaying,
    queue: songQueue,
    language,
  });

  useEffect(() => {
    latestOverlayStateRef.current = {
      preset: outputPreset,
      testEvent,
      nowPlaying: songNowPlaying,
      queue: songQueue,
      language,
    };
    syncChannelRef.current?.postMessage(latestOverlayStateRef.current);
  }, [outputPreset, testEvent, songNowPlaying, songQueue, language]);

  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const ch = new BroadcastChannel('geozen-overlay-sync');
    syncChannelRef.current = ch;
    ch.onmessage = (ev: MessageEvent<{ type?: string }>) => {
      if (ev.data?.type === 'request-sync') {
        ch.postMessage(latestOverlayStateRef.current);
      }
    };
    return () => {
      ch.close();
      syncChannelRef.current = null;
    };
  }, []);

  // Editor history helpers
  const pushCheckpoint = useCallback(() => {
    const current = presets[activePresetIndex];
    if (!current) return;
    const snap: EditorSnapshot = {
      width: current.width,
      height: current.height,
      layers: current.layers.map((l) => ({ ...l })),
    };
    setUndoStack((prev) => [...prev.slice(-24), snap]);
    setRedoStack([]);
  }, [presets, activePresetIndex]);

  const handleUndo = () => {
    setUndoStack((prev) => {
      if (prev.length === 0) return prev;
      const last = prev[prev.length - 1];
      const current = presets[activePresetIndex];
      if (current) {
        setRedoStack((r) => [
          ...r,
          { width: current.width, height: current.height, layers: current.layers.map((l) => ({ ...l })) },
        ]);
      }
      setPresets((list) =>
        list.map((p, i) => (i === activePresetIndex ? { ...p, ...last } : p))
      );
      return prev.slice(0, -1);
    });
  };

  const handleRedo = () => {
    setRedoStack((prev) => {
      if (prev.length === 0) return prev;
      const next = prev[prev.length - 1];
      const current = presets[activePresetIndex];
      if (current) {
        setUndoStack((u) => [
          ...u,
          { width: current.width, height: current.height, layers: current.layers.map((l) => ({ ...l })) },
        ]);
      }
      setPresets((list) =>
        list.map((p, i) => (i === activePresetIndex ? { ...p, ...next } : p))
      );
      return prev.slice(0, -1);
    });
  };

  // Screen capture via browser MediaDevices API
  const prepareScreenCapture = async () => {
    if (!navigator.mediaDevices?.getDisplayMedia) {
      showToast(
        en
          ? 'Screen capture is not supported in this browser.'
          : 'Screen capture tidak didukung di browser ini.'
      );
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getDisplayMedia({
        video: true,
        audio: false,
      });
      stream.getVideoTracks().forEach((track) => {
        track.addEventListener('ended', () => {
          setCaptureStream(null);
          showToast(en ? 'Screen sharing stopped.' : 'Berbagi layar dihentikan.');
        });
      });
      setCaptureStream(stream);
      showToast(
        en ? 'Screen capture active in preview.' : 'Capture layar aktif di preview.'
      );
    } catch {
      showToast(
        en
          ? 'Screen capture permission was cancelled.'
          : 'Izin capture layar dibatalkan.'
      );
    }
  };

  const stopScreenCapture = () => {
    if (captureStream) {
      captureStream.getTracks().forEach((t) => t.stop());
      setCaptureStream(null);
    }
  };

  // Broadcast flow (mirrors MainActivity.kt honest validation)
  const handleGoLive = () => {
    if (outputConfig.streamMode !== 'Custom RTMP (fallback)') {
      setBroadcastStatus('offline');
      setBroadcastMessage(
        en
          ? 'TikTok profile login does not grant LIVE publishing permission. Configure and save an authorized RTMP/RTMPS destination in Output settings.'
          : 'Akun TikTok belum memberikan izin publikasi LIVE. Simpan tujuan RTMP/RTMPS yang diizinkan di pengaturan Output.'
      );
      showToast(
        en ? 'Save an RTMP destination in Output first.' : 'Simpan tujuan RTMP di Output terlebih dahulu.'
      );
      return;
    }
    if (!outputConfig.rtmpSaved || !isValidRtmpServerUrl(outputConfig.rtmpUrl) || !outputConfig.streamKey.trim()) {
      setBroadcastStatus('error');
      setBroadcastMessage(
        en
          ? 'Enter and save a valid RTMP/RTMPS server URL and stream key in Output settings.'
          : 'Masukkan dan simpan URL RTMP/RTMPS dan stream key yang valid di Output.'
      );
      showToast(
        en ? 'Invalid RTMP configuration.' : 'Konfigurasi RTMP belum valid.'
      );
      return;
    }
    setBroadcastStatus('live');
    setBroadcastMessage(
      en
        ? `Session preview active for ${outputConfig.outputResolution} @ ${outputConfig.fps} FPS (${outputConfig.bitrate} kbps). Raw RTMP relay requires the companion Android app or server encoder.`
        : `Preview sesi aktif (${outputConfig.outputResolution} @ ${outputConfig.fps} FPS · ${outputConfig.bitrate} kbps). Pengiriman RTMP langsung memerlukan encoder pendamping.`
    );
  };

  const handleStopLive = () => {
    setBroadcastStatus('offline');
    setBroadcastMessage(
      en ? 'Session ended.' : 'Sesi siaran diakhiri.'
    );
  };

  const handleSaveRtmp = () => {
    if (!isValidRtmpServerUrl(outputConfig.rtmpUrl) || !outputConfig.streamKey.trim()) {
      setOutputConfig((prev) => ({ ...prev, rtmpSaved: false }));
      showToast(
        en
          ? 'Enter a valid rtmp:// or rtmps:// URL and stream key.'
          : 'Masukkan URL RTMP/RTMPS dan stream key yang valid.'
      );
      return;
    }
    setOutputConfig((prev) => ({
      ...prev,
      streamMode: 'Custom RTMP (fallback)',
      rtmpUrl: prev.rtmpUrl.trim(),
      streamKey: prev.streamKey.trim(),
      rtmpSaved: true,
    }));
    showToast(
      en ? 'RTMP output saved locally.' : 'Output RTMP tersimpan secara lokal.'
    );
  };

  // Overlay layer mutations
  const handleAddLayer = (source: string) => {
    const type = source.split('|')[0];
    if (type === 'Screen Capture' && activePreset.layers.some((l) => l.type === 'Screen Capture')) {
      showToast(
        en
          ? 'This preset already has a Screen Capture layer.'
          : 'Preset ini sudah memiliki sumber Screen Capture.'
      );
      return;
    }
    const newLayer = createDefaultLayer(nextIdRef.current++, source);
    setPresets((list) =>
      list.map((p, i) =>
        i === activePresetIndex
          ? {
              ...p,
              layers: type === 'Screen Capture' ? [newLayer, ...p.layers] : [...p.layers, newLayer],
            }
          : p
      )
    );
    setSelectedLayerId(newLayer.id);
  };

  const handleUpdateLayer = (id: number, patch: Partial<Layer>) => {
    setPresets((list) =>
      list.map((p, i) =>
        i === activePresetIndex
          ? { ...p, layers: p.layers.map((l) => (l.id === id ? { ...l, ...patch } : l)) }
          : p
      )
    );
  };

  const handleDeleteLayer = (id: number) => {
    pushCheckpoint();
    setPresets((list) =>
      list.map((p, i) =>
        i === activePresetIndex
          ? { ...p, layers: p.layers.filter((l) => l.id !== id) }
          : p
      )
    );
    if (selectedLayerId === id) setSelectedLayerId(-1);
  };

  const handleDuplicateLayer = (id: number) => {
    const target = activePreset.layers.find((l) => l.id === id);
    if (!target) return;
    pushCheckpoint();
    const copy: Layer = {
      ...target,
      id: nextIdRef.current++,
      x: Math.min(0.9, target.x + 0.04),
      y: Math.min(0.9, target.y + 0.04),
    };
    setPresets((list) =>
      list.map((p, i) =>
        i === activePresetIndex ? { ...p, layers: [...p.layers, copy] } : p
      )
    );
    setSelectedLayerId(copy.id);
  };

  const handleMoveLayerOrder = (id: number, dir: 'up' | 'down') => {
    pushCheckpoint();
    setPresets((list) =>
      list.map((p, i) => {
        if (i !== activePresetIndex) return p;
        const arr = [...p.layers];
        const idx = arr.findIndex((l) => l.id === id);
        if (idx === -1) return p;
        const swap = dir === 'up' ? idx + 1 : idx - 1;
        if (swap < 0 || swap >= arr.length) return p;
        [arr[idx], arr[swap]] = [arr[swap], arr[idx]];
        return { ...p, layers: arr };
      })
    );
  };

  const handleApplyTemplate = (name: string, elements: string[]) => {
    pushCheckpoint();
    const layers = elements.map((el) => createDefaultLayer(nextIdRef.current++, el));
    setPresets((list) =>
      list.map((p, i) => (i === activePresetIndex ? { ...p, layers } : p))
    );
    setSelectedLayerId(layers[layers.length - 1]?.id ?? -1);
    showToast(en ? `Applied template: ${name}` : `Template diterapkan: ${name}`);
  };

  // Song Request controls
  const playNextSong = useCallback(() => {
    if (songNowPlaying) setSongHistory((h) => [...h, songNowPlaying]);
    if (songQueue.length > 0) {
      const [next, ...rest] = songQueue;
      setSongNowPlaying(next);
      setSongQueue(rest);
      setSongPlaying(true);
      setSongCommandResult(en ? `Playing: ${next.title}` : `Memutar: ${next.title}`);
    } else {
      setSongNowPlaying(null);
      setSongPlaying(false);
      setSongCommandResult(en ? 'Queue finished.' : 'Antrean selesai.');
    }
  }, [songNowPlaying, songQueue, en]);

  const playPreviousSong = () => {
    if (songHistory.length === 0) {
      setSongCommandResult(en ? 'No previous track.' : 'Tidak ada lagu sebelumnya.');
      return;
    }
    const prev = songHistory[songHistory.length - 1];
    setSongHistory((h) => h.slice(0, -1));
    if (songNowPlaying) setSongQueue((q) => [songNowPlaying, ...q]);
    setSongNowPlaying(prev);
    setSongPlaying(true);
  };

  const handlePickLocalAudio = (file: File) => {
    const objectUrl = URL.createObjectURL(file);
    const track: SongRequestItem = {
      id: `local-${Date.now()}`,
      title: file.name.replace(/\.[^.]+$/, ''),
      artist: en ? 'Local file' : 'File lokal',
      requester: 'Host',
      sourceUri: objectUrl,
      trackId: '',
      source: 'local',
    };
    if (!songNowPlaying) {
      setSongNowPlaying(track);
      setSongPlaying(true);
      setSongCommandResult(en ? `Playing local file: ${track.title}` : `Memutar file lokal: ${track.title}`);
    } else {
      setSongQueue((q) => [...q, track]);
      setSongCommandResult(en ? `Added to queue: ${track.title}` : `Ditambahkan ke antrean: ${track.title}`);
    }
  };

  const handleRunSongCommand = async () => {
    const raw = songCommandInput.trim();
    const cmd = parseLiveChatCommand(raw);
    const privileged = songRole !== 'Viewer belum follow';

    if (!songEnabled) {
      setSongCommandResult(en ? 'Song Request is disabled.' : 'Song Request sedang nonaktif.');
      return;
    }
    if (!cmd) {
      setSongCommandResult(en ? 'Unknown command. Type !help.' : 'Command tidak dikenal. Ketik !help.');
      return;
    }

    switch (cmd.kind) {
      case 'Help':
        setSongCommandResult('!play <title> · !req <title> · !skip · !pause · !resume · !queue · !np · !clear');
        return;
      case 'ShowQueue':
        setSongCommandResult(en ? `Queue: ${songQueue.length} track(s).` : `Antrean: ${songQueue.length} lagu.`);
        return;
      case 'NowPlaying':
        setSongCommandResult(
          songNowPlaying
            ? `${en ? 'Now playing' : 'Sedang diputar'}: ${songNowPlaying.title} — ${songNowPlaying.artist}`
            : en
              ? 'No active track.'
              : 'Belum ada lagu aktif.'
        );
        return;
      case 'Skip':
        if (privileged) playNextSong();
        else
          setSongCommandResult(
            en
              ? 'Only host, moderator, or followers can use this command.'
              : 'Command ini hanya untuk host, moderator, atau viewer yang follow.'
          );
        return;
      case 'Pause':
        if (privileged && songNowPlaying) {
          setSongPlaying(false);
          setSongCommandResult(en ? 'Playback paused.' : 'Pemutaran dijeda.');
        } else {
          setSongCommandResult(en ? 'Nothing to pause.' : 'Tidak ada audio yang diputar.');
        }
        return;
      case 'Resume':
        if (privileged && songNowPlaying) {
          setSongPlaying(true);
          setSongCommandResult(en ? 'Playback resumed.' : 'Pemutaran dilanjutkan.');
        } else {
          setSongCommandResult(en ? 'No track loaded to resume.' : 'Tidak ada lagu yang bisa dilanjutkan.');
        }
        return;
      case 'ClearQueue':
        if (privileged) {
          setSongQueue([]);
          setSongNowPlaying(null);
          setSongPlaying(false);
          setSongCommandResult(en ? 'Queue cleared.' : 'Antrean dikosongkan.');
        } else {
          setSongCommandResult(
            en
              ? 'Only host, moderator, or followers can clear the queue.'
              : 'Command ini hanya untuk host, moderator, atau viewer yang follow.'
          );
        }
        return;
      case 'SongRequest': {
        const allowed = privileged || raw.toLowerCase().startsWith('!play ');
        if (!allowed) {
          setSongCommandResult(
            en
              ? 'Non-followers can only use !play.'
              : 'Viewer belum follow hanya boleh memakai !play.'
          );
          return;
        }
        const total = songQueue.length + (songNowPlaying ? 1 : 0);
        if (total >= songMaxQueue) {
          setSongCommandResult(en ? 'Queue is full.' : 'Antrean sudah mencapai batas.');
          return;
        }
        const isDup =
          songNowPlaying?.title.toLowerCase() === cmd.query.toLowerCase() ||
          songQueue.some((i) => i.title.toLowerCase() === cmd.query.toLowerCase());
        if (songRejectDuplicates && isDup) {
          setSongCommandResult(en ? 'Track is already in the queue.' : 'Lagu sudah ada di antrean.');
          return;
        }
        setSongSearching(true);
        setSongCommandResult(en ? 'Searching Audius catalog…' : 'Mencari lagu di katalog Audius…');
        try {
          const url = `https://api.audius.co/v1/tracks/search?query=${encodeURIComponent(cmd.query)}&limit=8&sort_method=relevant`;
          const res = await fetch(url, { headers: { Accept: 'application/json' } });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const payload = (await res.json()) as {
            data?: Array<{
              id?: string;
              title?: string;
              is_streamable?: boolean;
              duration?: number;
              user?: { name?: string };
              artwork?: { '150x150'?: string };
            }>;
          };
          const found = (payload.data || []).find(
            (t) =>
              t.id &&
              t.is_streamable !== false &&
              Number(t.duration || 0) > 0 &&
              Number(t.duration || 0) <= 600
          );
          if (!found || !found.id) {
            setSongCommandResult(
              en
                ? 'Track not found, unavailable for streaming, or longer than 10 minutes.'
                : 'Lagu tidak ditemukan, tidak streamable, atau durasinya melebihi 10 menit.'
            );
            return;
          }
          const track: SongRequestItem = {
            id: `audius-${found.id}-${Date.now()}`,
            trackId: found.id,
            title: found.title || cmd.query,
            artist: found.user?.name || 'Audius artist',
            requester: songRole,
            source: 'audius',
            sourceUri: `https://api.audius.co/v1/tracks/${encodeURIComponent(found.id)}/stream`,
            durationSeconds: Number(found.duration || 0),
            artworkUrl: found.artwork?.['150x150'],
          };
          const dupTitle =
            songNowPlaying?.title.toLowerCase() === track.title.toLowerCase() ||
            songQueue.some((i) => i.title.toLowerCase() === track.title.toLowerCase());
          if (songRejectDuplicates && dupTitle) {
            setSongCommandResult(en ? 'Track is already in the queue.' : 'Lagu sudah ada di antrean.');
          } else if (!songNowPlaying) {
            setSongNowPlaying(track);
            setSongPlaying(true);
            setSongCommandResult(en ? `Now playing: ${track.title}` : `Memutar: ${track.title}`);
          } else {
            setSongQueue((q) => [...q, track]);
            setSongCommandResult(
              en ? `Added to queue: ${track.title}` : `Ditambahkan ke antrean: ${track.title}`
            );
          }
        } catch (err) {
          setSongCommandResult(
            en
              ? `Song search failed: ${err instanceof Error ? err.message : 'network error'}`
              : `Pencarian lagu gagal: ${err instanceof Error ? err.message : 'koneksi bermasalah'}`
          );
        } finally {
          setSongSearching(false);
        }
      }
    }
  };

  const handleResetAllData = () => {
    clearAllGeozenData();
    const defaults = createDefaultPresets();
    setPresets(defaults);
    setActivePresetIndex(0);
    setOutputPresetIndex(0);
    setSelectedLayerId(-1);
    setOutputConfig(DEFAULT_OUTPUT_CONFIG);
    setAudioMixer(DEFAULT_AUDIO_MIXER);
    setFloatingMonitor(DEFAULT_FLOATING_MONITOR);
    setSessionNotes(DEFAULT_SESSION_NOTES);
    setLanguage('id');
    setDarkTheme(true);
    setAccent('Amber');
    showToast(en ? 'Local data reset.' : 'Data lokal direset.');
  };

  const isLive = broadcastStatus === 'live' || broadcastStatus === 'connecting';

  return (
    <div className="min-h-screen flex bg-[var(--geo-bg)] text-[var(--geo-text)]">
      {/* Hidden HTML5 audio element for Song Request playback */}
      <audio
        ref={audioRef}
        onTimeUpdate={(e) => {
          const el = e.currentTarget;
          if (el.duration > 0) setSongProgress((el.currentTime / el.duration) * 100);
        }}
        onEnded={playNextSong}
      />

      {/* Desktop Sidebar */}
      {tab !== 'Editor' && (
        <aside className="hidden md:flex md:flex-col w-52 shrink-0 bg-[var(--geo-surface)] border-r border-[var(--geo-border)] px-3 py-4 sticky top-0 h-screen">
          <div className="flex items-center gap-2.5 px-2 mb-6">
            <GeozenLogo className="w-7 h-7 shrink-0" />
            <span className="text-base font-bold tracking-tight text-[var(--geo-text)] whitespace-nowrap">
              GEOZEN
            </span>
          </div>

          <nav className="flex flex-col gap-0.5 flex-1" aria-label="Primary navigation">
          {NAV_TABS.map(({ tab: itemTab, icon: Icon }) => {
            const active = tab === itemTab;
            return (
              <button
                key={itemTab}
                type="button"
                onClick={() => setTab(itemTab)}
                className={`flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors whitespace-nowrap ${
                  active
                    ? 'bg-[var(--geo-accent-soft)] text-[var(--geo-accent)]'
                    : 'text-[var(--geo-muted)] hover:text-[var(--geo-text)] hover:bg-[var(--geo-surface-2)]'
                }`}
              >
                <Icon className="w-4 h-4 shrink-0" />
                <span>{getNavLabel(itemTab, language)}</span>
              </button>
            );
          })}
        </nav>

          <div className="pt-3 border-t border-[var(--geo-border)] px-2 text-[11px] text-[var(--geo-muted)] space-y-0.5">
            <div className="truncate font-medium text-[var(--geo-text)]">
              {outputPreset.name}
            </div>
            <div className="font-mono tabular-nums text-[10px]">
              {outputConfig.outputResolution} · {outputConfig.fps} FPS · {outputConfig.bitrate} kbps
            </div>
          </div>
        </aside>
      )}

      {/* Main Content Area */}
      <div className={`flex-1 flex flex-col min-w-0 ${tab !== 'Editor' ? 'pb-16 md:pb-0' : ''}`}>
        {/* Clean single-row top header */}
        {tab !== 'Editor' && (
          <header className="sticky top-0 z-20 h-12 px-3 sm:px-5 bg-[var(--geo-surface)]/95 backdrop-blur border-b border-[var(--geo-border)] flex items-center justify-between gap-3">
            <div className="flex items-center gap-2 min-w-0">
              <GeozenLogo className="w-5 h-5 md:hidden shrink-0" />
              <h1 className="text-sm font-semibold text-[var(--geo-text)] truncate whitespace-nowrap">
                {getNavLabel(tab, language)}
              </h1>
              <span className="hidden sm:inline text-[var(--geo-muted)] text-xs">/</span>
              <span className="hidden sm:inline text-xs text-[var(--geo-muted)] truncate whitespace-nowrap">
                {outputPreset.name}
              </span>
            </div>

            <div className="flex items-center gap-1.5 shrink-0">
              <button
                type="button"
                onClick={() => setFloatingVisible((v) => !v)}
                className={`hidden sm:flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-medium border transition-colors whitespace-nowrap ${
                  floatingVisible
                    ? 'border-[var(--geo-accent-border)] bg-[var(--geo-accent-soft)] text-[var(--geo-accent)]'
                    : 'border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)]'
                }`}
              >
                <Radio className="w-3.5 h-3.5" />
                {floatingVisible ? (en ? 'Bubble On' : 'Bubble Aktif') : en ? 'Floating' : 'Floating'}
              </button>
              <button
                type="button"
                onClick={isLive ? handleStopLive : handleGoLive}
                className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
                  isLive
                    ? 'border border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
                    : 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90'
                }`}
              >
                {isLive ? (
                  <Square className="w-3 h-3 fill-current" />
                ) : (
                  <Play className="w-3 h-3 fill-current" />
                )}
                {isLive ? (en ? 'End LIVE' : 'Akhiri LIVE') : en ? 'Go LIVE' : 'Mulai LIVE'}
              </button>
            </div>
          </header>
        )}

        <main className={tab === 'Editor' ? 'flex-1' : 'flex-1 p-3 sm:p-4 max-w-[1400px] w-full mx-auto'}>
          {tab === 'Studio' && (
            <StudioDashboard
              language={language}
              outputPreset={outputPreset}
              outputConfig={outputConfig}
              captureReady={Boolean(captureStream)}
              captureStream={captureStream}
              onPrepareCapture={prepareScreenCapture}
              onStopCapture={stopScreenCapture}
              testEvent={testEvent}
              onTriggerEvent={triggerLiveEvent}
              broadcastStatus={broadcastStatus}
              broadcastMessage={broadcastMessage}
              onGoLive={handleGoLive}
              onStopLive={handleStopLive}
              onOpenEditor={() => setTab('Editor')}
              onOpenOutputSettings={() => setOutputSettingsOpen(true)}
              floatingVisible={floatingVisible}
              onToggleFloating={() => setFloatingVisible((v) => !v)}
              nowPlaying={songNowPlaying}
              queue={songQueue}
              songProgress={songProgress}
              onToast={showToast}
            />
          )}

          {tab === 'Editor' && (
            <OverlayEditor
              language={language}
              presets={presets}
              activePresetIndex={activePresetIndex}
              outputPresetIndex={outputPresetIndex}
              selectedLayerId={selectedLayerId}
              onBack={() => setTab('Studio')}
              onSelectLayer={setSelectedLayerId}
              onSelectPreset={(i) => {
                setActivePresetIndex(i);
                setSelectedLayerId(-1);
                setUndoStack([]);
                setRedoStack([]);
              }}
              onSetOutputPreset={(i) => {
                setOutputPresetIndex(i);
                showToast(en ? 'Output preset updated.' : 'Preset output diperbarui.');
              }}
              onCreatePreset={(name) => {
                const next: OverlayPreset = {
                  name,
                  width: 1080,
                  height: 1920,
                  layers: [createDefaultLayer(nextIdRef.current++, 'Screen Capture')],
                };
                setPresets((list) => [...list, next]);
                setActivePresetIndex(presets.length);
                setSelectedLayerId(-1);
              }}
              onRenamePreset={(idx, name) =>
                setPresets((list) => list.map((p, i) => (i === idx ? { ...p, name } : p)))
              }
              onDuplicatePreset={(idx) => {
                const src = presets[idx];
                if (!src) return;
                const copy: OverlayPreset = {
                  name: `${src.name} Copy`,
                  width: src.width,
                  height: src.height,
                  layers: src.layers.map((l) => ({ ...l, id: nextIdRef.current++ })),
                };
                setPresets((list) => [...list, copy]);
                setActivePresetIndex(presets.length);
              }}
              onDeletePreset={(idx) => {
                if (presets.length <= 1) return;
                setPresets((list) => list.filter((_, i) => i !== idx));
                setActivePresetIndex((cur) => Math.max(0, cur >= idx ? cur - 1 : cur));
                setOutputPresetIndex((cur) => Math.max(0, cur >= idx ? cur - 1 : cur));
                setSelectedLayerId(-1);
              }}
              onUpdatePresetSize={(width, height) =>
                setPresets((list) =>
                  list.map((p, i) => (i === activePresetIndex ? { ...p, width, height } : p))
                )
              }
              onAddLayer={handleAddLayer}
              onUpdateLayer={handleUpdateLayer}
              onDeleteLayer={handleDeleteLayer}
              onDuplicateLayer={handleDuplicateLayer}
              onMoveLayerOrder={handleMoveLayerOrder}
              onApplyTemplate={handleApplyTemplate}
              onUndo={handleUndo}
              onRedo={handleRedo}
              canUndo={undoStack.length > 0}
              canRedo={redoStack.length > 0}
              onCheckpoint={pushCheckpoint}
              testEvent={testEvent}
              nowPlaying={songNowPlaying}
              queue={songQueue}
              captureStream={captureStream}
            />
          )}

          {tab === 'Songs' && (
            <SongsPanel
              language={language}
              queue={songQueue}
              nowPlaying={songNowPlaying}
              playing={songPlaying}
              enabled={songEnabled}
              onEnabledChange={setSongEnabled}
              role={songRole}
              onRoleChange={setSongRole}
              commandInput={songCommandInput}
              onCommandInputChange={setSongCommandInput}
              commandResult={songCommandResult}
              searching={songSearching}
              onRunCommand={handleRunSongCommand}
              onTogglePlaying={() => {
                if (!songNowPlaying) {
                  setSongCommandResult(
                    en ? 'No track loaded yet.' : 'Belum ada lagu yang bisa diputar.'
                  );
                  return;
                }
                setSongPlaying((p) => !p);
              }}
              onPrevious={playPreviousSong}
              onNext={playNextSong}
              onClear={() => {
                setSongQueue([]);
                setSongNowPlaying(null);
                setSongPlaying(false);
                setSongCommandResult(en ? 'Local queue cleared.' : 'Antrean lokal dikosongkan.');
              }}
              onRemoveItem={(id) => setSongQueue((q) => q.filter((i) => i.id !== id))}
              onMoveItem={(id, dir) =>
                setSongQueue((q) => {
                  const arr = [...q];
                  const idx = arr.findIndex((i) => i.id === id);
                  if (idx === -1) return q;
                  const swap = dir === 'up' ? idx - 1 : idx + 1;
                  if (swap < 0 || swap >= arr.length) return q;
                  [arr[idx], arr[swap]] = [arr[swap], arr[idx]];
                  return arr;
                })
              }
              onPickLocalFile={handlePickLocalAudio}
              maxQueue={songMaxQueue}
              onMaxQueueChange={setSongMaxQueue}
              cooldown={songCooldown}
              onCooldownChange={setSongCooldown}
              rejectDuplicates={songRejectDuplicates}
              onRejectDuplicatesChange={setSongRejectDuplicates}
              progressPercent={songProgress}
              volume={audioMixer.localMusic}
              onVolumeChange={(v) => setAudioMixer((prev) => ({ ...prev, localMusic: v }))}
            />
          )}

          {tab === 'Account Management' && <AccountPanel language={language} />}

          {tab === 'Settings' && (
            <SettingsPanel
              language={language}
              onLanguageChange={setLanguage}
              darkTheme={darkTheme}
              onDarkThemeChange={setDarkTheme}
              accent={accent}
              onAccentChange={setAccent}
              captureActive={Boolean(captureStream)}
              onResetAllData={handleResetAllData}
            />
          )}
        </main>
      </div>

      {/* Mobile Bottom Navigation */}
      {tab !== 'Editor' && (
        <nav
          className="md:hidden fixed bottom-0 left-0 right-0 z-30 h-14 bg-[var(--geo-surface)] border-t border-[var(--geo-border)] flex items-center justify-around px-1"
          aria-label="Mobile navigation"
        >
          {NAV_TABS.map(({ tab: itemTab, icon: Icon }) => {
            const active = tab === itemTab;
            return (
              <button
                key={itemTab}
                type="button"
                onClick={() => setTab(itemTab)}
                className={`flex flex-col items-center justify-center gap-0.5 flex-1 py-1 text-[10px] font-medium whitespace-nowrap ${
                  active ? 'text-[var(--geo-accent)]' : 'text-[var(--geo-muted)]'
                }`}
              >
                <Icon className="w-4 h-4" />
                <span className="truncate max-w-[60px]">{getNavLabel(itemTab, language)}</span>
              </button>
            );
          })}
        </nav>
      )}

      {/* Setting Output Drawer / Modal */}
      {outputSettingsOpen && (
        <div
          className="fixed inset-0 z-40 flex justify-end bg-black/60 backdrop-blur-[1px]"
          onClick={() => setOutputSettingsOpen(false)}
          role="dialog"
          aria-modal="true"
          aria-label={en ? 'Output Settings' : 'Setting Output'}
        >
          <div
            className="w-full max-w-3xl h-full bg-[var(--geo-bg)] border-l border-[var(--geo-border)] flex flex-col shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="h-12 px-4 border-b border-[var(--geo-border)] bg-[var(--geo-surface)] flex items-center justify-between gap-3 shrink-0">
              <div className="min-w-0">
                <h2 className="text-sm font-semibold text-[var(--geo-text)] truncate">
                  {en ? 'Output Settings' : 'Setting Output'}
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setOutputSettingsOpen(false)}
                className="p-1.5 rounded-lg text-[var(--geo-muted)] hover:text-[var(--geo-text)] hover:bg-[var(--geo-surface-2)]"
                aria-label={en ? 'Close output settings' : 'Tutup setting output'}
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto p-3 sm:p-4">
              <OutputPanel
                language={language}
                broadcastStatus={broadcastStatus}
                broadcastMessage={broadcastMessage}
                onGoLive={handleGoLive}
                onStopLive={handleStopLive}
                outputConfig={outputConfig}
                onUpdateOutputConfig={(patch) =>
                  setOutputConfig((prev) => ({ ...prev, ...patch }))
                }
                onSaveRtmp={handleSaveRtmp}
                canvasWidth={outputPreset.width}
                canvasHeight={outputPreset.height}
                onCanvasSizeChange={(width, height) =>
                  setPresets((list) =>
                    list.map((p, i) => (i === outputPresetIndex ? { ...p, width, height } : p))
                  )
                }
                captureReady={Boolean(captureStream)}
                onPrepareCapture={prepareScreenCapture}
                onStopCapture={stopScreenCapture}
                audioMixer={audioMixer}
                onUpdateAudioMixer={(patch) =>
                  setAudioMixer((prev) => ({ ...prev, ...patch }))
                }
                floatingMonitor={floatingMonitor}
                onUpdateFloatingMonitor={(patch) =>
                  setFloatingMonitor((prev) => ({ ...prev, ...patch }))
                }
                floatingVisible={floatingVisible}
                onToggleFloating={() => setFloatingVisible((v) => !v)}
                recommendation={recommendation}
                onSetRecommendation={setRecommendation}
                onApplyRecommendation={() => {
                  if (!recommendation) return;
                  setOutputConfig((prev) => ({
                    ...prev,
                    outputResolution: recommendation.resolution,
                    fps: recommendation.fps,
                    bitrate: recommendation.bitrate,
                    qualityMode: 'Custom',
                  }));
                  showToast(en ? 'Recommended settings applied.' : 'Rekomendasi diterapkan.');
                }}
              />
            </div>
          </div>
        </div>
      )}

      {/* TikTok LIVE Mobile-style Floating Bubble & Master Panel */}
      <FloatingLiveBubble
        visible={floatingVisible}
        onClose={() => setFloatingVisible(false)}
        language={language}
        settings={floatingMonitor}
        broadcastStatus={broadcastStatus}
        liveSeconds={liveSeconds}
        events={liveEvents}
        onSendEvent={triggerLiveEvent}
        onGoLive={handleGoLive}
        onStopLive={handleStopLive}
        audioMixer={audioMixer}
        onUpdateAudioMixer={(patch) => setAudioMixer((prev) => ({ ...prev, ...patch }))}
        nowPlaying={songNowPlaying}
        songPlaying={songPlaying}
        onToggleSong={() => {
          if (!songNowPlaying) {
            showToast(en ? 'No track loaded yet.' : 'Belum ada lagu yang dimuat.');
            return;
          }
          setSongPlaying((p) => !p);
        }}
        onPrevSong={playPreviousSong}
        onNextSong={playNextSong}
        onToast={showToast}
      />

      {/* Toast notification */}
      {toast && (
        <div
          role="status"
          className="fixed bottom-16 md:bottom-5 left-1/2 -translate-x-1/2 z-[60] bg-[#1B2433] border border-[var(--geo-accent-border)] text-white text-xs font-medium px-4 py-2 rounded-lg shadow-xl max-w-[90vw] text-center"
        >
          {toast}
        </div>
      )}
    </div>
  );
}

export default App;
