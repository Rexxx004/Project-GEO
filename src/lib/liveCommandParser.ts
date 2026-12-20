export type LiveChatCommand =
  | { type: 'song_request'; query: string }
  | { type: 'skip' }
  | { type: 'pause' }
  | { type: 'resume' }
  | { type: 'show_queue' }
  | { type: 'now_playing' }
  | { type: 'clear_queue' }
  | { type: 'help' };

const MAX_REQUEST_LENGTH = 160;

/**
 * Port of LiveCommandParser.kt.
 * Supported commands: !req/!request/!song/!play <song>, !skip/!next,
 * !pause, !resume, !play (resume), !queue, !np, !clear, and !help.
 */
export function parseLiveCommand(message: string, prefix = '!'): LiveChatCommand | null {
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
      return query ? { type: 'song_request', query } : null;
    }
    case 'skip':
    case 'next':
      return argument === '' ? { type: 'skip' } : null;
    case 'play': {
      if (argument === '') return { type: 'resume' };
      const query = argument.slice(0, MAX_REQUEST_LENGTH).trim();
      return query ? { type: 'song_request', query } : null;
    }
    case 'pause':
      return argument === '' ? { type: 'pause' } : null;
    case 'resume':
      return argument === '' ? { type: 'resume' } : null;
    case 'queue':
      return argument === '' ? { type: 'show_queue' } : null;
    case 'np':
      return argument === '' ? { type: 'now_playing' } : null;
    case 'clear':
      return argument === '' ? { type: 'clear_queue' } : null;
    case 'help':
      return argument === '' ? { type: 'help' } : null;
    default:
      return null;
  }
}
