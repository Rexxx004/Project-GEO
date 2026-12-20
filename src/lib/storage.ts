import { Layer, LiveSessionRecord, OverlayPreset, HookConfig, createLayer } from '../types';

const SETUP_KEY = 'geozen_setup';
const INTEGRATIONS_KEY = 'geozen_integrations';
const AUTH_KEY = 'geozen_tiktok_auth';
const SESSIONS_KEY = 'geozen_live_sessions';

export function readStorage<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export function writeStorage<T>(key: string, value: T): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Ignore storage quota errors
  }
}

export type LiveAccessStatus = 'not_started' | 'submitted' | 'approved_reported';

export interface AudioMixerState {
  micVolume: number;
  gameVolume: number;
  musicVolume: number;
  micMuted: boolean;
  gameMuted: boolean;
  musicMuted: boolean;
  noiseReduction: string;
  noiseGate: string;
  compressor: string;
  micAmplifier: string;
}

export interface SongRulesState {
  enabled: boolean;
  maxQueue: number;
  cooldown: number;
  rejectDuplicates: boolean;
}

export interface SetupState {
  complete: boolean;
  language: 'id' | 'en';
  streamMode: 'TikTok account' | 'Custom RTMP (fallback)';
  rtmpUrl: string;
  rtmpKey: string;
  rtmpSaved: boolean;
  liveTitle: string;
  liveDescription: string;
  liveGame: string;
  activePreset: number;
  outputPreset: number;
  canvasWidth: number;
  canvasHeight: number;
  presets: OverlayPreset[];
  outputResolution: '480p' | '720p' | '1080p';
  fps: '30' | '60';
  bitrate: string;
  codec: 'H.264' | 'H.265';
  encoder: 'Auto' | 'Hardware' | 'Software';
  liveStudioAccess: LiveAccessStatus;
  thirdPartyAccess: LiveAccessStatus;
  audioMixer: AudioMixerState;
  songRules: SongRulesState;
}

export const DEFAULT_AUDIO_MIXER: AudioMixerState = {
  micVolume: 80,
  gameVolume: 80,
  musicVolume: 45,
  micMuted: false,
  gameMuted: false,
  musicMuted: false,
  noiseReduction: 'Medium',
  noiseGate: 'Off',
  compressor: 'Off',
  micAmplifier: 'Off',
};

export const DEFAULT_SONG_RULES: SongRulesState = {
  enabled: true,
  maxQueue: 10,
  cooldown: 30,
  rejectDuplicates: true,
};

export function getDefaultSetupState(): SetupState {
  return {
    complete: false,
    language: 'id',
    streamMode: 'TikTok account',
    rtmpUrl: '',
    rtmpKey: '',
    rtmpSaved: false,
    liveTitle: '',
    liveDescription: '',
    liveGame: '',
    activePreset: 0,
    outputPreset: 0,
    canvasWidth: 1080,
    canvasHeight: 1920,
    presets: [
      {
        name: 'Main',
        width: 1080,
        height: 1920,
        layers: [
          createLayer(1, 'Screen Capture'),
          createLayer(2, 'Frame Border'),
          createLayer(3, 'Stream Timer'),
          createLayer(4, 'Goal Bar'),
          createLayer(5, 'Running Text', 'GEOZEN LIVE • Selamat datang di stream!'),
          createLayer(6, 'Live Chat'),
          createLayer(7, 'Music Widget'),
        ],
      },
    ],
    outputResolution: '720p',
    fps: '30',
    bitrate: '4500',
    codec: 'H.264',
    encoder: 'Auto',
    liveStudioAccess: 'not_started',
    thirdPartyAccess: 'not_started',
    audioMixer: { ...DEFAULT_AUDIO_MIXER },
    songRules: { ...DEFAULT_SONG_RULES },
  };
}

