import React, { useEffect, useRef, useState } from 'react';
import {
  Home,
  Layers,
  Music,
  Settings,
  Tv,
  UserCircle,
  X,
} from 'lucide-react';
import {
  BroadcastStatus,
  DEFAULT_OAUTH_BASE_URL,
  EditorSnapshot,
  LanguageCode,
  Layer,
  LiveChatMessage,
  LiveSessionRecord,
  NavTab,
  OverlayPreset,
  SongRequest,
  createLayer,
} from './types';
import {
  IntegrationsState,
  SetupState,
  clearTikTokAuth,
  loadIntegrationsState,
  loadLiveSessions,
  loadSetupState,
  loadTikTokAuth,
  saveLiveSessions,
  saveSetupState,
} from './lib/storage';
import { playAlertChime } from './lib/alertSound';
import { parseLiveCommand } from './lib/liveCommandParser';
import { GeozenLogoMark } from './components/GeozenIcons';
import { FirstLaunchSetup } from './components/FirstLaunchSetup';
import { HomeDashboard } from './components/HomeDashboard';
import { OverlayEditor } from './components/OverlayEditor';
import { IntegrationCenter } from './components/IntegrationCenter';
import { SongRequestScreen } from './components/SongRequestScreen';
import { AccountManagement } from './components/AccountManagement';
import { SettingsScreen } from './components/SettingsScreen';
import { FloatingMonitor } from './components/FloatingMonitor';

const OAUTH_BASE_URL =
  (import.meta.env.VITE_GEOZEN_OAUTH_BASE_URL as string | undefined)?.replace(/\/+$/, '') ||
  DEFAULT_OAUTH_BASE_URL;

const NAV_TABS: NavTab[] = [
  'Studio',
  'Editor',
  'Stream',
  'Songs',
  'Account Management',
  'Settings',
];

function getNavLabel(tab: NavTab, lang: LanguageCode): string {
  if (lang === 'en') {
    switch (tab) {
      case 'Stream':
        return 'Integrations';
      case 'Songs':
        return 'Music';
      case 'Account Management':
        return 'Account';
      default:
        return tab;
    }
  }
  switch (tab) {
    case 'Studio':
      return 'Home';
    case 'Editor':
      return 'Editor';
    case 'Stream':
      return 'Integrasi';
    case 'Songs':
      return 'Musik';
    case 'Account Management':
      return 'Akun';
    case 'Settings':
      return 'Setelan';
  }
}

function getNavIcon(tab: NavTab) {
  switch (tab) {
    case 'Studio':
      return Home;
    case 'Editor':
      return Layers;
    case 'Stream':
      return Tv;
    case 'Songs':
      return Music;
    case 'Account Management':
      return UserCircle;
    case 'Settings':
      return Settings;
  }
}

