import type { AppTab } from '../types/geozen';

export function resolveAppTab(requestedTab: string | null | undefined): AppTab | null {
  switch (requestedTab) {
    case 'Stream':
    case 'Output':
      return 'Output';
    case 'Studio':
    case 'Editor':
    case 'Songs':
    case 'Account Management':
    case 'Settings':
      return requestedTab;
    default:
      return null;
  }
}

export function isValidRtmpServerUrl(value: string): boolean {
  const trimmed = value.trim();
  if (!trimmed) return false;
  try {
    const parsed = new URL(trimmed);
    const scheme = parsed.protocol.replace(':', '').toLowerCase();
    if (scheme !== 'rtmp' && scheme !== 'rtmps') return false;
    if (!parsed.hostname) return false;
    if (parsed.username || parsed.password) return false;
    if (parsed.hash) return false;
    if (parsed.port) {
      const portNum = Number(parsed.port);
      if (!Number.isInteger(portNum) || portNum < 1 || portNum > 65535) return false;
    }
    return true;
  } catch {
    return false;
  }
}

export function isValidHttpsSourceUrl(value: string): boolean {
  const trimmed = value.trim();
  if (!trimmed) return false;
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' && Boolean(parsed.hostname) && !parsed.username && !parsed.password;
  } catch {
    return false;
  }
}

export function buildEulerWebSocketUrl(jwt: string, username: string): string {
  if (!jwt.trim()) throw new Error('Euler JWT must not be blank');
  if (!username.trim()) throw new Error('TikTok username must not be blank');
  const url = new URL('wss://ws.eulerstream.com');
  url.searchParams.set('jwtKey', jwt);
  url.searchParams.set('uniqueId', username);
  url.searchParams.set('schemaVersion', 'v1');
  url.searchParams.set('features.bundleEvents', 'true');
  url.searchParams.set('features.normalizeUniqueId', 'true');
  url.searchParams.set('features.syntheticPresence', 'true');
  return url.toString();
}
