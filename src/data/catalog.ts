import type { SourceType } from '../types/geozen';

export const SOURCE_TYPES: SourceType[] = [
  'Screen Capture',
  'Browser Source',
  'Image / Logo',
  'Text',
  'Running Text',
  'LIVE Alert',
  'Music Widget',
  'Shape / Panel',
];

export const POPULAR_LIVE_GAMES: string[] = [
  'Mobile Legends: Bang Bang',
  'PUBG Mobile',
  'Free Fire',
  'Free Fire MAX',
  'Honor of Kings',
  'Arena of Valor',
  'Call of Duty: Mobile',
  'Genshin Impact',
  'Honkai: Star Rail',
  'Zenless Zone Zero',
  'Wuthering Waves',
  'Minecraft',
  'Roblox',
  'Valorant',
  'League of Legends',
  'Dota 2',
  'Counter-Strike 2',
  'Apex Legends',
  'Fortnite',
  'PUBG: Battlegrounds',
  'Grand Theft Auto V',
  'Red Dead Redemption 2',
  'The Sims 4',
  'Stumble Guys',
  'Brawl Stars',
  'Clash of Clans',
  'Clash Royale',
  'EA SPORTS FC Mobile',
  'eFootball',
  'Asphalt Legends',
  'Honkai Impact 3rd',
  'Identity V',
  'LifeAfter',
  '原神',
  '逆水寒',
  'Among Us',
  'Terraria',
  'Stardew Valley',
  'Rocket League',
  'Overwatch 2',
  'The Finals',
  'Teamfight Tactics',
  'Marvel Rivals',
  'A Minecraft server',
  'Other / Custom',
];

export const SIMULATED_EVENTS: string[][] = [
  ['GIFT', 'GIFT COMBO', 'FOLLOW'],
  ['LIKE', 'SHARE', 'JOIN'],
  ['SUBSCRIBE', 'QUESTION', 'EMOTE'],
  ['GOAL', 'FAN CLUB', 'PK'],
];

export interface GeozenTemplate {
  name: string;
  description: string;
  elements: string[];
}

export const GEOZEN_TEMPLATES: GeozenTemplate[] = [
  {
    name: 'LIVE Minimal',
    description: 'Screen Capture + running text + LIVE alert',
    elements: ['Screen Capture', 'Running Text|GEOZEN LIVE • {username}', 'LIVE Alert'],
  },
  {
    name: 'Chat Focus',
    description: 'Screen area + comment and question alert',
    elements: ['Screen Capture', 'LIVE Alert|{username}: {comment}'],
  },
  {
    name: 'Gift & Follow',
    description: 'Gift and new follower alert',
    elements: ['Screen Capture', 'LIVE Alert|{username} • {event}'],
  },
  {
    name: 'Music Corner',
    description: 'Now-playing music widget overlay at the bottom',
    elements: ['Screen Capture', 'Music Widget'],
  },
  {
    name: 'Streamer Essentials',
    description: 'Header ticker, event alert, and music widget',
    elements: ['Screen Capture', 'Running Text|GEOZEN • LIVE', 'LIVE Alert', 'Music Widget'],
  },
  {
    name: 'Creator Lower Third',
    description: 'Gradient panel with creator title and LIVE alert',
    elements: ['Screen Capture', 'Shape / Panel', 'Text|GEOZEN CREATOR', 'LIVE Alert'],
  },
  {
    name: 'Screen Only',
    description: 'Clean screen view with no additional overlays',
    elements: ['Screen Capture'],
  },
];

export const MUSIC_STYLES = [
  'Spotify',
  'Minimal',
  'Neon',
  'Compact',
  'Glass',
  'Ticker',
  'Cover Only',
  'Vinyl',
  'Waveform',
] as const;

export const COLOR_PALETTE = [
  '#E0B15A',
  '#FFFFFF',
  '#1DB954',
  '#64B5F6',
  '#B39DDB',
  '#FF6B6B',
  '#4ECDC4',
  '#101827',
  '#1B2635',
  '#334155',
];

export const GEOZEN_QRIS_PAYLOAD =
  '00020101021126570011ID.DANA.WWW011893600915383718666302098371866630303UMI51440014ID.CO.QRIS.WWW0215ID10253766863880303UMI5204594553033605802ID5911Kuli Teyvat6015Kota Bengkulu S6105385136304ECCF';

export function sourceDescription(type: string, lang: 'id' | 'en'): string {
  const en: Record<string, string> = {
    'Screen Capture': 'Full display or window capture using browser Media Capture.',
    'Browser Source': 'HTTPS widget URL (SociaBuzz, StreamElements, custom overlays).',
    'Image / Logo': 'PNG, JPG, GIF logo or frame uploaded from your device.',
    Text: 'Static text label with font, alignment, shadow, and border.',
    'Running Text': 'Scrolling marquee banner with separator and direction.',
    'LIVE Alert': 'Visual alert for gift, follow, like, comment, goal, and PK events.',
    'Music Widget': 'Displays current song request, artist, requester, and queue.',
    'Shape / Panel': 'Solid or gradient container panel with border and radius.',
  };
  const id: Record<string, string> = {
    'Screen Capture': 'Capture layar atau jendela menggunakan izin Media Capture browser.',
    'Browser Source': 'URL widget HTTPS (SociaBuzz, StreamElements, overlay kustom).',
    'Image / Logo': 'Logo atau frame PNG, JPG, GIF dari perangkat.',
    Text: 'Teks statis dengan font, perataan, bayangan, dan border.',
    'Running Text': 'Teks berjalan dengan pemisah, kecepatan, dan arah.',
    'LIVE Alert': 'Alert visual untuk gift, follow, like, komentar, goal, dan PK.',
    'Music Widget': 'Menampilkan lagu aktif, artis, peminta, dan antrean.',
    'Shape / Panel': 'Panel solid atau gradasi dengan border dan radius sudut.',
  };
  return (lang === 'en' ? en : id)[type] || type;
}
