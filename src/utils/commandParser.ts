import type { LiveChatCommand } from '../types/geozen';

const MAX_REQUEST_LENGTH = 160;

/**
 * Converts viewer chat text into GEOZEN control commands.
 * Supported: !req/!request/!song/!play <song>, !skip/!next,
 * !pause, !resume, !play (resume), !queue, !np, !clear, !help.
 */
export function parseLiveChatCommand(message: string, prefix = '!'): LiveChatCommand | null {
  const cleanPrefix = prefix.trim();
  if (!cleanPrefix) return null;
  const text = message.trim();
  if (!text.startsWith(cleanPrefix)) return null;

  const commandLine = text.slice(cleanPrefix.length).trim();
  if (!commandLine) return null;

  const spaceIdx = commandLine.indexOf(' ');
  const command = (spaceIdx === -1 ? commandLine : commandLine.slice(0, spaceIdx)).toLowerCase();
  const argument = spaceIdx === -1 ? '' : commandLine.slice(spaceIdx + 1).trim();

  switch (command) {
    case 'req':
    case 'request':
    case 'song': {
      const query = argument.slice(0, MAX_REQUEST_LENGTH).trim();
      return query ? { kind: 'SongRequest', query } : null;
    }
    case 'skip':
    case 'next':
      return argument === '' ? { kind: 'Skip' } : null;
    case 'play': {
      if (argument === '') return { kind: 'Resume' };
      const query = argument.slice(0, MAX_REQUEST_LENGTH).trim();
      return query ? { kind: 'SongRequest', query } : null;
    }
    case 'pause':
      return argument === '' ? { kind: 'Pause' } : null;
    case 'resume':
      return argument === '' ? { kind: 'Resume' } : null;
    case 'queue':
      return argument === '' ? { kind: 'ShowQueue' } : null;
    case 'np':
      return argument === '' ? { kind: 'NowPlaying' } : null;
    case 'clear':
      return argument === '' ? { kind: 'ClearQueue' } : null;
    case 'help':
      return argument === '' ? { kind: 'Help' } : null;
    default:
      return null;
  }
}
