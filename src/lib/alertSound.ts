// Synthesized alert chimes using Web Audio API (no external audio assets required)
let audioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  const Ctx =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!Ctx) return null;
  if (!audioCtx) {
    audioCtx = new Ctx();
  }
  if (audioCtx.state === 'suspended') {
    void audioCtx.resume().catch(() => {});
  }
  return audioCtx;
}

export function playAlertChime(eventType: string, volumePercent = 70): void {
  try {
    const ctx = getAudioContext();
    if (!ctx) return;
    const gainLevel = Math.max(0.02, Math.min(0.45, (volumePercent / 100) * 0.3));
    const upper = eventType.toUpperCase();
    const notes =
      upper.includes('GIFT') || upper.includes('SUBSCRIBE')
        ? [523.25, 659.25, 783.99, 1046.5]
        : upper.includes('FOLLOW') || upper.includes('FAN')
          ? [440, 554.37, 659.25]
          : upper.includes('PK') || upper.includes('GOAL')
            ? [587.33, 739.99, 880]
            : [523.25, 659.25];

    const now = ctx.currentTime;
    notes.forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = upper.includes('GIFT') ? 'triangle' : 'sine';
      osc.frequency.setValueAtTime(freq, now + idx * 0.08);
      gain.gain.setValueAtTime(0.0001, now + idx * 0.08);
      gain.gain.exponentialRampToValueAtTime(gainLevel, now + idx * 0.08 + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.08 + 0.28);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + idx * 0.08);
      osc.stop(now + idx * 0.08 + 0.3);
    });
  } catch {
    // Ignore audio context errors when browser blocks autoplay
  }
}

export function formatDuration(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  const hrs = Math.floor(s / 3600);
  const mins = Math.floor((s % 3600) / 60);
  const secs = s % 60;
  if (hrs > 0) {
    return `${String(hrs).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}