export function normalizeLayer(raw: Partial<Layer>, fallbackId: number): Layer {
  const base = createLayer(typeof raw.id === 'number' ? raw.id : fallbackId, raw.type || 'Text');
  const merged: Layer = { ...base, ...raw };
  if (merged.alertMessageTemplate === '{username} mengirim {gift}') {
    merged.alertMessageTemplate = '{username} • {event}';
  }
  if (!Number.isFinite(merged.x)) merged.x = base.x;
  if (!Number.isFinite(merged.y)) merged.y = base.y;
  if (!Number.isFinite(merged.width) || merged.width <= 0) merged.width = base.width;
  if (!Number.isFinite(merged.height) || merged.height <= 0) merged.height = base.height;
  if (!Number.isFinite(merged.opacity)) merged.opacity = 1;
  if (!Number.isFinite(merged.scale) || merged.scale <= 0) merged.scale = 1;
  if (!Number.isFinite(merged.rotation)) merged.rotation = 0;
  return merged;
}

export function loadSetupState(): SetupState {
  const defaults = getDefaultSetupState();
  const saved = readStorage<Partial<SetupState>>(SETUP_KEY, {});
  const presets: OverlayPreset[] =
    Array.isArray(saved.presets) && saved.presets.length > 0
      ? saved.presets.map((p) => ({
          name: typeof p.name === 'string' && p.name.trim() ? p.name : 'Main',
          width: typeof p.width === 'number' && p.width > 0 ? p.width : 1080,
          height: typeof p.height === 'number' && p.height > 0 ? p.height : 1920,
          layers: Array.isArray(p.layers) ? p.layers.map((l, idx) => normalizeLayer(l, idx + 1)) : [],
        }))
      : defaults.presets;

  const activePreset = Math.max(0, Math.min(presets.length - 1, saved.activePreset ?? 0));
  const outputPreset = Math.max(0, Math.min(presets.length - 1, saved.outputPreset ?? 0));

  return {
    ...defaults,
    ...saved,
    presets,
    activePreset,
    outputPreset,
    audioMixer: { ...DEFAULT_AUDIO_MIXER, ...(saved.audioMixer || {}) },
    songRules: { ...DEFAULT_SONG_RULES, ...(saved.songRules || {}) },
  };
}

export function saveSetupState(state: SetupState): void {
  writeStorage(SETUP_KEY, state);
}

export function loadLiveSessions(): LiveSessionRecord[] {
  const list = readStorage<LiveSessionRecord[]>(SESSIONS_KEY, []);
  return Array.isArray(list) ? list.slice(0, 12) : [];
}

export function saveLiveSessions(sessions: LiveSessionRecord[]): void {
  writeStorage(SESSIONS_KEY, sessions.slice(0, 12));
}

export interface ProviderConfig {
  auto: boolean;
  endpoint: string;
  key: string;
  saved: boolean;
  selectedEvents: string[];
}

export interface IntegrationsState {
  liveBackendUrl: string;
  eulerWorkerUrl: string;
  tiktokListenerUsername: string;
  listenerEnabled: boolean;
  providers: Record<string, ProviderConfig>;
  customHooks: HookConfig[];
}

export function loadIntegrationsState(): IntegrationsState {
  const saved = readStorage<Partial<IntegrationsState>>(INTEGRATIONS_KEY, {});
  return {
    liveBackendUrl: saved.liveBackendUrl || '',
    eulerWorkerUrl: saved.eulerWorkerUrl || 'https://project-geo.raflik446.workers.dev',
    tiktokListenerUsername: saved.tiktokListenerUsername || '',
    listenerEnabled: Boolean(saved.listenerEnabled),
    providers: saved.providers || {},
    customHooks:
      Array.isArray(saved.customHooks) && saved.customHooks.length > 0
        ? saved.customHooks
        : [{ id: 1, name: 'Webhook 1', endpoint: '', key: '' }],
  };
}

export function saveIntegrationsState(state: IntegrationsState): void {
  writeStorage(INTEGRATIONS_KEY, state);
}

export interface TikTokAuthState {
  sessionToken: string;
  displayName: string;
}

export function loadTikTokAuth(): TikTokAuthState {
  return readStorage<TikTokAuthState>(AUTH_KEY, { sessionToken: '', displayName: '' });
}

export function saveTikTokAuth(auth: TikTokAuthState): void {
  writeStorage(AUTH_KEY, auth);
}

export function clearTikTokAuth(): void {
  try {
    localStorage.removeItem(AUTH_KEY);
  } catch {
    // Ignore
  }
}
