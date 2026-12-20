import { useEffect, useState } from 'react';
import type { Language, OverlayPreset, SongRequestItem } from '../types/geozen';
import { loadOutputPresetIndex, loadPresets, loadLanguage } from '../utils/storage';
import { OverlayPreviewCanvas } from './OverlayPreviewCanvas';

interface OverlaySyncPayload {
  preset?: OverlayPreset;
  testEvent?: string;
  nowPlaying?: SongRequestItem | null;
  queue?: SongRequestItem[];
  language?: Language;
}

export function OverlaySourceMode() {
  const [preset, setPreset] = useState<OverlayPreset>(() => {
    const presets = loadPresets();
    const idx = Math.max(0, Math.min(presets.length - 1, loadOutputPresetIndex()));
    return presets[idx] || presets[0];
  });
  const [language, setLanguage] = useState<Language>(() => loadLanguage());
  const [testEvent, setTestEvent] = useState<string>('');
  const [nowPlaying, setNowPlaying] = useState<SongRequestItem | null>(null);
  const [queue, setQueue] = useState<SongRequestItem[]>([]);

  useEffect(() => {
    const prevHtmlBg = document.documentElement.style.background;
    const prevBodyBg = document.body.style.background;
    document.documentElement.style.background = 'transparent';
    document.body.style.background = 'transparent';
    return () => {
      document.documentElement.style.background = prevHtmlBg;
      document.body.style.background = prevBodyBg;
    };
  }, []);

  useEffect(() => {
    const reloadFromStorage = () => {
      const presets = loadPresets();
      const idx = Math.max(0, Math.min(presets.length - 1, loadOutputPresetIndex()));
      if (presets[idx]) setPreset(presets[idx]);
      setLanguage(loadLanguage());
    };

    const onStorage = () => reloadFromStorage();
    window.addEventListener('storage', onStorage);

    let channel: BroadcastChannel | null = null;
    if (typeof BroadcastChannel !== 'undefined') {
      channel = new BroadcastChannel('geozen-overlay-sync');
      channel.onmessage = (ev: MessageEvent<OverlaySyncPayload>) => {
        const data = ev.data;
        if (!data) return;
        if (data.preset) setPreset(data.preset);
        if (typeof data.testEvent === 'string') setTestEvent(data.testEvent);
        if ('nowPlaying' in data) setNowPlaying(data.nowPlaying ?? null);
        if (Array.isArray(data.queue)) setQueue(data.queue);
        if (data.language) setLanguage(data.language);
      };
      // Request latest state from open studio tab
      channel.postMessage({ type: 'request-sync' });
    }

    return () => {
      window.removeEventListener('storage', onStorage);
      channel?.close();
    };
  }, []);

  // Exclude Screen Capture & Game Capture layers so Browser Source is purely transparent overlays
  const overlayOnlyLayers = preset.layers.filter(
    (l) => l.type !== 'Screen Capture' && l.type !== 'Game Capture'
  );

  return (
    <div className="fixed inset-0 bg-transparent overflow-hidden flex items-center justify-center">
      <div
        className="relative max-w-full max-h-full"
        style={{
          aspectRatio: `${preset.width} / ${preset.height}`,
          height: preset.height >= preset.width ? '100vh' : undefined,
          width: preset.width > preset.height ? '100vw' : undefined,
        }}
      >
        <OverlayPreviewCanvas
          layers={overlayOnlyLayers}
          width={preset.width}
          height={preset.height}
          language={language}
          testEvent={testEvent}
          nowPlaying={nowPlaying}
          queue={queue}
          maxHeightClass="h-full"
          transparent
        />
      </div>
    </div>
  );
}
