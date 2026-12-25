export function restartDelay(attempt, baseMs = 2_000, maxMs = 30_000) {
  const exponent = Math.max(0, Math.min(20, Number(attempt) - 1));
  return Math.min(maxMs, baseMs * (2 ** exponent));
}
