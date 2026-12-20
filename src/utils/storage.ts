import type {
  AccentName,
  AudioMixerSettings,
  FloatingMonitorSettings,
  Language,
  Layer,
  LiveSessionNotes,
  OutputConfig,
  OverlayPreset,
} from '../types/geozen';

export function createDefaultLayer(id: number, source: string): Layer {
  const pipeIndex = source.indexOf('|');
  const type = pipeIndex === -1 ? source : source.slice(0, pipeIndex);
  const detail = pipeIndex === -1 ? '' : source.slice(pipeIndex + 1);

  const base: Layer = {
    id,
    type,
    detail,
    x: 0.08,
    y: 0.12,
    width: 0.42,
    height: 0.12,
    scale: 1,
    rotation: 0,
    opacity: 1,
    textSize: 18,
    textColor: '#FFFFFF',
    scrollSpeed: 35,
    scrollDirection: 'Kiri ke kanan',
    entranceAnimation: 'Fade',
    exitAnimation: 'Fade',
    durationSeconds: 5,
    eventGift: true,
    eventFollow: true,
    eventLike: false,
    eventShare: false,
    eventComment: false,
    eventJoin: false,
    eventGiftCombo: false,
    eventSubscribe: false,
    eventQuestion: false,
    eventEmote: false,
    eventGoal: false,
    eventBattle: false,
    eventFanClub: false,
    fontFamily: 'Default',
    textBold: false,
    textAlignment: 'Kiri',
    textOutline: false,
    textShadow: false,
    marqueeSeparator: ' • ',
    imageFit: 'Fit',
    webTransparentBackground: true,
    borderColor: '#E0B15A',
    borderWidth: 0,
    cornerRadius: 0,
    backgroundColor: '#101827',
    gradientEndColor: '#26364D',
    alertMessageTemplate: '{username} • {event}',
    minimumGiftValue: 1,
    musicShowCover: true,
    musicShowTitle: true,
    musicShowArtist: true,
    musicShowRequester: true,
    musicShowProgress: false,
    musicQueueCount: 3,
    musicStyle: 'Spotify',
    musicAccentColor: '#1DB954',
    browserReloadToken: 0,
    visible: true,
    locked: false,
  };

  switch (type) {
    case 'Screen Capture':
    case 'Game Capture':
      return { ...base, type: 'Screen Capture', x: 0, y: 0, width: 1, height: 1 };
    case 'Shape / Panel':
      return {
        ...base,
        x: 0.04,
        y: 0.76,
        width: 0.68,
        height: 0.16,
        backgroundColor: '#1B2635',
        gradientEndColor: '#334155',
        imageFit: 'Gradient',
        cornerRadius: 18,
        borderColor: '#E0B15A',
        borderWidth: 1,
      };
    case 'Text':
      return {
        ...base,
        detail: detail || 'GEOZEN LIVE',
        x: 0.08,
        y: 0.79,
        width: 0.58,
        height: 0.1,
        textBold: true,
      };
    case 'Running Text':
      return {
        ...base,
        detail: detail || 'GEOZEN • LIVE STREAMING STUDIO',
        x: 0.05,
        y: 0.04,
        width: 0.9,
        height: 0.06,
        textColor: '#E0B15A',
        textSize: 16,
        textBold: true,
      };
    case 'Music Widget':
      return { ...base, x: 0.04, y: 0.78, width: 0.82, height: 0.18 };
    case 'LIVE Alert':
      return {
        ...base,
        x: 0.06,
        y: 0.14,
        width: 0.76,
        height: 0.13,
        cornerRadius: 12,
        borderWidth: 1,
        backgroundColor: '#101827',
        alertMessageTemplate: detail || '{username} • {event}',
      };
    case 'Image / Logo':
      return { ...base, x: 0.7, y: 0.04, width: 0.24, height: 0.12 };
    default:
      return base;
  }
}

export function createDefaultPresets(): OverlayPreset[] {
  return [
    {
      name: 'Main',
      width: 1080,
      height: 1920,
      layers: [
        createDefaultLayer(1, 'Screen Capture'),
        createDefaultLayer(2, 'Running Text|GEOZEN LIVE • Push rank bareng viewer'),
        createDefaultLayer(3, 'LIVE Alert|{username} • {event}'),
        createDefaultLayer(4, 'Music Widget'),
      ],
    },
    {
      name: 'Landscape 16:9',
      width: 1920,
      height: 1080,
      layers: [
        createDefaultLayer(101, 'Screen Capture'),
        {
          ...createDefaultLayer(102, 'LIVE Alert|{username} • {event}'),
          x: 0.03,
          y: 0.06,
          width: 0.34,
          height: 0.14,
        },
        {
          ...createDefaultLayer(103, 'Music Widget'),
          x: 0.03,
          y: 0.78,
          width: 0.34,
          height: 0.17,
        },
      ],
    },
  ];
}

export const DEFAULT_AUDIO_MIXER: AudioMixerSettings = {
  microphone: 0.8,
  gameAudio: 0.8,
  liveMusic: 0.75,
  localMusic: 0.7,
  echoCancellation: true,
  noiseSuppression: true,
};

export const DEFAULT_FLOATING_MONITOR: FloatingMonitorSettings = {
  bubbleSize: 54,
  bubbleIdleAlpha: 0.38,
  popupEnabled: true,
  popupComments: true,
  popupGifts: true,
  popupFollows: true,
  popupDuration: 4,
  popupWidth: 230,
  popupTextSize: 11,
  popupOpacity: 1,
  popupBackground: 0.94,
  masterWidth: 420,
  masterHeight: 460,
  masterOpacity: 1,
  masterTextSize: 10,
  maxEvents: 18,
};

