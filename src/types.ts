export type LanguageCode = 'id' | 'en';

export type NavTab =
  | 'Studio'
  | 'Editor'
  | 'Stream'
  | 'Songs'
  | 'Account Management'
  | 'Settings';

export type SourceType =
  | 'Screen Capture'
  | 'Camera'
  | 'Browser Source'
  | 'Image / Logo'
  | 'Text'
  | 'Running Text'
  | 'LIVE Alert'
  | 'Music Widget'
  | 'Goal Bar'
  | 'Stream Timer'
  | 'Live Chat'
  | 'Social Badge'
  | 'QR Code'
  | 'Frame Border'
  | 'Audio Visualizer'
  | 'Background';

export const SOURCE_TYPES: SourceType[] = [
  'Screen Capture',
  'Camera',
  'Browser Source',
  'Image / Logo',
  'Text',
  'Running Text',
  'LIVE Alert',
  'Music Widget',
  'Goal Bar',
  'Stream Timer',
  'Live Chat',
  'Social Badge',
  'QR Code',
  'Frame Border',
  'Audio Visualizer',
  'Background',
];

export const COLOR_PALETTE = [
  '#FFFFFF',
  '#E0B15A',
  '#1DB954',
  '#FF4D6D',
  '#38BDF8',
  '#A78BFA',
  '#F97316',
  '#111827',
  '#000000',
];

export const GEOZEN_QRIS_PAYLOAD =
  '00020101021126570011ID.DANA.WWW011893600915383718666302098371866630303UMI51440014ID.CO.QRIS.WWW0215ID10253766863880303UMI5204594553033605802ID5911Kuli Teyvat6015Kota Bengkulu S6105385136304ECCF';

export const DEFAULT_OAUTH_BASE_URL = 'https://project-geo.raflik446.workers.dev';

export interface Layer {
  id: number;
  type: SourceType | string;
  detail: string;
  x: number;
  y: number;
  width: number;
  height: number;
  scale: number;
  rotation: number;
  opacity: number;
  textSize: number;
  textColor: string;
  textBgEnabled: boolean;
  textBgColor: string;
  scrollSpeed: number;
  scrollDirection: string;
  entranceAnimation: string;
  exitAnimation: string;
  durationSeconds: number;
  eventGift: boolean;
  eventFollow: boolean;
  eventLike: boolean;
  eventShare: boolean;
  eventComment: boolean;
  eventJoin: boolean;
  eventGiftCombo: boolean;
  eventSubscribe: boolean;
  eventQuestion: boolean;
  eventEmote: boolean;
  eventGoal: boolean;
  eventBattle: boolean;
  eventFanClub: boolean;
  cameraFacing: string;
  cameraShape: string;
  browserRefreshSeconds: number;
  captureArea: string;
  captureFitMode: string;
  fontFamily: string;
  textBold: boolean;
  textAlignment: string;
  textOutline: boolean;
  textShadow: boolean;
  marqueeSeparator: string;
  imageFit: string;
  borderColor: string;
  borderWidth: number;
  cornerRadius: number;
  backgroundColor: string;
  gradientEndColor: string;
  alertMessageTemplate: string;
  minimumGiftValue: number;
  alertSoundEnabled: boolean;
  alertSoundVolume: number;
  cameraMirror: boolean;
  cameraFps: number;
  browserRefreshOnActivate: boolean;
  browserStopWhenHidden: boolean;
  musicShowCover: boolean;
  musicShowTitle: boolean;
  musicShowArtist: boolean;
  musicShowRequester: boolean;
  musicShowProgress: boolean;
  musicQueueCount: number;
  musicStyle: string;
  musicAccentColor: string;
  // Goal Bar
  goalLabel: string;
  goalCurrent: number;
  goalTarget: number;
  goalUnit: string;
  goalColor: string;
  // Stream Timer / Clock
  timerMode: 'uptime' | 'countdown' | 'clock';
  timerDurationSeconds: number;
  timerPrefix: string;
  // Live Chat Box
  chatMaxMessages: number;
  chatShowBadges: boolean;
  chatBgOpacity: number;
  // Social Badge
  socialPlatform: 'TikTok' | 'Instagram' | 'YouTube' | 'Discord' | 'Saweria';
  socialHandle: string;
  socialSubtitle: string;
  socialAccentColor: string;
  // QR Code Overlay
  qrPayload: string;
  qrLabel: string;
  qrBgColor: string;
  qrFgColor: string;
  // Frame Border
  frameStyle: 'Neon Gold' | 'Cyber Blue' | 'Gradient Corner' | 'Minimal';
  frameThickness: number;
  frameAnimated: boolean;
  // Audio Visualizer
  visualizerBars: number;
  visualizerColor: string;
  visualizerStyle: 'Bars' | 'Mirror' | 'Pulse';
  visible: boolean;
  locked: boolean;
}

export interface OverlayPreset {
  name: string;
  width: number;
  height: number;
  layers: Layer[];
}

export interface EditorSnapshot {
  width: number;
  height: number;
  layers: Layer[];
}

