export interface DeviceRuntimeSnapshot {
  availableRamMb: number | null;
  totalRamMb: number | null;
  batteryLevel: number | null;
  batteryCharging: boolean | null;
  hardwareThreads: number | null;
  online: boolean;
  connectionType: string;
  downlinkMbps: number | null;
}

interface NavigatorWithExtras extends Navigator {
  deviceMemory?: number;
  connection?: {
    effectiveType?: string;
    downlink?: number;
  };
  getBattery?: () => Promise<{
    level: number;
    charging: boolean;
  }>;
}

interface PerformanceWithMemory extends Performance {
  memory?: {
    jsHeapSizeLimit: number;
    usedJSHeapSize: number;
    totalJSHeapSize: number;
  };
}

export async function scanDeviceCapabilities(): Promise<string[]> {
  const lines: string[] = [];
  const ua = navigator.userAgent || 'Browser';
  const nav = navigator as NavigatorWithExtras;
  const platform = navigator.platform || 'Web';

  lines.push(`Device / Platform: ${platform}`);
  lines.push(`User Agent: ${ua.slice(0, 72)}${ua.length > 72 ? '…' : ''}`);
  if (typeof nav.hardwareConcurrency === 'number') {
    lines.push(`CPU Logical Cores: ${nav.hardwareConcurrency}`);
  }
  if (typeof nav.deviceMemory === 'number') {
    lines.push(`Device Memory (browser estimate): ~${nav.deviceMemory} GB`);
  }

  // Probe H.264 / H.265 / AAC via MediaRecorder & VideoEncoder
  const supportsH264Mr =
    typeof MediaRecorder !== 'undefined' &&
    (MediaRecorder.isTypeSupported('video/mp4;codecs=avc1.42E01E') ||
      MediaRecorder.isTypeSupported('video/webm;codecs=h264'));
  const supportsH265Mr =
    typeof MediaRecorder !== 'undefined' &&
    (MediaRecorder.isTypeSupported('video/mp4;codecs=hvc1') ||
      MediaRecorder.isTypeSupported('video/webm;codecs=hevc'));
  const supportsAacMr =
    typeof MediaRecorder !== 'undefined' &&
    (MediaRecorder.isTypeSupported('audio/mp4;codecs=mp4a.40.2') ||
      MediaRecorder.isTypeSupported('audio/aac'));

  let webCodecsH264 = false;
  let webCodecsH264_1080 = false;
  let webCodecsHevc = false;

  const VideoEncoderCtor = (window as unknown as {
    VideoEncoder?: {
      isConfigSupported: (cfg: Record<string, unknown>) => Promise<{ supported?: boolean }>;
    };
  }).VideoEncoder;

  if (VideoEncoderCtor?.isConfigSupported) {
    try {
      const r720 = await VideoEncoderCtor.isConfigSupported({
        codec: 'avc1.42001f',
        width: 1280,
        height: 720,
        framerate: 30,
        hardwareAcceleration: 'prefer-hardware',
      });
      webCodecsH264 = Boolean(r720?.supported);
    } catch {
      // ignore
    }
    try {
      const r1080 = await VideoEncoderCtor.isConfigSupported({
        codec: 'avc1.420028',
        width: 1920,
        height: 1080,
        framerate: 30,
        hardwareAcceleration: 'prefer-hardware',
      });
      webCodecsH264_1080 = Boolean(r1080?.supported);
    } catch {
      // ignore
    }
    try {
      const rHevc = await VideoEncoderCtor.isConfigSupported({
        codec: 'hvc1.1.6.L120.B0',
        width: 1280,
        height: 720,
        framerate: 30,
      });
      webCodecsHevc = Boolean(rHevc?.supported);
    } catch {
      // ignore
    }
  }

  const hasH264 = supportsH264Mr || webCodecsH264;
  const hasH265 = supportsH265Mr || webCodecsHevc;

  lines.push(`H.264: ${hasH264 ? 'tersedia' : 'tidak ditemukan'}`);
  if (hasH264) {
    lines.push(
      `  Hardware/vendor encoder: ${webCodecsH264 ? 'ada' : 'tidak terdeteksi'}`
    );
    lines.push(
      `  WebCodecs H.264: 720p30=${webCodecsH264 ? 'yes' : 'no'}, 1080p30=${webCodecsH264_1080 ? 'yes' : 'no'}`
    );
  }
  lines.push(`H.265: ${hasH265 ? 'tersedia' : 'tidak ditemukan'}`);
  if (hasH265) {
    lines.push(`  Hardware/vendor encoder: ${webCodecsHevc ? 'ada' : 'tidak terdeteksi'}`);
  }
  lines.push(`AAC audio encoder: ${supportsAacMr ? 'tersedia' : 'tidak ditemukan'}`);
  lines.push(
    'Catatan: hasil ini memeriksa dukungan codec browser, bukan uji performa atau suhu saat LIVE.'
  );
  return lines;
}

export async function readRuntimeDeviceStatus(): Promise<DeviceRuntimeSnapshot> {
  const nav = navigator as NavigatorWithExtras;
  const perf = performance as PerformanceWithMemory;

  let availableRamMb: number | null = null;
  let totalRamMb: number | null = null;
  if (perf.memory) {
    totalRamMb = Math.round(perf.memory.jsHeapSizeLimit / (1024 * 1024));
    availableRamMb = Math.round(
      (perf.memory.jsHeapSizeLimit - perf.memory.usedJSHeapSize) / (1024 * 1024)
    );
  } else if (typeof nav.deviceMemory === 'number') {
    totalRamMb = nav.deviceMemory * 1024;
  }

  let batteryLevel: number | null = null;
  let batteryCharging: boolean | null = null;
  if (typeof nav.getBattery === 'function') {
    try {
      const bat = await nav.getBattery();
      batteryLevel = Math.round(bat.level * 100);
      batteryCharging = bat.charging;
    } catch {
      // ignore
    }
  }

  return {
    availableRamMb,
    totalRamMb,
    batteryLevel,
    batteryCharging,
    hardwareThreads: typeof nav.hardwareConcurrency === 'number' ? nav.hardwareConcurrency : null,
    online: navigator.onLine,
    connectionType: nav.connection?.effectiveType || '—',
    downlinkMbps: typeof nav.connection?.downlink === 'number' ? nav.connection.downlink : null,
  };
}