export const DEFAULT_OUTPUT_CONFIG: OutputConfig = {
  streamMode: 'TikTok account',
  rtmpUrl: '',
  streamKey: '',
  rtmpSaved: false,
  outputResolution: '720p',
  outputOrientation: 'Portrait',
  fps: '30',
  bitrate: '4500',
  codec: 'H.264',
  encoder: 'Auto',
  qualityMode: 'Automatic',
};

export const DEFAULT_SESSION_NOTES: LiveSessionNotes = {
  title: '',
  description: '',
  game: '',
};

const KEYS = {
  presets: 'geozen_presets_v1',
  activePreset: 'geozen_active_preset_v1',
  outputPreset: 'geozen_output_preset_v1',
  language: 'geozen_language_v1',
  darkTheme: 'geozen_dark_theme_v1',
  accent: 'geozen_accent_v1',
  output: 'geozen_output_v1',
  audio: 'geozen_audio_v1',
  monitor: 'geozen_monitor_v1',
  session: 'geozen_session_notes_v1',
};

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

function writeJson(key: string, value: unknown): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Ignore storage quota errors in ephemeral environments
  }
}

export function loadPresets(): OverlayPreset[] {
  const saved = readJson<OverlayPreset[] | null>(KEYS.presets, null);
  if (!Array.isArray(saved) || saved.length === 0) return createDefaultPresets();
  return saved.map((preset) => ({
    name: preset.name || 'Main',
    width: Number(preset.width) > 0 ? Number(preset.width) : 1080,
    height: Number(preset.height) > 0 ? Number(preset.height) : 1920,
    layers: Array.isArray(preset.layers)
      ? preset.layers
          .filter((l) => l && l.type !== 'Camera')
          .map((l, idx) => ({
            ...createDefaultLayer(l.id ?? idx + 1, l.type === 'Game Capture' ? 'Screen Capture' : l.type === 'Background' ? 'Shape / Panel' : l.type || 'Text'),
            ...l,
            type: l.type === 'Game Capture' ? 'Screen Capture' : l.type === 'Background' ? 'Shape / Panel' : l.type,
          }))
      : [],
  }));
}

export function savePresets(presets: OverlayPreset[]): void {
  writeJson(KEYS.presets, presets);
}

export function loadNumber(key: string, fallback: number): number {
  try {
    const raw = localStorage.getItem(key);
    if (raw === null) return fallback;
    const n = Number(raw);
    return Number.isFinite(n) ? n : fallback;
  } catch {
    return fallback;
  }
}

export function loadActivePresetIndex(): number {
  return loadNumber(KEYS.activePreset, 0);
}
export function saveActivePresetIndex(idx: number): void {
  try {
    localStorage.setItem(KEYS.activePreset, String(idx));
  } catch {
    // noop
  }
}
export function loadOutputPresetIndex(): number {
  return loadNumber(KEYS.outputPreset, 0);
}
export function saveOutputPresetIndex(idx: number): void {
  try {
    localStorage.setItem(KEYS.outputPreset, String(idx));
  } catch {
    // noop
  }
}

export function loadLanguage(): Language {
  try {
    const raw = localStorage.getItem(KEYS.language);
    return raw === 'en' ? 'en' : 'id';
  } catch {
    return 'id';
  }
}
export function saveLanguage(lang: Language): void {
  try {
    localStorage.setItem(KEYS.language, lang);
  } catch {
    // noop
  }
}

export function loadDarkTheme(): boolean {
  try {
    const raw = localStorage.getItem(KEYS.darkTheme);
    return raw === null ? true : raw === 'true';
  } catch {
    return true;
  }
}
export function saveDarkTheme(dark: boolean): void {
  try {
    localStorage.setItem(KEYS.darkTheme, String(dark));
  } catch {
    // noop
  }
}

export function loadAccent(): AccentName {
  try {
    const raw = localStorage.getItem(KEYS.accent);
    if (raw === 'Blue' || raw === 'Violet' || raw === 'Emerald' || raw === 'Amber') return raw;
    return 'Amber';
  } catch {
    return 'Amber';
  }
}
export function saveAccent(accent: AccentName): void {
  try {
    localStorage.setItem(KEYS.accent, accent);
  } catch {
    // noop
  }
}

export function loadOutputConfig(): OutputConfig {
  return { ...DEFAULT_OUTPUT_CONFIG, ...readJson<Partial<OutputConfig>>(KEYS.output, {}) };
}
export function saveOutputConfig(config: OutputConfig): void {
  writeJson(KEYS.output, config);
}

export function loadAudioMixer(): AudioMixerSettings {
  return { ...DEFAULT_AUDIO_MIXER, ...readJson<Partial<AudioMixerSettings>>(KEYS.audio, {}) };
}
export function saveAudioMixer(audio: AudioMixerSettings): void {
  writeJson(KEYS.audio, audio);
}

export function loadFloatingMonitor(): FloatingMonitorSettings {
  return {
    ...DEFAULT_FLOATING_MONITOR,
    ...readJson<Partial<FloatingMonitorSettings>>(KEYS.monitor, {}),
  };
}
export function saveFloatingMonitor(settings: FloatingMonitorSettings): void {
  writeJson(KEYS.monitor, settings);
}

export function loadSessionNotes(): LiveSessionNotes {
  return { ...DEFAULT_SESSION_NOTES, ...readJson<Partial<LiveSessionNotes>>(KEYS.session, {}) };
}
export function saveSessionNotes(notes: LiveSessionNotes): void {
  writeJson(KEYS.session, notes);
}

export function clearAllGeozenData(): void {
  Object.values(KEYS).forEach((k) => {
    try {
      localStorage.removeItem(k);
    } catch {
      // noop
    }
  });
}