export interface SongRequest {
  id: string;
  title: string;
  artist: string;
  requester: string;
  sourceUri: string;
}

export interface HookConfig {
  id: number;
  name: string;
  endpoint: string;
  key: string;
}

export interface LiveChatMessage {
  id: string;
  sender: string;
  text: string;
  kind: 'comment' | 'gift' | 'follow' | 'share' | 'like' | 'system';
  timestamp: number;
}

export interface LiveSessionRecord {
  id: string;
  startedAt: number;
  endedAt: number;
  durationSeconds: number;
  presetName: string;
  resolution: string;
  peakViewers: number;
  likes: number;
  gifts: number;
  eventsCount: number;
  recorded: boolean;
  title: string;
}

export interface LiveOutputRuntime {
  screenStream: MediaStream | null;
  cameraStream: MediaStream | null;
  micLevel: number; // 0..1
  musicProgress: number; // 0..1
  elapsedSeconds: number;
  isLive: boolean;
  chatMessages: LiveChatMessage[];
  alertTriggeredAt: number;
  viewerCount: number;
  likeTotal: number;
  giftTotal: number;
}

export type BroadcastStatus = 'offline' | 'connecting' | 'live' | 'stopping' | 'error';

export function createLayer(id: number, type: string, detail = ''): Layer {
  const layer: Layer = {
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
    textBgEnabled: false,
    textBgColor: '#101827',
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
    cameraFacing: 'Front',
    cameraShape: 'Rectangle',
    browserRefreshSeconds: 0,
    captureArea: 'Seluruh layar',
    captureFitMode: 'Fit',
    fontFamily: 'Default',
    textBold: false,
    textAlignment: 'Kiri',
    textOutline: false,
    textShadow: false,
    marqueeSeparator: ' • ',
    imageFit: 'Fit',
    borderColor: '#E0B15A',
    borderWidth: 0,
    cornerRadius: 8,
    backgroundColor: '#101827',
    gradientEndColor: '#26364D',
    alertMessageTemplate: '{username} • {event}',
    minimumGiftValue: 1,
    alertSoundEnabled: true,
    alertSoundVolume: 70,
    cameraMirror: true,
    cameraFps: 30,
    browserRefreshOnActivate: true,
    browserStopWhenHidden: true,
    musicShowCover: true,
    musicShowTitle: true,
    musicShowArtist: true,
    musicShowRequester: true,
    musicShowProgress: true,
    musicQueueCount: 3,
    musicStyle: 'Spotify',
    musicAccentColor: '#1DB954',
    goalLabel: 'Follower Goal',
    goalCurrent: 35,
    goalTarget: 100,
    goalUnit: 'followers',
    goalColor: '#E0B15A',
    timerMode: 'uptime',
    timerDurationSeconds: 1800,
    timerPrefix: 'LIVE',
    chatMaxMessages: 5,
    chatShowBadges: true,
    chatBgOpacity: 0.72,
    socialPlatform: 'TikTok',
    socialHandle: '@geozen.live',
    socialSubtitle: 'Follow untuk info LIVE berikutnya',
    socialAccentColor: '#E0B15A',
    qrPayload: detail || 'https://saweria.co/',
    qrLabel: 'Support / QRIS',
    qrBgColor: '#FFFFFF',
    qrFgColor: '#0B0F16',
    frameStyle: 'Neon Gold',
    frameThickness: 6,
    frameAnimated: true,
    visualizerBars: 16,
    visualizerColor: '#E0B15A',
    visualizerStyle: 'Bars',
    visible: true,
    locked: false,
  };

  if (type === 'Screen Capture' || type === 'Game Capture') {
    layer.x = 0;
    layer.y = 0;
    layer.width = 1;
    layer.height = 1;
  } else if (type === 'Background') {
    layer.x = 0;
    layer.y = 0;
    layer.width = 1;
    layer.height = 1;
  } else if (type === 'Frame Border') {
    layer.x = 0;
    layer.y = 0;
    layer.width = 1;
    layer.height = 1;
    layer.borderWidth = 4;
  } else if (type === 'Camera') {
    layer.x = 0.62;
    layer.y = 0.68;
    layer.width = 0.32;
    layer.height = 0.22;
    layer.cameraShape = 'Rounded';
    layer.borderWidth = 3;
  } else if (type === 'Goal Bar') {
    layer.x = 0.05;
    layer.y = 0.08;
    layer.width = 0.9;
    layer.height = 0.085;
  } else if (type === 'Stream Timer') {
    layer.x = 0.64;
    layer.y = 0.025;
    layer.width = 0.31;
    layer.height = 0.05;
  } else if (type === 'Live Chat') {
    layer.x = 0.04;
    layer.y = 0.56;
    layer.width = 0.56;
    layer.height = 0.24;
  } else if (type === 'Social Badge') {
    layer.x = 0.04;
    layer.y = 0.9;
    layer.width = 0.56;
    layer.height = 0.07;
  } else if (type === 'QR Code') {
    layer.x = 0.7;
    layer.y = 0.19;
    layer.width = 0.25;
    layer.height = 0.16;
  } else if (type === 'Audio Visualizer') {
    layer.x = 0.04;
    layer.y = 0.82;
    layer.width = 0.42;
    layer.height = 0.065;
  } else if (type === 'Running Text') {
    layer.x = 0.04;
    layer.y = 0.025;
    layer.width = 0.58;
    layer.height = 0.045;
  } else if (type === 'LIVE Alert') {
    layer.x = 0.05;
    layer.y = 0.18;
    layer.width = 0.62;
    layer.height = 0.11;
  } else if (type === 'Music Widget') {
    layer.x = 0.04;
    layer.y = 0.82;
    layer.width = 0.62;
    layer.height = 0.1;
  }
  return layer;
}