export function App() {
  const [setup, setSetup] = useState<SetupState>(() => loadSetupState());
  const [integrations, setIntegrations] = useState<IntegrationsState>(() =>
    loadIntegrationsState()
  );
  const [activeTab, setActiveTab] = useState<NavTab>('Studio');
  const [immersiveEditor, setImmersiveEditor] = useState(false);

  // Toast message (replaces Android Toast without window.alert)
  const [toast, setToast] = useState('');
  const showToast = (msg: string) => setToast(msg);

  useEffect(() => {
    if (!toast) return;
    const t = window.setTimeout(() => setToast(''), 4000);
    return () => window.clearTimeout(t);
  }, [toast]);

  // Persist setup state whenever it changes
  useEffect(() => {
    saveSetupState(setup);
  }, [setup]);

  // TikTok Auth state
  const [tiktokConnected, setTiktokConnected] = useState(false);
  const [tiktokDisplayName, setTiktokDisplayName] = useState('');
  const [tiktokStatus, setTiktokStatus] = useState('');
  const [sessionToken, setSessionToken] = useState(() => loadTikTokAuth().sessionToken);
  const [showLogoutConfirm, setShowLogoutConfirm] = useState(false);

  // Verify saved TikTok session on mount
  useEffect(() => {
    const auth = loadTikTokAuth();
    if (!auth.sessionToken || !OAUTH_BASE_URL.startsWith('https://')) return;
    fetch(`${OAUTH_BASE_URL}/v1/tiktok/session`, {
      headers: { Authorization: `Bearer ${auth.sessionToken}` },
    })
      .then(async (res) => {
        if (!res.ok) throw new Error('Sesi TikTok perlu dihubungkan ulang.');
        const data = (await res.json()) as { profile?: { displayName?: string } };
        setTiktokConnected(true);
        setTiktokDisplayName(data.profile?.displayName || '');
      })
      .catch(() => {
        clearTikTokAuth();
        setSessionToken('');
        setTiktokConnected(false);
        setTiktokDisplayName('');
      });
  }, []);

  function startTikTokLogin() {
    if (!OAUTH_BASE_URL.startsWith('https://')) {
      showToast('Backend OAuth GEOZEN belum dikonfigurasi.');
      return;
    }
    const anchor = document.createElement('a');
    anchor.href = `${OAUTH_BASE_URL}/oauth/tiktok/start`;
    anchor.target = '_blank';
    anchor.rel = 'noopener noreferrer';
    anchor.click();
    showToast('Halaman login TikTok dibuka di tab baru.');
  }

  async function logoutTikTok() {
    if (sessionToken && OAUTH_BASE_URL.startsWith('https://')) {
      try {
        await fetch(`${OAUTH_BASE_URL}/v1/tiktok/logout`, {
          method: 'POST',
          headers: { Authorization: `Bearer ${sessionToken}` },
        });
      } catch {
        // Ignore network errors on logout
      }
    }
    clearTikTokAuth();
    setSessionToken('');
    setTiktokConnected(false);
    setTiktokDisplayName('');
    setTiktokStatus('');
    setShowLogoutConfirm(false);
    showToast('Sesi TikTok berhasil diputus.');
  }

  // Broadcast, Capture & Live Output state
  const [captureGranted, setCaptureGranted] = useState(false);
  const [broadcastStatus, setBroadcastStatus] = useState<BroadcastStatus>('offline');
  const [broadcastMessage, setBroadcastMessage] = useState(
    'Siaga. Tekan Mulai Live Output atau Tangkap Layar.'
  );
  const [showFloatingMonitor, setShowFloatingMonitor] = useState(false);
  const [screenStream, setScreenStream] = useState<MediaStream | null>(null);
  const [cameraStream, setCameraStream] = useState<MediaStream | null>(null);
  const [micStream, setMicStream] = useState<MediaStream | null>(null);
  const [micLevel, setMicLevel] = useState(0);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [sessions, setSessions] = useState<LiveSessionRecord[]>(() => loadLiveSessions());
  const [chatMessages, setChatMessages] = useState<LiveChatMessage[]>([]);
  const [listenerStatus, setListenerStatus] = useState('');

  const sessionStartRef = useRef<number>(0);
  const sessionEventsRef = useRef<number>(0);
  const sessionGiftsRef = useRef<number>(0);
  const sessionLikesRef = useRef<number>(0);
  const sessionPeakViewersRef = useRef<number>(0);
  const sessionRecordedRef = useRef<boolean>(false);
  const lastEulerTsRef = useRef<number>(Date.now());
  const micRafRef = useRef<number>(0);
  const micCtxRef = useRef<AudioContext | null>(null);
  const screenStreamRef = useRef<MediaStream | null>(null);
  const cameraStreamRef = useRef<MediaStream | null>(null);
  const micStreamRef = useRef<MediaStream | null>(null);
  const micGainRef = useRef({
    muted: setup.audioMixer.micMuted,
    volume: setup.audioMixer.micVolume,
  });

  useEffect(() => {
    micGainRef.current = {
      muted: setup.audioMixer.micMuted,
      volume: setup.audioMixer.micVolume,
    };
  }, [setup.audioMixer.micMuted, setup.audioMixer.micVolume]);

  // Stop all active streams cleanly on unmount
  useEffect(() => {
    return () => {
      screenStreamRef.current?.getTracks().forEach((t) => t.stop());
      cameraStreamRef.current?.getTracks().forEach((t) => t.stop());
      micStreamRef.current?.getTracks().forEach((t) => t.stop());
      if (micRafRef.current) cancelAnimationFrame(micRafRef.current);
      if (micCtxRef.current) void micCtxRef.current.close().catch(() => {});
    };
  }, []);

  // Elapsed timer while LIVE Output is active
  useEffect(() => {
    if (broadcastStatus !== 'live') {
      return;
    }
    const timer = window.setInterval(() => {
      setElapsedSeconds(Math.floor((Date.now() - sessionStartRef.current) / 1000));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [broadcastStatus]);

  async function toggleScreenCapture(): Promise<boolean> {
    if (screenStreamRef.current) {
      screenStreamRef.current.getTracks().forEach((t) => t.stop());
      screenStreamRef.current = null;
      setScreenStream(null);
      showToast(setup.language === 'en' ? 'Screen capture stopped.' : 'Tangkap layar dihentikan.');
      return false;
    }
    if (!navigator.mediaDevices?.getDisplayMedia) {
      showToast(
        setup.language === 'en'
          ? 'Screen capture is not supported in this browser.'
          : 'Tangkap layar tidak didukung di browser ini.'
      );
      return false;
    }
    try {
      const stream = await navigator.mediaDevices.getDisplayMedia({
        video: { frameRate: { ideal: Number(setup.fps) || 30 } },
        audio: true,
      });
      screenStreamRef.current = stream;
      setScreenStream(stream);
      setCaptureGranted(true);
      stream.getVideoTracks()[0]?.addEventListener('ended', () => {
        screenStreamRef.current = null;
        setScreenStream(null);
      });
      showToast(setup.language === 'en' ? 'Screen capture active!' : 'Tangkap layar aktif!');
      return true;
    } catch {
      showToast(
        setup.language === 'en'
          ? 'Screen capture permission canceled.'
          : 'Izin tangkap layar dibatalkan.'
      );
      return false;
    }
  }

  async function toggleCamera() {
    if (cameraStreamRef.current) {
      cameraStreamRef.current.getTracks().forEach((t) => t.stop());
      cameraStreamRef.current = null;
      setCameraStream(null);
      showToast(setup.language === 'en' ? 'Camera stopped.' : 'Kamera ditutup.');
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      showToast(
        setup.language === 'en'
          ? 'Camera API is not supported in this browser.'
          : 'API kamera tidak didukung di browser ini.'
      );
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'user', width: { ideal: 1280 }, height: { ideal: 720 } },
        audio: false,
      });
      cameraStreamRef.current = stream;
      setCameraStream(stream);
      showToast(setup.language === 'en' ? 'Camera active!' : 'Kamera aktif!');
    } catch {
      showToast(
        setup.language === 'en'
          ? 'Camera permission denied or unavailable.'
          : 'Izin kamera ditolak atau tidak tersedia.'
      );
    }
  }

  async function toggleMic() {
    if (micStreamRef.current) {
      micStreamRef.current.getTracks().forEach((t) => t.stop());
      micStreamRef.current = null;
      setMicStream(null);
      setMicLevel(0);
      if (micRafRef.current) cancelAnimationFrame(micRafRef.current);
      if (micCtxRef.current) {
        void micCtxRef.current.close().catch(() => {});
        micCtxRef.current = null;
      }
      showToast(setup.language === 'en' ? 'Microphone muted.' : 'Mikrofon dimatikan.');
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      showToast(
        setup.language === 'en'
          ? 'Microphone API is not supported in this browser.'
          : 'API mikrofon tidak didukung di browser ini.'
      );
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
      micStreamRef.current = stream;
      setMicStream(stream);
      const Ctx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (Ctx) {
        const ctx = new Ctx();
        micCtxRef.current = ctx;
        const source = ctx.createMediaStreamSource(stream);
        const analyser = ctx.createAnalyser();
        analyser.fftSize = 128;
        source.connect(analyser);
        const data = new Uint8Array(analyser.frequencyBinCount);
        const tick = () => {
          if (!micStreamRef.current) return;
          analyser.getByteFrequencyData(data);
          let sum = 0;
          for (let i = 0; i < data.length; i++) sum += data[i];
          const avg = sum / Math.max(1, data.length) / 255;
          const volFactor = micGainRef.current.muted ? 0 : micGainRef.current.volume / 100;
          setMicLevel(Math.min(1, avg * 2.2 * volFactor));
          micRafRef.current = requestAnimationFrame(tick);
        };
        micRafRef.current = requestAnimationFrame(tick);
      }
      showToast(setup.language === 'en' ? 'Microphone active!' : 'Mikrofon aktif!');
    } catch {
      showToast(
        setup.language === 'en'
          ? 'Microphone permission denied.'
          : 'Izin mikrofon ditolak.'
      );
    }
  }

  async function startLiveFlow() {
    setBroadcastStatus('connecting');
    // Start local live output session cleanly; screen capture can be enabled anytime
    if (!screenStreamRef.current && typeof navigator.mediaDevices?.getDisplayMedia === 'function') {
      await toggleScreenCapture();
    }
    sessionStartRef.current = Date.now();
    sessionEventsRef.current = 0;
    sessionGiftsRef.current = 0;
    sessionLikesRef.current = 0;
    sessionPeakViewersRef.current = 0;
    sessionRecordedRef.current = false;
    setElapsedSeconds(0);
    setBroadcastStatus('live');
    setShowFloatingMonitor(true);
    setBroadcastMessage(
      setup.language === 'en'
        ? 'Local Live Output is active. Use Clean Output / PiP for OBS or TikTok LIVE Studio, or Record .webm locally.'
        : 'Live Output lokal aktif. Gunakan Output Bersih / PiP untuk OBS / TikTok LIVE Studio, atau Rekam .webm lokal.'
    );
  }

  function stopLiveFlow() {
    if (broadcastStatus === 'live' && sessionStartRef.current > 0) {
      const endedAt = Date.now();
      const durationSeconds = Math.max(1, Math.floor((endedAt - sessionStartRef.current) / 1000));
      const activeOut = setup.presets[setup.outputPreset] || setup.presets[0];
      const record: LiveSessionRecord = {
        id: crypto.randomUUID(),
        startedAt: sessionStartRef.current,
        endedAt,
        durationSeconds,
        presetName: activeOut?.name || 'Main',
        resolution: `${activeOut?.width || 1080}×${activeOut?.height || 1920}`,
        peakViewers: sessionPeakViewersRef.current,
        likes: sessionLikesRef.current,
        gifts: sessionGiftsRef.current,
        eventsCount: sessionEventsRef.current,
        recorded: sessionRecordedRef.current,
        title: setup.liveTitle.trim() || activeOut?.name || 'LIVE Session',
      };
      setSessions((prev) => {
        const next = [record, ...prev].slice(0, 12);
        saveLiveSessions(next);
        return next;
      });
    }
    setBroadcastStatus('offline');
    setBroadcastMessage(
      setup.language === 'en'
        ? 'Live session stopped and saved to history.'
        : 'Sesi live dihentikan dan disimpan ke riwayat.'
    );
  }

  // Simulated & live event pipeline shared across Studio, Editor, Canvas Output, Alert SFX & Chat
  const [homeTestEvent, setHomeTestEvent] = useState('Belum ada event uji.');

  function pushLiveEvent(
    eventText: string,
    sender = 'Viewer',
    text = '',
    kind: LiveChatMessage['kind'] = 'comment'
  ) {
    setHomeTestEvent(eventText);
    sessionEventsRef.current += 1;
    if (kind === 'gift') sessionGiftsRef.current += 1;
    if (kind === 'like') sessionLikesRef.current += 1;

    setChatMessages((prev) => [
      ...prev.slice(-29),
      {
        id: crypto.randomUUID(),
        sender,
        text: text || eventText,
        kind,
        timestamp: Date.now(),
      },
    ]);

    // Trigger synthesized Web Audio chime if active preset has an alert with sound enabled
    const outPreset = setup.presets[setup.outputPreset] || setup.presets[0];
    const alertLayer = outPreset?.layers.find((l) => l.visible && l.type === 'LIVE Alert');
    if (alertLayer?.alertSoundEnabled) {
      playAlertChime(eventText, alertLayer.alertSoundVolume ?? 70);
    }

    // Increment Goal Bar automatically for Follow / Gift simulation
    if (kind === 'follow' || kind === 'gift') {
      setSetup((prev) => {
        const outIdx = prev.outputPreset;
        const targetPreset = prev.presets[outIdx];
        if (!targetPreset) return prev;
        const hasGoal = targetPreset.layers.some((l) => l.visible && l.type === 'Goal Bar');
        if (!hasGoal) return prev;
        const presets = prev.presets.map((p, idx) =>
          idx !== outIdx
            ? p
            : {
                ...p,
                layers: p.layers.map((l) =>
                  l.type === 'Goal Bar' && l.visible
                    ? { ...l, goalCurrent: l.goalCurrent + 1 }
                    : l
                ),
              }
        );
        return { ...prev, presets };
      });
    }
  }

  // Cloudflare Worker / Euler Stream event poller
  useEffect(() => {
    if (!integrations.listenerEnabled) {
      setListenerStatus('');
      return;
    }
    const base = integrations.eulerWorkerUrl.trim().replace(/\/+$/, '');
    if (!base.startsWith('https://')) {
      setListenerStatus('URL Worker Cloudflare tidak valid.');
      return;
    }
    let cancelled = false;
    setListenerStatus(
      setup.language === 'en'
        ? 'Polling Cloudflare / Euler Stream Worker...'
        : 'Memantau event Cloudflare / Euler Stream Worker...'
    );

    const poll = async () => {
      if (cancelled) return;
      try {
        const res = await fetch(
          `${base}/v1/live/events?since=${lastEulerTsRef.current}&limit=20`
        );
        if (!res.ok) {
          if (!cancelled) {
            setListenerStatus(`Worker HTTP ${res.status} — cek deployment route /v1/live/events.`);
          }
          return;
        }
        const data = (await res.json()) as {
          ok?: boolean;
          events?: Array<{
            id?: string;
            type?: string;
            username?: string;
            nickname?: string;
            text?: string;
            giftName?: string;
            giftCount?: number;
            viewerCount?: number | null;
            likeTotal?: number | null;
            timestamp?: number;
          }>;
        };
        const events = Array.isArray(data.events) ? data.events : [];
        if (events.length > 0 && !cancelled) {
          events.forEach((ev) => {
            if (typeof ev.timestamp === 'number' && ev.timestamp > lastEulerTsRef.current) {
              lastEulerTsRef.current = ev.timestamp;
            }
            const t = String(ev.type || 'comment').toLowerCase();
            const sender = ev.nickname || ev.username || 'Viewer';
            const detail =
              t === 'gift'
                ? `${ev.giftName || 'Gift'} x${ev.giftCount || 1}`
                : t === 'follow'
                  ? 'mulai mengikuti'
                  : t === 'share'
                    ? 'membagikan LIVE'
                    : ev.text || t;
            const kind: LiveChatMessage['kind'] =
              t === 'gift' || t === 'follow' || t === 'share' || t === 'like' || t === 'comment'
                ? t
                : 'system';
            if (typeof ev.viewerCount === 'number') {
              sessionPeakViewersRef.current = Math.max(sessionPeakViewersRef.current, ev.viewerCount);
            }
            if (typeof ev.likeTotal === 'number') {
              sessionLikesRef.current = Math.max(sessionLikesRef.current, ev.likeTotal);
            }
            pushLiveEvent(`${t.toUpperCase()} • ${sender}: ${detail}`, sender, detail, kind);
          });
          setListenerStatus(
            setup.language === 'en'
              ? `Connected · ${events.length} new event(s)`
              : `Terhubung · ${events.length} event baru`
          );
        }
      } catch {
        if (!cancelled) {
          setListenerStatus(
            setup.language === 'en'
              ? 'Waiting for Cloudflare Worker response...'
              : 'Menunggu respons Cloudflare Worker...'
          );
        }
      }
    };

    void poll();
    const interval = window.setInterval(() => void poll(), 4000);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
    };
  }, [integrations.listenerEnabled, integrations.eulerWorkerUrl, setup.language]);

  // Canvas resolution modal
  const [resolutionDialog, setResolutionDialog] = useState(false);
  const [resW, setResW] = useState(String(setup.canvasWidth));
  const [resH, setResH] = useState(String(setup.canvasHeight));

  // Overlay Editor state
  const [selectedLayerId, setSelectedLayerId] = useState(-1);
  const nextIdRef = useRef(
    Math.max(
      1,
      ...setup.presets.flatMap((p) => p.layers.map((l) => l.id + 1))
    )
  );

  const activePreset = setup.presets[setup.activePreset] || setup.presets[0];
  const outputPreset = setup.presets[setup.outputPreset] || setup.presets[0];

  function updateActivePreset(updater: (preset: OverlayPreset) => OverlayPreset) {
    setSetup((prev) => {
      const presets = prev.presets.map((p, idx) =>
        idx === prev.activePreset ? updater({ ...p, layers: [...p.layers] }) : p
      );
      return { ...prev, presets };
    });
  }

  function handleRestoreSnapshot(snap: EditorSnapshot) {
    setSetup((prev) => ({
      ...prev,
      canvasWidth: snap.width,
      canvasHeight: snap.height,
      presets: prev.presets.map((p, idx) =>
        idx === prev.activePreset
          ? { ...p, width: snap.width, height: snap.height, layers: snap.layers.map((l) => ({ ...l })) }
          : p
      ),
    }));
  }

  function handleAddLayer(source: string) {
    const [rawType, ...rest] = source.split('|');
    const detail = rest.join('|');
    const id = nextIdRef.current++;
    const layer = createLayer(id, rawType, detail);
    updateActivePreset((p) => ({ ...p, layers: [...p.layers, layer] }));
    setSelectedLayerId(id);
  }

  function handleUpdateLayer(id: number, patch: Partial<Layer>) {
    updateActivePreset((p) => ({
      ...p,
      layers: p.layers.map((l) => (l.id === id ? { ...l, ...patch } : l)),
    }));
  }

  function handleToggleLayer(id: number) {
    updateActivePreset((p) => ({
      ...p,
      layers: p.layers.map((l) => (l.id === id ? { ...l, visible: !l.visible } : l)),
    }));
  }

  function handleDeleteLayer(id: number) {
    updateActivePreset((p) => ({
      ...p,
      layers: p.layers.filter((l) => l.id !== id),
    }));
    if (selectedLayerId === id) setSelectedLayerId(-1);
  }

  function handleReorderLayer(id: number, delta: number) {
    updateActivePreset((p) => {
      const idx = p.layers.findIndex((l) => l.id === id);
      const target = idx + delta;
      if (idx < 0 || target < 0 || target >= p.layers.length) return p;
      const copy = [...p.layers];
      const [moved] = copy.splice(idx, 1);
      copy.splice(target, 0, moved);
      return { ...p, layers: copy };
    });
  }

  // Song Request state + HTML5 Audio player
  const [songQueue, setSongQueue] = useState<SongRequest[]>([]);
  const [songHistory, setSongHistory] = useState<SongRequest[]>([]);
  const [songNowPlaying, setSongNowPlaying] = useState<SongRequest | null>(null);
  const [songCommandInput, setSongCommandInput] = useState('!play About You - The 1975');
  const [songCommandResult, setSongCommandResult] = useState(
    'Mode demo: komentar LIVE belum terhubung.'
  );
  const [songRole, setSongRole] = useState('Viewer belum follow');
  const [songPlaying, setSongPlaying] = useState(false);
  const [audioCurrentTime, setAudioCurrentTime] = useState(0);
  const [audioDuration, setAudioDuration] = useState(0);
  const lastRequestAtRef = useRef<number>(0);
  const audioRef = useRef<HTMLAudioElement | null>(null);

  // Sync HTML5 audio volume & mute with persisted Audio Mixer music channel
  useEffect(() => {
    if (!audioRef.current) return;
    audioRef.current.volume = Math.max(0, Math.min(1, setup.audioMixer.musicVolume / 100));
    audioRef.current.muted = setup.audioMixer.musicMuted;
  }, [setup.audioMixer.musicVolume, setup.audioMixer.musicMuted]);

  function handleSeek(time: number) {
    if (!audioRef.current || !Number.isFinite(time)) return;
    const clamped = Math.max(0, Math.min(audioDuration || 0, time));
    audioRef.current.currentTime = clamped;
    setAudioCurrentTime(clamped);
  }

  function handleMoveQueueItem(index: number, delta: number) {
    setSongQueue((prev) => {
      const target = index + delta;
      if (index < 0 || target < 0 || target >= prev.length) return prev;
      const copy = [...prev];
      const [moved] = copy.splice(index, 1);
      copy.splice(target, 0, moved);
      return copy;
    });
  }

  function handleClearQueue() {
    setSongQueue([]);
    setSongCommandResult(
      setup.language === 'en' ? 'Request queue cleared.' : 'Antrean request dikosongkan.'
    );
  }

  function stopAudio() {
    if (audioRef.current) {
      audioRef.current.pause();
      audioRef.current.currentTime = 0;
    }
    setAudioCurrentTime(0);
    setAudioDuration(0);
    setSongPlaying(false);
  }

  function startTrack(track: SongRequest) {
    if (track.sourceUri.startsWith('ytmusic:')) {
      const query = track.sourceUri.replace('ytmusic:', '').trim();
      const url = `https://music.youtube.com/search?q=${encodeURIComponent(query)}`;
      const a = document.createElement('a');
      a.href = url;
      a.target = '_blank';
      a.rel = 'noopener noreferrer';
      a.click();
      setSongPlaying(false);
      setSongCommandResult(
        'Pencarian dibuka di YouTube Music. Pilih lagu di aplikasi/tab untuk memutarnya.'
      );
      return;
    }
    if (audioRef.current) {
      audioRef.current.src = track.sourceUri;
      audioRef.current
        .play()
        .then(() => {
          setSongPlaying(true);
          setSongCommandResult(`Memutar file lokal penuh: ${track.title}`);
        })
        .catch(() => {
          setSongPlaying(false);
          setSongCommandResult('Gagal memutar preview audio.');
        });
    }
  }

  function playNextSong() {
    setSongQueue((prev) => {
      if (prev.length === 0) {
        stopAudio();
        setSongNowPlaying(null);
        setSongCommandResult('Antrean kosong.');
        return prev;
      }
      const [next, ...rest] = prev;
      if (songNowPlaying) setSongHistory((h) => [...h, songNowPlaying]);
      setSongNowPlaying(next);
      setSongCommandResult(`Dipilih: ${next.title} — ${next.artist}`);
      if (!next.sourceUri.startsWith('ytmusic:')) {
        startTrack(next);
      } else {
        setSongPlaying(false);
      }
      return rest;
    });
  }

  function playPreviousSong() {
    if (songNowPlaying && audioRef.current && audioRef.current.currentTime > 3) {
      audioRef.current.currentTime = 0;
      return;
    }
    if (songHistory.length === 0) {
      setSongCommandResult('Belum ada lagu sebelumnya.');
      return;
    }
    const previous = songHistory[songHistory.length - 1];
    setSongHistory((h) => h.slice(0, -1));
    if (songNowPlaying) setSongQueue((q) => [songNowPlaying, ...q]);
    setSongNowPlaying(previous);
    if (!previous.sourceUri.startsWith('ytmusic:')) startTrack(previous);
  }

  function handlePickLocalFile(file: File) {
    const objectUrl = URL.createObjectURL(file);
    const track: SongRequest = {
      id: crypto.randomUUID(),
      title: file.name,
      artist: 'File lokal',
      requester: 'local',
      sourceUri: objectUrl,
    };
    if (!songNowPlaying) {
      setSongNowPlaying(track);
      startTrack(track);
    } else {
      setSongQueue((q) => [track, ...q]);
      setSongCommandResult('File lokal ditambahkan ke antrean.');
    }
  }

  function handleRunSongCommand() {
    const raw = songCommandInput.trim();
    const command = parseLiveCommand(raw);
    const privileged = songRole !== 'Viewer belum follow';
    const { enabled, maxQueue, cooldown, rejectDuplicates } = setup.songRules;
    const isEn = setup.language === 'en';

    if (!enabled) {
      setSongCommandResult(isEn ? 'Song Requests are disabled.' : 'Song Request sedang nonaktif.');
      return;
    }
    if (!command) {
      setSongCommandResult(
        isEn ? 'Unknown command. Type !help.' : 'Command tidak dikenal. Ketik !help.'
      );
      return;
    }
    switch (command.type) {
      case 'song_request': {
        const allowed = privileged || raw.toLowerCase().startsWith('!play ');
        if (!allowed) {
          setSongCommandResult(
            isEn
              ? 'Non-following viewers can only use !play.'
              : 'Viewer belum follow hanya boleh memakai !play.'
          );
          return;
        }
        if (!privileged && cooldown > 0) {
          const elapsedSec = (Date.now() - lastRequestAtRef.current) / 1000;
          if (lastRequestAtRef.current > 0 && elapsedSec < cooldown) {
            const remaining = Math.ceil(cooldown - elapsedSec);
            setSongCommandResult(
              isEn
                ? `Cooldown active. Try again in ${remaining}s.`
                : `Cooldown aktif. Coba lagi dalam ${remaining} detik.`
            );
            return;
          }
        }
        const totalSize = songQueue.length + (songNowPlaying ? 1 : 0);
        if (totalSize >= maxQueue) {
          setSongCommandResult(isEn ? 'Queue limit reached.' : 'Antrean sudah mencapai batas.');
          return;
        }
        const duplicate =
          rejectDuplicates &&
          ((songNowPlaying &&
            songNowPlaying.title.toLowerCase() === command.query.toLowerCase()) ||
            songQueue.some(
              (item) => item.title.toLowerCase() === command.query.toLowerCase()
            ));
        if (duplicate) {
          setSongCommandResult(
            isEn ? 'That song is already in the queue.' : 'Lagu tersebut sudah ada di antrean.'
          );
          return;
        }
        if (!privileged) {
          lastRequestAtRef.current = Date.now();
        }
        const track: SongRequest = {
          id: crypto.randomUUID(),
          title: command.query,
          artist: 'YouTube Music',
          requester: isEn ? 'local test' : 'uji lokal',
          sourceUri: `ytmusic:${command.query}`,
        };
        if (!songNowPlaying) {
          setSongNowPlaying(track);
          setSongCommandResult(
            isEn
              ? `Active request: ${track.title} (open in YouTube Music)`
              : `Request aktif: ${track.title} (buka di YouTube Music)`
          );
        } else {
          setSongQueue((q) => [...q, track]);
          setSongCommandResult(
            isEn ? 'Request added to demo queue.' : 'Request ditambahkan ke antrean demo.'
          );
        }
        break;
      }
      case 'skip':
        if (privileged) playNextSong();
        else
          setSongCommandResult(
            'Command ini hanya untuk host, moderator, atau viewer yang follow.'
          );
        break;
      case 'pause':
        if (privileged && audioRef.current && !songNowPlaying?.sourceUri.startsWith('ytmusic:')) {
          audioRef.current.pause();
          setSongPlaying(false);
          setSongCommandResult('Pemutaran file lokal dijeda.');
        } else {
          setSongCommandResult(
            'Pause hanya mengontrol audio lokal GEOZEN pada mode demo.'
          );
        }
        break;
      case 'resume':
        if (privileged && audioRef.current && !songNowPlaying?.sourceUri.startsWith('ytmusic:')) {
          void audioRef.current.play();
          setSongPlaying(true);
          setSongCommandResult('Pemutaran file lokal dilanjutkan.');
        } else {
          setSongCommandResult('Tidak ada pemutar audio lokal yang bisa dilanjutkan.');
        }
        break;
      case 'show_queue':
        setSongCommandResult(`Antrean: ${songQueue.length} lagu.`);
        break;
      case 'now_playing':
        setSongCommandResult(
          songNowPlaying
            ? `Sedang dipilih: ${songNowPlaying.title} — ${songNowPlaying.artist}`
            : 'Belum ada lagu aktif.'
        );
        break;
      case 'clear_queue':
        if (privileged) {
          setSongQueue([]);
          setSongCommandResult('Antrean request dikosongkan.');
        } else {
          setSongCommandResult(
            'Command ini hanya untuk host, moderator, atau viewer yang follow.'
          );
        }
        break;
      case 'help':
        setSongCommandResult(
          '!play Judul Lagu · !req Judul Lagu · !skip · !pause · !resume · !queue · !np · !clear'
        );
        break;
    }
  }

  if (!setup.complete) {
    return (
      <>
        <FirstLaunchSetup
          language={setup.language}
          onLanguageChange={(code) => setSetup((prev) => ({ ...prev, language: code }))}
          onTikTokLogin={startTikTokLogin}
          onContinue={() => setSetup((prev) => ({ ...prev, complete: true }))}
        />
        {toast && <ToastBanner message={toast} />}
      </>
    );
  }

  const en = setup.language === 'en';

  return (
    <div className="min-h-screen bg-[#0B0F16] text-white flex flex-col">
      <audio
        ref={audioRef}
        onTimeUpdate={(e) => setAudioCurrentTime(e.currentTarget.currentTime)}
        onLoadedMetadata={(e) => setAudioDuration(e.currentTarget.duration || 0)}
        onDurationChange={(e) => setAudioDuration(e.currentTarget.duration || 0)}
        onEnded={() => playNextSong()}
        onError={() => {
          setSongPlaying(false);
          setSongCommandResult(
            en ? 'Failed to play audio preview.' : 'Gagal memutar preview audio.'
          );
        }}
      />

      {/* Header */}
      {!immersiveEditor && (
        <header className="sticky top-0 z-30 bg-[#0B0F16]/95 backdrop-blur border-b border-white/10">
          <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-6">
            <button
              type="button"
              onClick={() => setActiveTab('Studio')}
              className="flex items-center gap-2.5 shrink-0 whitespace-nowrap"
            >
              <GeozenLogoMark className="w-8 h-8" />
              <span className="text-lg font-extrabold tracking-tight text-white">
                GEOZEN STUDIO
              </span>
            </button>

            <nav className="hidden lg:flex items-center gap-6 text-sm font-medium">
              {NAV_TABS.map((tab) => {
                const active = activeTab === tab;
                return (
                  <button
                    key={tab}
                    type="button"
                    onClick={() => setActiveTab(tab)}
                    className={`py-2 whitespace-nowrap shrink-0 transition-colors border-b-2 ${
                      active
                        ? 'text-[#E0B15A] border-[#E0B15A]'
                        : 'text-[#929DB0] border-transparent hover:text-white'
                    }`}
                  >
                    {getNavLabel(tab, setup.language)}
                  </button>
                );
              })}
            </nav>

            <span className="text-[11px] font-bold tracking-wider text-[#E0B15A] shrink-0 whitespace-nowrap">
              BETA
            </span>
          </div>
        </header>
      )}

      {/* Main Content */}
      <main
        className={`flex-1 w-full max-w-7xl mx-auto px-4 sm:px-6 py-5 ${
          immersiveEditor ? '' : 'pb-24 lg:pb-10'
        }`}
      >
        {!immersiveEditor && activeTab !== 'Editor' && (
          <p className="text-xs text-[#929DB0] mb-4">
            {en ? 'Mobile live streaming studio' : 'Studio siaran langsung seluler'}
          </p>
        )}

        {activeTab === 'Studio' && (
          <HomeDashboard
            outputName={outputPreset.name}
            resolution={`${outputPreset.width} × ${outputPreset.height}`}
            width={outputPreset.width}
            height={outputPreset.height}
            fps={Number(setup.fps) || 30}
            captureReady={captureGranted}
            outputPreview={outputPreset.layers}
            language={setup.language}
            testEvent={homeTestEvent}
            onTestEvent={(evText) => {
              const upper = evText.toUpperCase();
              const parts = evText.split('•');
              const body = parts.slice(1).join('•').trim() || evText;
              const kind: LiveChatMessage['kind'] = upper.startsWith('GIFT')
                ? 'gift'
                : upper.startsWith('FOLLOW')
                  ? 'follow'
                  : upper.startsWith('LIKE')
                    ? 'like'
                    : upper.startsWith('SHARE')
                      ? 'share'
                      : 'comment';
              pushLiveEvent(evText, upper.startsWith('COMMENT') ? 'Viewer' : 'TikTok', body, kind);
            }}
            nowPlaying={songNowPlaying}
            queueCount={songQueue.length}
            musicProgress={audioDuration > 0 ? audioCurrentTime / audioDuration : 0}
            screenStream={screenStream}
            cameraStream={cameraStream}
            micStream={micStream}
            micLevel={micLevel}
            elapsedSeconds={elapsedSeconds}
            chatMessages={chatMessages}
            sessions={sessions}
            onToggleScreenCapture={() => void toggleScreenCapture()}
            onToggleCamera={() => void toggleCamera()}
            onToggleMic={() => void toggleMic()}
            onRecordingChange={(_rec, savedClip) => {
              if (savedClip) sessionRecordedRef.current = true;
            }}
            liveTitle={setup.liveTitle}
            onLiveTitleChange={(val) => setSetup((prev) => ({ ...prev, liveTitle: val }))}
            liveDescription={setup.liveDescription}
            onLiveDescriptionChange={(val) =>
              setSetup((prev) => ({ ...prev, liveDescription: val }))
            }
            liveGame={setup.liveGame}
            onLiveGameChange={(val) => setSetup((prev) => ({ ...prev, liveGame: val }))}
            broadcastStatus={broadcastStatus}
            broadcastMessage={broadcastMessage}
            tiktokConnected={tiktokConnected}
            tiktokDisplayName={tiktokDisplayName}
            floatingMonitorVisible={showFloatingMonitor}
            onToggleFloatingMonitor={() => setShowFloatingMonitor((v) => !v)}
            onGoLive={() => void startLiveFlow()}
            onStopLive={stopLiveFlow}
            onOpenEditor={() => setActiveTab('Editor')}
            onOpenPerformance={() => setActiveTab('Settings')}
            onOpenIntegrations={() => setActiveTab('Stream')}
            onCopyToast={showToast}
          />
        )}

        {activeTab === 'Editor' && (
          <OverlayEditor
            language={setup.language}
            width={activePreset.width}
            height={activePreset.height}
            layers={activePreset.layers}
            selectedId={selectedLayerId}
            testEvent={homeTestEvent}
            nowPlaying={songNowPlaying}
            queueCount={songQueue.length}
            screenStream={screenStream}
            cameraStream={cameraStream}
            musicProgress={audioDuration > 0 ? audioCurrentTime / audioDuration : 0}
            micLevel={micLevel}
            elapsedSeconds={elapsedSeconds}
            chatMessages={chatMessages}
            presets={setup.presets}
            activePresetIndex={setup.activePreset}
            outputPresetIndex={setup.outputPreset}
            onSave={() => saveSetupState(setup)}
            onRestore={handleRestoreSnapshot}
            onImportPresets={(imported) => {
              setSetup((prev) => {
                const maxExisting = Math.max(
                  0,
                  ...prev.presets.flatMap((p) => p.layers.map((l) => l.id))
                );
                let idCursor = Math.max(nextIdRef.current, maxExisting + 1);
                const reindexed = imported.map((p) => ({
                  ...p,
                  layers: p.layers.map((l) => ({ ...l, id: idCursor++ })),
                }));
                nextIdRef.current = idCursor;
                const presets = [...prev.presets, ...reindexed];
                return { ...prev, presets, activePreset: presets.length - 1 };
              });
              setSelectedLayerId(-1);
            }}
            onToast={showToast}
            onSelectPreset={(i) => {
              setSetup((prev) => ({
                ...prev,
                activePreset: i,
                canvasWidth: prev.presets[i].width,
                canvasHeight: prev.presets[i].height,
              }));
              setSelectedLayerId(-1);
            }}
            onSetOutputPreset={(i) => setSetup((prev) => ({ ...prev, outputPreset: i }))}
            onNewPreset={(name) => {
              setSetup((prev) => {
                const nextPreset: OverlayPreset = {
                  name: name.trim() || `Overlay ${prev.presets.length + 1}`,
                  width: 1080,
                  height: 1920,
                  layers: [],
                };
                const presets = [...prev.presets, nextPreset];
                return {
                  ...prev,
                  presets,
                  activePreset: presets.length - 1,
                };
              });
              setSelectedLayerId(-1);
            }}
            onRenamePreset={(i, name) =>
              setSetup((prev) => ({
                ...prev,
                presets: prev.presets.map((p, idx) => (idx === i ? { ...p, name } : p)),
              }))
            }
            onDuplicatePreset={(i) => {
              setSetup((prev) => {
                const source = prev.presets[i];
                if (!source) return prev;
                const copy: OverlayPreset = {
                  name: `${source.name} Copy`,
                  width: source.width,
                  height: source.height,
                  layers: source.layers.map((l) => ({ ...l, id: nextIdRef.current++ })),
                };
                const presets = [...prev.presets, copy];
                return { ...prev, presets, activePreset: presets.length - 1 };
              });
              setSelectedLayerId(-1);
            }}
            onDeletePreset={(i) => {
              setSetup((prev) => {
                if (prev.presets.length <= 1) return prev;
                const presets = prev.presets.filter((_, idx) => idx !== i);
                const activePreset = Math.min(prev.activePreset, presets.length - 1);
                const outputPreset = Math.min(prev.outputPreset, presets.length - 1);
                return { ...prev, presets, activePreset, outputPreset };
              });
              setSelectedLayerId(-1);
            }}
            onResolutionChange={(w, h) => {
              setSetup((prev) => ({
                ...prev,
                canvasWidth: w,
                canvasHeight: h,
                presets: prev.presets.map((p, idx) =>
                  idx === prev.activePreset ? { ...p, width: w, height: h } : p
                ),
              }));
            }}
            onApplyTemplate={(name, elements) => {
              const layers: Layer[] = elements.map((src) => {
                const [type, ...rest] = src.split('|');
                const detail = rest.join('|');
                return createLayer(nextIdRef.current++, type, detail);
              });
              setSetup((prev) => {
                const presets = [...prev.presets, { name, width: 1080, height: 1920, layers }];
                return { ...prev, presets, activePreset: presets.length - 1 };
              });
              setSelectedLayerId(-1);
            }}
            onAddLayer={handleAddLayer}
            onSelectLayer={setSelectedLayerId}
            onUpdateLayer={handleUpdateLayer}
            onToggleLayer={handleToggleLayer}
            onDeleteLayer={handleDeleteLayer}
            onReorderLayer={handleReorderLayer}
            onEditingChange={setImmersiveEditor}
          />
        )}

        {activeTab === 'Stream' && (
          <IntegrationCenter
            language={setup.language}
            integrations={integrations}
            onIntegrationsChange={setIntegrations}
            listenerStatus={listenerStatus}
          />
        )}

        {activeTab === 'Songs' && (
          <SongRequestScreen
            language={setup.language}
            queue={songQueue}
            nowPlaying={songNowPlaying}
            commandInput={songCommandInput}
            onCommandInput={setSongCommandInput}
            commandResult={songCommandResult}
            role={songRole}
            onRole={setSongRole}
            playing={songPlaying}
            onTogglePlaying={() => {
              if (!songNowPlaying) {
                setSongCommandResult(
                  en ? 'No track ready to play yet.' : 'Belum ada lagu yang bisa diputar.'
                );
                return;
              }
              if (songNowPlaying.sourceUri.startsWith('ytmusic:')) {
                startTrack(songNowPlaying);
                return;
              }
              if (audioRef.current) {
                if (audioRef.current.paused) {
                  void audioRef.current.play();
                  setSongPlaying(true);
                } else {
                  audioRef.current.pause();
                  setSongPlaying(false);
                }
              }
            }}
            currentTime={audioCurrentTime}
            duration={audioDuration}
            onSeek={handleSeek}
            volume={setup.audioMixer.musicVolume}
            muted={setup.audioMixer.musicMuted}
            onVolumeChange={(val) =>
              setSetup((prev) => ({
                ...prev,
                audioMixer: { ...prev.audioMixer, musicVolume: val },
              }))
            }
            onToggleMute={() =>
              setSetup((prev) => ({
                ...prev,
                audioMixer: { ...prev.audioMixer, musicMuted: !prev.audioMixer.musicMuted },
              }))
            }
            enabled={setup.songRules.enabled}
            onEnabled={(val) =>
              setSetup((prev) => ({ ...prev, songRules: { ...prev.songRules, enabled: val } }))
            }
            maxQueue={setup.songRules.maxQueue}
            onMaxQueue={(val) =>
              setSetup((prev) => ({ ...prev, songRules: { ...prev.songRules, maxQueue: val } }))
            }
            cooldown={setup.songRules.cooldown}
            onCooldown={(val) =>
              setSetup((prev) => ({ ...prev, songRules: { ...prev.songRules, cooldown: val } }))
            }
            rejectDuplicates={setup.songRules.rejectDuplicates}
            onRejectDuplicates={(val) =>
              setSetup((prev) => ({
                ...prev,
                songRules: { ...prev.songRules, rejectDuplicates: val },
              }))
            }
            onPrevious={playPreviousSong}
            onNext={playNextSong}
            onMoveQueueItem={handleMoveQueueItem}
            onRemoveFromQueue={(id) =>
              setSongQueue((q) => q.filter((item) => item.id !== id))
            }
            onClearQueue={handleClearQueue}
            onPickLocalFile={handlePickLocalFile}
            onRunCommand={handleRunSongCommand}
          />
        )}

        {activeTab === 'Account Management' && (
          <AccountManagement
            language={setup.language}
            tiktokConnected={tiktokConnected}
            tiktokDisplayName={tiktokDisplayName}
            tiktokStatus={tiktokStatus}
            onTikTokLogin={startTikTokLogin}
            onRequestLogout={() => setShowLogoutConfirm(true)}
            streamMode={setup.streamMode}
            onStreamModeChange={(mode) => setSetup((prev) => ({ ...prev, streamMode: mode }))}
            rtmpUrl={setup.rtmpUrl}
            onRtmpUrlChange={(url) =>
              setSetup((prev) => ({ ...prev, rtmpUrl: url, rtmpSaved: false }))
            }
            streamKey={setup.rtmpKey}
            onStreamKeyChange={(key) =>
              setSetup((prev) => ({ ...prev, rtmpKey: key, rtmpSaved: false }))
            }
            rtmpConfigSaved={setup.rtmpSaved}
            onSaveRtmp={() => {
              const trimmedUrl = setup.rtmpUrl.trim();
              const valid =
                trimmedUrl.startsWith('rtmp://') || trimmedUrl.startsWith('rtmps://');
              if (!valid || !setup.rtmpKey.trim()) {
                return {
                  ok: false,
                  message: en
                    ? 'Enter a valid RTMP/RTMPS server and stream key.'
                    : 'Masukkan server RTMP/RTMPS dan stream key yang valid.',
                };
              }
              setSetup((prev) => ({
                ...prev,
                rtmpUrl: trimmedUrl,
                rtmpKey: prev.rtmpKey.trim(),
                rtmpSaved: true,
              }));
              return {
                ok: true,
                message: en
                  ? 'RTMP configuration saved on this device.'
                  : 'Konfigurasi RTMP tersimpan di perangkat.',
              };
            }}
            liveStudioAccess={setup.liveStudioAccess}
            onLiveStudioAccessChange={(val) =>
              setSetup((prev) => ({ ...prev, liveStudioAccess: val }))
            }
            thirdPartyAccess={setup.thirdPartyAccess}
            onThirdPartyAccessChange={(val) =>
              setSetup((prev) => ({ ...prev, thirdPartyAccess: val }))
            }
          />
        )}

        {activeTab === 'Settings' && (
          <SettingsScreen
            language={setup.language}
            onLanguageChange={(code) => setSetup((prev) => ({ ...prev, language: code }))}
            canvasWidth={setup.canvasWidth}
            canvasHeight={setup.canvasHeight}
            onOpenResolutionDialog={() => {
              setResW(String(setup.canvasWidth));
              setResH(String(setup.canvasHeight));
              setResolutionDialog(true);
            }}
            onReviewSetup={() => setSetup((prev) => ({ ...prev, complete: false }))}
            outputResolution={setup.outputResolution}
            onOutputResolutionChange={(v) =>
              setSetup((prev) => ({ ...prev, outputResolution: v }))
            }
            fps={setup.fps}
            onFpsChange={(v) => setSetup((prev) => ({ ...prev, fps: v }))}
            bitrate={setup.bitrate}
            onBitrateChange={(v) => setSetup((prev) => ({ ...prev, bitrate: v }))}
            codec={setup.codec}
            onCodecChange={(v) => setSetup((prev) => ({ ...prev, codec: v }))}
            encoder={setup.encoder}
            onEncoderChange={(v) => setSetup((prev) => ({ ...prev, encoder: v }))}
            audioMixer={setup.audioMixer}
            onAudioMixerChange={(patch) =>
              setSetup((prev) => ({ ...prev, audioMixer: { ...prev.audioMixer, ...patch } }))
            }
          />
        )}
      </main>

      {/* Mobile Bottom Navigation Bar */}
      {!immersiveEditor && (
        <nav className="lg:hidden fixed bottom-0 left-0 right-0 z-30 h-16 bg-[#171E2A] border-t border-white/10 grid grid-cols-6">
          {NAV_TABS.map((tab) => {
            const Icon = getNavIcon(tab);
            const active = activeTab === tab;
            return (
              <button
                key={tab}
                type="button"
                onClick={() => setActiveTab(tab)}
                className={`flex flex-col items-center justify-center gap-1 transition-colors ${
                  active ? 'text-[#E0B15A]' : 'text-[#929DB0]'
                }`}
              >
                <Icon className="w-5 h-5" />
                <span className="text-[10px] font-medium whitespace-nowrap truncate max-w-full px-1">
                  {getNavLabel(tab, setup.language)}
                </span>
              </button>
            );
          })}
        </nav>
      )}

      {/* Draggable Floating LIVE Monitor */}
      <FloatingMonitor
        visible={showFloatingMonitor}
        onHide={() => setShowFloatingMonitor(false)}
        broadcastStatus={broadcastStatus}
        broadcastMessage={broadcastMessage}
        backendUrl={integrations.liveBackendUrl}
        sessionToken={sessionToken}
        testEvent={homeTestEvent}
        onLiveEvent={(eventText, sender, text, kind) => pushLiveEvent(eventText, sender, text, kind)}
        onStatsUpdate={(stats) => {
          if (typeof stats.viewerCount === 'number') {
            sessionPeakViewersRef.current = Math.max(sessionPeakViewersRef.current, stats.viewerCount);
          }
          if (typeof stats.likeTotal === 'number') {
            sessionLikesRef.current = Math.max(sessionLikesRef.current, stats.likeTotal);
          }
        }}
      />

      {/* Default Canvas Resolution Dialog */}
      {resolutionDialog && (
        <div
          className="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4"
          onClick={() => setResolutionDialog(false)}
        >
          <div
            className="bg-[#171E2A] rounded-2xl p-5 w-full max-w-sm space-y-4 border border-white/10"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-white">
                {en ? 'Canvas resolution' : 'Resolusi canvas'}
              </h3>
              <button
                type="button"
                onClick={() => setResolutionDialog(false)}
                className="text-[#929DB0] hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="space-y-3">
              <div>
                <label className="block text-xs text-[#929DB0] mb-1">
                  {en ? 'Width (px)' : 'Lebar (px)'}
                </label>
                <input
                  type="text"
                  inputMode="numeric"
                  value={resW}
                  onChange={(e) => setResW(e.target.value.replace(/\D/g, '').slice(0, 4))}
                  className="w-full px-3.5 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white tabular-nums"
                />
              </div>
              <div>
                <label className="block text-xs text-[#929DB0] mb-1">
                  {en ? 'Height (px)' : 'Tinggi (px)'}
                </label>
                <input
                  type="text"
                  inputMode="numeric"
                  value={resH}
                  onChange={(e) => setResH(e.target.value.replace(/\D/g, '').slice(0, 4))}
                  className="w-full px-3.5 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white tabular-nums"
                />
              </div>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setResolutionDialog(false)}
                className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
              >
                {en ? 'Cancel' : 'Batal'}
              </button>
              <button
                type="button"
                onClick={() => {
                  const nw = Number.parseInt(resW, 10);
                  const nh = Number.parseInt(resH, 10);
                  if (nw >= 1 && nw <= 7680 && nh >= 1 && nh <= 7680) {
                    setSetup((prev) => ({ ...prev, canvasWidth: nw, canvasHeight: nh }));
                    setResolutionDialog(false);
                  }
                }}
                className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
              >
                {en ? 'Apply' : 'Terapkan'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Logout Confirm Modal */}
      {showLogoutConfirm && (
        <div
          className="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4"
          onClick={() => setShowLogoutConfirm(false)}
        >
          <div
            className="bg-[#171E2A] rounded-2xl p-5 w-full max-w-sm space-y-4 border border-white/10"
            onClick={(e) => e.stopPropagation()}
          >
            <h3 className="text-base font-bold text-white">
              {en ? 'Log out TikTok?' : 'Logout TikTok?'}
            </h3>
            <p className="text-xs text-[#929DB0]">
              {en
                ? 'Your GEOZEN account session will be disconnected from this device and the backend.'
                : 'Sesi akun GEOZEN akan diputus dari perangkat dan backend.'}
            </p>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowLogoutConfirm(false)}
                className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
              >
                {en ? 'Cancel' : 'Batal'}
              </button>
              <button
                type="button"
                onClick={() => void logoutTikTok()}
                className="px-4 py-2 rounded-lg bg-[#FF8585] text-[#17130D] text-xs font-bold"
              >
                {en ? 'Log out' : 'Logout'}
              </button>
            </div>
          </div>
        </div>
      )}

      {toast && <ToastBanner message={toast} />}
    </div>
  );
}

function ToastBanner({ message }: { message: string }) {
  return (
    <div className="fixed bottom-20 lg:bottom-6 left-1/2 -translate-x-1/2 z-[60] max-w-md px-4 py-2.5 rounded-xl bg-[#202938] border border-[#E0B15A]/50 text-xs text-white shadow-2xl text-center">
      {message}
    </div>
  );
}
export default App;
