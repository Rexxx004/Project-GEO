export type AppTab =
  | 'Studio'
  | 'Editor'
  | 'Output'
  | 'Songs'
  | 'Account Management'
  | 'Settings';

export type Language = 'id' | 'en';
export type AccentName = 'Amber' | 'Blue' | 'Violet' | 'Emerald';
export type BroadcastStatus = 'offline' | 'connecting' | 'live' | 'stopping' | 'error' | 'permission_required';
export type OutputOrientation = 'Portrait' | 'Landscape' | 'Follow preset';
export type OutputResolution = '480p' | '720p' | '1080p';
export type OutputFps = '30' | '60';
export type OutputCodec = 'H.264' | 'H.265';
export type OutputEncoder = 'Auto' | 'Hardware' | 'Software';
export type QualityMode = 'Automatic' | 'Light' | 'Heavy' | 'Custom';
export type StreamMode = 'TikTok account' | 'Custom RTMP (fallback)';

export type SourceType =
  | 'Screen Capture'
  | 'Browser Source'
  | 'Image / Logo'
  | 'Text'
  | 'Running Text'
  | 'LIVE Alert'
  | 'Music Widget'
  | 'Shape / Panel';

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
  fontFamily: string;
  textBold: boolean;
  textAlignment: string;
  textOutline: boolean;
  textShadow: boolean;
  marqueeSeparator: string;
  imageFit: string;
  webTransparentBackground: boolean;
  borderColor: string;
  borderWidth: number;
  cornerRadius: number;
  backgroundColor: string;
  gradientEndColor: string;
  alertMessageTemplate: string;
  minimumGiftValue: number;
  musicShowCover: boolean;
  musicShowTitle: boolean;
  musicShowArtist: boolean;
  musicShowRequester: boolean;
  musicShowProgress: boolean;
  musicQueueCount: number;
  musicStyle: string;
  musicAccentColor: string;
  browserReloadToken: number;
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

export type SongRole =
  | 'Host'
  | 'Moderator'
  | 'Viewer sudah follow'
  | 'Viewer belum follow';

export interface SongRequestItem {
  id: string;
  title: string;
  artist: string;
  requester: string;
  sourceUri: string;
  trackId: string;
  source: 'audius' | 'local' | 'demo';
  durationSeconds?: number;
  artworkUrl?: string;
}

export type LiveChatCommand =
  | { kind: 'SongRequest'; query: string }
  | { kind: 'Skip' }
  | { kind: 'Pause' }
  | { kind: 'Resume' }
  | { kind: 'ShowQueue' }
  | { kind: 'NowPlaying' }
  | { kind: 'ClearQueue' }
  | { kind: 'Help' };

export interface AudioMixerSettings {
  microphone: number;
  gameAudio: number;
  liveMusic: number;
  localMusic: number;
  echoCancellation: boolean;
  noiseSuppression: boolean;
}

export interface FloatingMonitorSettings {
  bubbleSize: number;
  bubbleIdleAlpha: number;
  popupEnabled: boolean;
  popupComments: boolean;
  popupGifts: boolean;
  popupFollows: boolean;
  popupDuration: number;
  popupWidth: number;
  popupTextSize: number;
  popupOpacity: number;
  popupBackground: number;
  masterWidth: number;
  masterHeight: number;
  masterOpacity: number;
  masterTextSize: number;
  maxEvents: number;
}

export interface NetworkRecommendation {
  resolution: OutputResolution;
  fps: OutputFps;
  bitrate: string;
}

export interface OutputConfig {
  streamMode: StreamMode;
  rtmpUrl: string;
  streamKey: string;
  rtmpSaved: boolean;
  outputResolution: OutputResolution;
  outputOrientation: OutputOrientation;
  fps: OutputFps;
  bitrate: string;
  codec: OutputCodec;
  encoder: OutputEncoder;
  qualityMode: QualityMode;
}

export interface LiveSessionNotes {
  title: string;
  description: string;
  game: string;
}

export interface LiveEventEntry {
  id: string;
  type: 'comment' | 'gift' | 'follow' | 'like' | 'share' | 'join' | 'system' | 'other';
  label: string;
  user: string;
  message: string;
  timestamp: number;
}