export function getLayerTitle(layer: Layer): string {
  switch (layer.type) {
    case 'Text':
      return layer.detail.trim() || 'Your text';
    case 'Screen Capture':
    case 'Game Capture':
      return `${layer.type} • Live display capture`;
    case 'Browser Source':
      return layer.detail.trim() ? layer.detail : 'BROWSER • URL belum diatur';
    case 'Camera':
      return `CAMERA • ${layer.cameraFacing} · ${layer.cameraShape}`;
    case 'Image / Logo':
      return layer.detail.trim() ? 'IMAGE • file selected' : 'IMAGE • choose file next';
    case 'LIVE Alert':
      return 'LIVE ALERT • Gift / Follow / Like / Share / Comment / Join / PK';
    case 'Running Text':
      return layer.detail.trim() ? layer.detail : 'GEOZEN • Running Text';
    case 'Music Widget':
      return `MUSIC • ${layer.musicStyle} · Now Playing`;
    case 'Goal Bar':
      return `${layer.goalLabel} • ${layer.goalCurrent}/${layer.goalTarget}`;
    case 'Stream Timer':
      return `TIMER • ${layer.timerMode}`;
    case 'Live Chat':
      return `CHAT • max ${layer.chatMaxMessages} messages`;
    case 'Social Badge':
      return `${layer.socialPlatform} • ${layer.socialHandle}`;
    case 'QR Code':
      return `QR • ${layer.qrLabel}`;
    case 'Frame Border':
      return `FRAME • ${layer.frameStyle}`;
    case 'Audio Visualizer':
      return `VISUALIZER • ${layer.visualizerStyle} (${layer.visualizerBars} bars)`;
    default:
      return 'BACKGROUND';
  }
}

export interface TemplateDefinition {
  name: string;
  description: string;
  elements: string[];
}

export const OVERLAY_TEMPLATES: TemplateDefinition[] = [
  {
    name: 'Full Pro Gaming',
    description: 'Frame neon, screen capture, kamera, goal bar, chat, timer, alert & musik',
    elements: [
      'Screen Capture',
      'Frame Border',
      'Running Text|GEOZEN LIVE • Push Rank Bareng!',
      'Stream Timer',
      'Goal Bar',
      'LIVE Alert',
      'Live Chat',
      'Camera',
      'Music Widget',
      'Social Badge',
    ],
  },
  {
    name: 'Just Chatting Pro',
    description: 'Kamera utama, frame emas, live chat, goal, timer, dan audio visualizer',
    elements: [
      'Background',
      'Frame Border',
      'Camera',
      'Stream Timer',
      'Goal Bar',
      'Live Chat',
      'Audio Visualizer',
      'Social Badge',
      'LIVE Alert',
    ],
  },
  {
    name: 'Donation & QR Focus',
    description: 'Screen capture dengan QR support, goal donasi, alert & social badge',
    elements: [
      'Screen Capture',
      'Goal Bar',
      'QR Code',
      'LIVE Alert|{username} • {event}',
      'Social Badge',
    ],
  },
  {
    name: 'Music Lounge',
    description: 'Latar gradasi, music widget, audio visualizer, chat & timer',
    elements: [
      'Background',
      'Frame Border',
      'Stream Timer',
      'Music Widget',
      'Audio Visualizer',
      'Live Chat',
      'Running Text|!play Judul Lagu untuk request • GEOZEN Music Lounge',
    ],
  },
  {
    name: 'Gaming Minimal',
    description: 'Screen Capture + header running text + LIVE alert',
    elements: ['Screen Capture', 'Running Text|GEOZEN LIVE • {username}', 'LIVE Alert'],
  },
  {
    name: 'Chat Focus',
    description: 'Area layar + live chat box + alert komentar',
    elements: ['Screen Capture', 'Live Chat', 'LIVE Alert|{username}: {comment}'],
  },
  {
    name: 'Streamer Essentials',
    description: 'Header, event alert, dan music widget',
    elements: ['Screen Capture', 'Running Text|GEOZEN • LIVE', 'LIVE Alert', 'Music Widget'],
  },
  {
    name: 'Clean Gameplay',
    description: 'Hanya tampilan game tanpa elemen tambahan',
    elements: ['Screen Capture'],
  },
];
