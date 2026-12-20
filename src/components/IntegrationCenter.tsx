import React, { useEffect, useState } from 'react';
import {
  ChevronDown,
  ChevronUp,
  Eye,
  EyeOff,
  Plus,
  Trash2,
} from 'lucide-react';
import { HookConfig, LanguageCode } from '../types';
import {
  IntegrationsState,
  ProviderConfig,
  saveIntegrationsState,
} from '../lib/storage';

interface IntegrationCenterProps {
  language: LanguageCode;
  integrations: IntegrationsState;
  onIntegrationsChange: (next: IntegrationsState) => void;
  listenerStatus?: string;
}

const PROVIDERS = [
  {
    name: 'TikTok LIVE Events',
    subtitleId: 'Gift, follow, like, share, komentar',
    subtitleEn: 'Gift, follow, like, share, comment',
    events: ['Gift / Coins', 'Follow', 'Like', 'Share', 'Comment'],
    noteId: 'Akses LIVE Events resmi belum dikonfigurasi.',
    noteEn: 'Official LIVE Events access is not configured yet.',
    credentialFields: false,
  },
  {
    name: 'Saweria',
    subtitleId: 'Alert donasi dan pembayaran',
    subtitleEn: 'Donation and payment alerts',
    events: ['Donation', 'Donation message'],
    noteId: 'Perlu URL webhook dan kredensial sesuai dokumentasi Saweria.',
    noteEn: 'A webhook URL and credentials are required according to Saweria documentation.',
    credentialFields: true,
  },
  {
    name: 'Socialbus',
    subtitleId: 'Alert dan event layanan',
    subtitleEn: 'Service alerts and events',
    events: ['Support / Donation', 'Milestone'],
    noteId: 'Perlu URL webhook dan kredensial sesuai dokumentasi Socialbus.',
    noteEn: 'A webhook URL and credentials are required according to Socialbus documentation.',
    credentialFields: true,
  },
  {
    name: 'Tako',
    subtitleId: 'Alert donasi dan event',
    subtitleEn: 'Donation and event alerts',
    events: ['Donation', 'Membership / Event'],
    noteId: 'Perlu URL webhook dan kredensial sesuai dokumentasi Tako.',
    noteEn: 'A webhook URL and credentials are required according to Tako documentation.',
    credentialFields: true,
  },
];

function isValidHttpsUrl(raw: string): boolean {
  try {
    const parsed = new URL(raw.trim());
    return parsed.protocol === 'https:' && Boolean(parsed.hostname) && !parsed.username && !parsed.password;
  } catch {
    return false;
  }
}

export function IntegrationCenter({
  language,
  integrations,
  onIntegrationsChange,
  listenerStatus = '',
}: IntegrationCenterProps) {
  const en = language === 'en';
  const [backendInput, setBackendInput] = useState(integrations.liveBackendUrl);
  const [backendStatus, setBackendStatus] = useState('');
  const [eulerUrlInput, setEulerUrlInput] = useState(integrations.eulerWorkerUrl);
  const [eulerUserInput, setEulerUserInput] = useState(integrations.tiktokListenerUsername);
  const [eulerStatus, setEulerStatus] = useState('');
  const [testingEuler, setTestingEuler] = useState(false);
  const [hookStatuses, setHookStatuses] = useState<Record<number, string>>({});
  const [testingId, setTestingId] = useState<number | null>(null);

  useEffect(() => {
    saveIntegrationsState(integrations);
  }, [integrations]);

  function saveBackendUrl() {
    const normalized = backendInput.trim().replace(/\/+$/, '');
    if (isValidHttpsUrl(normalized)) {
      onIntegrationsChange({ ...integrations, liveBackendUrl: normalized });
      setBackendStatus(
        en
          ? 'Backend URL saved. Reopen the floating monitor to connect.'
          : 'URL backend tersimpan. Buka ulang Floating Monitor untuk menyambungkan.'
      );
    } else {
      setBackendStatus(en ? 'Enter a valid HTTPS URL.' : 'Masukkan URL HTTPS yang valid.');
    }
  }

  function saveEulerConfig() {
    const normalized = eulerUrlInput.trim().replace(/\/+$/, '');
    if (!isValidHttpsUrl(normalized)) {
      setEulerStatus(en ? 'Enter a valid HTTPS Worker URL.' : 'Masukkan URL HTTPS Worker yang valid.');
      return;
    }
    const cleanUser = eulerUserInput.replace(/^@/, '').trim();
    onIntegrationsChange({
      ...integrations,
      eulerWorkerUrl: normalized,
      tiktokListenerUsername: cleanUser,
    });
    setEulerStatus(
      en
        ? 'Cloudflare / Euler Stream listener settings saved.'
        : 'Pengaturan listener Cloudflare / Euler Stream tersimpan.'
    );
  }

  async function testEulerConnection() {
    const normalized = eulerUrlInput.trim().replace(/\/+$/, '');
    if (!isValidHttpsUrl(normalized)) {
      setEulerStatus(en ? 'Enter a valid HTTPS Worker URL first.' : 'Masukkan URL HTTPS Worker yang valid dulu.');
      return;
    }
    const cleanUser = eulerUserInput.replace(/^@/, '').trim();
    setTestingEuler(true);
    setEulerStatus(en ? 'Checking Cloudflare Worker...' : 'Memeriksa Cloudflare Worker...');
    try {
      const healthRes = await fetch(`${normalized}/health`, { method: 'GET' });
      if (!healthRes.ok) {
        setEulerStatus(
          en
            ? `Worker responded HTTP ${healthRes.status}.`
            : `Worker merespons HTTP ${healthRes.status}.`
        );
        return;
      }
      const health = (await healthRes.json().catch(() => ({}))) as {
        eulerConfigured?: boolean;
        relayConfigured?: boolean;
        dbConfigured?: boolean;
      };
      if (!cleanUser) {
        const flags =
          typeof health.eulerConfigured === 'boolean'
            ? en
              ? ` EULER_API_KEY: ${health.eulerConfigured ? 'OK' : 'missing'}, RELAY_INGEST_SECRET: ${health.relayConfigured ? 'OK' : 'missing'}, DB: ${health.dbConfigured ? 'OK' : 'missing'}.`
              : ` EULER_API_KEY: ${health.eulerConfigured ? 'OK' : 'belum ada'}, RELAY_INGEST_SECRET: ${health.relayConfigured ? 'OK' : 'belum ada'}, DB: ${health.dbConfigured ? 'OK' : 'belum ada'}.`
            : '';
        setEulerStatus(
          (en
            ? 'Worker online (/health OK).'
            : 'Worker online (/health OK).') +
            flags +
            (en
              ? ' Enter a TikTok @username to test live status.'
              : ' Isi @username TikTok untuk cek status LIVE.')
        );
        return;
      }
      const statusRes = await fetch(
        `${normalized}/v1/live/status?uniqueId=${encodeURIComponent(cleanUser)}`
      );
      if (statusRes.status === 404) {
        setEulerStatus(
          en
            ? 'Worker is online, but route /v1/live/status is not deployed yet on project-geo. Deploy the updated backend/cloudflare-worker/src/index.js.'
            : 'Worker online, tetapi route /v1/live/status belum dideploy di project-geo. Redeploy backend/cloudflare-worker/src/index.js terbaru.'
        );
        return;
      }
      const data = (await statusRes.json().catch(() => ({}))) as {
        ok?: boolean;
        configured?: boolean;
        message?: string;
      };
      if (data.configured === false) {
        setEulerStatus(
          en
            ? 'Worker online. Set EULER_API_KEY secret in Cloudflare Worker to check room status.'
            : 'Worker online. Pasang secret EULER_API_KEY di Cloudflare Worker untuk cek status room.'
        );
      } else if (statusRes.ok && data.ok) {
        setEulerStatus(
          en
            ? `Euler Stream connected for @${cleanUser}.`
            : `Euler Stream terhubung untuk @${cleanUser}.`
        );
      } else {
        setEulerStatus(
          en
            ? `Status check HTTP ${statusRes.status}: ${data.message || 'Check Worker logs.'}`
            : `Cek status HTTP ${statusRes.status}: ${data.message || 'Periksa log Worker.'}`
        );
      }
    } catch (err) {
      setEulerStatus(
        en
          ? `Connection failed (CORS / network): ${err instanceof Error ? err.message : 'offline'}`
          : `Koneksi gagal (CORS / jaringan): ${err instanceof Error ? err.message : 'offline'}`
      );
    } finally {
      setTestingEuler(false);
    }
  }

  function updateProvider(name: string, patch: Partial<ProviderConfig>) {
    const current = integrations.providers[name] || {
      auto: true,
      endpoint: '',
      key: '',
      saved: false,
      selectedEvents: PROVIDERS.find((p) => p.name === name)?.events || [],
    };
    onIntegrationsChange({
      ...integrations,
      providers: {
        ...integrations.providers,
        [name]: { ...current, ...patch },
      },
    });
  }

  function addCustomHook() {
    const nextId =
      integrations.customHooks.reduce((max, h) => Math.max(max, h.id), 0) + 1;
    onIntegrationsChange({
      ...integrations,
      customHooks: [
        ...integrations.customHooks,
        { id: nextId, name: `Webhook ${nextId}`, endpoint: '', key: '' },
      ],
    });
  }

  function updateHook(id: number, patch: Partial<HookConfig>) {
    onIntegrationsChange({
      ...integrations,
      customHooks: integrations.customHooks.map((h) =>
        h.id === id ? { ...h, ...patch } : h
      ),
    });
    setHookStatuses((prev) => ({
      ...prev,
      [id]: en ? 'Not tested' : 'Belum diuji',
    }));
  }

  function removeHook(id: number) {
    onIntegrationsChange({
      ...integrations,
      customHooks: integrations.customHooks.filter((h) => h.id !== id),
    });
  }

  async function testWebhookPost(hook: HookConfig) {
    if (!hook.name.trim()) {
      setHookStatuses((prev) => ({
        ...prev,
        [hook.id]: en ? 'Enter a webhook name first.' : 'Isi nama webhook terlebih dahulu.',
      }));
      return;
    }
    if (!isValidHttpsUrl(hook.endpoint)) {
      setHookStatuses((prev) => ({
        ...prev,
        [hook.id]: en
          ? 'Use a valid HTTPS URL without username/password.'
          : 'Gunakan URL HTTPS yang valid tanpa username/password di URL.',
      }));
      return;
    }

    setTestingId(hook.id);
    setHookStatuses((prev) => ({
      ...prev,
      [hook.id]: en ? 'Sending test payload...' : 'Mengirim payload uji...',
    }));
    try {
      const headers: Record<string, string> = {
        'Content-Type': 'application/json; charset=utf-8',
        'X-GEOZEN-Test': 'true',
      };
      if (hook.key.trim()) {
        headers.Authorization = `Bearer ${hook.key.trim()}`;
      }
      const res = await fetch(hook.endpoint.trim(), {
        method: 'POST',
        headers,
        body: JSON.stringify({
          source: 'GEOZEN',
          type: 'webhook.test',
          test: true,
          webhook: hook.name,
          timestamp: Date.now(),
        }),
      });
      if (res.ok) {
        setHookStatuses((prev) => ({
          ...prev,
          [hook.id]: en
            ? `Success · HTTP ${res.status} (POST)`
            : `Berhasil · HTTP ${res.status} (POST)`,
        }));
      } else {
        setHookStatuses((prev) => ({
          ...prev,
          [hook.id]: en
            ? `Endpoint rejected · HTTP ${res.status}`
            : `Endpoint menolak · HTTP ${res.status}`,
        }));
      }
    } catch (err) {
      setHookStatuses((prev) => ({
        ...prev,
        [hook.id]: en
          ? `Test failed (CORS / network): ${err instanceof Error ? err.message : 'connection failed'}`
          : `Test gagal (mungkin CORS / jaringan): ${err instanceof Error ? err.message : 'koneksi gagal'}`,
      }));
    } finally {
      setTestingId(null);
    }
  }

  return (
    <div className="space-y-5 max-w-4xl">
      <div className="space-y-1">
        <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
          {en ? 'INTEGRATIONS & WEBHOOKS' : 'PUSAT INTEGRASI & WEBHOOK'}
        </p>
        <p className="text-xs text-[#929DB0] leading-relaxed">
          {en
            ? 'Connect supported services, configure webhook endpoints, and review each connection status. Provider LIVE events still depend on an available and authorized event source.'
            : 'Hubungkan layanan yang didukung, atur endpoint webhook, dan periksa status tiap koneksi. Event LIVE dari penyedia tetap bergantung pada sumber event dan izin yang tersedia.'}
        </p>
      </div>

      {/* Cloudflare Worker / Euler Stream TikTok LIVE Listener */}
      <section className="bg-[#171E2A] border border-[#E0B15A]/30 rounded-2xl p-5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-xs font-bold tracking-wider text-[#E0B15A]">
            {en ? 'CLOUDFLARE · EULER STREAM LIVE LISTENER' : 'LISTENER LIVE CLOUDFLARE · EULER STREAM'}
          </h3>
          <span
            className={`text-[10px] font-bold px-2 py-0.5 rounded-md ${
              integrations.listenerEnabled
                ? 'bg-[#1f3328] text-[#80D6A2]'
                : 'bg-[#202938] text-[#929DB0]'
            }`}
          >
            {integrations.listenerEnabled
              ? en ? 'LISTENING' : 'AKTIF'
              : en ? 'STANDBY' : 'SIAGA'}
          </span>
        </div>
        <p className="text-xs text-[#929DB0] leading-relaxed">
          {en
            ? 'Connect directly to your Cloudflare Worker using Euler Stream API. Keep EULER_API_KEY and RELAY_INGEST_SECRET strictly in Cloudflare Worker secrets (never in the browser).'
            : 'Hubungkan langsung ke Cloudflare Worker yang memakai Euler Stream API. Simpan EULER_API_KEY dan RELAY_INGEST_SECRET di secret Cloudflare Worker (jangan di browser).'}
        </p>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          <div>
            <label className="block text-[11px] text-[#929DB0] mb-1">
              {en ? 'Cloudflare Worker URL' : 'URL Cloudflare Worker'}
            </label>
            <input
              type="url"
              value={eulerUrlInput}
              onChange={(e) => setEulerUrlInput(e.target.value)}
              placeholder="https://project-geo.raflik446.workers.dev"
              className="w-full px-3 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono focus:outline-none focus:border-[#E0B15A]"
            />
          </div>
          <div>
            <label className="block text-[11px] text-[#929DB0] mb-1">
              {en ? 'TikTok @username' : 'Username TikTok (@)'}
            </label>
            <input
              type="text"
              value={eulerUserInput}
              onChange={(e) => setEulerUserInput(e.target.value)}
              placeholder="@username"
              className="w-full px-3 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white focus:outline-none focus:border-[#E0B15A]"
            />
          </div>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={saveEulerConfig}
            className="px-4 py-2 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-xs hover:bg-[#F3D18A] transition-colors whitespace-nowrap"
          >
            {en ? 'Save Listener' : 'Simpan Listener'}
          </button>
          <button
            type="button"
            disabled={testingEuler}
            onClick={() => void testEulerConnection()}
            className="px-4 py-2 rounded-xl border border-[#30394A] text-white font-semibold text-xs hover:border-[#E0B15A] disabled:opacity-40 whitespace-nowrap"
          >
            {testingEuler
              ? en ? 'Testing...' : 'Menguji...'
              : en ? 'Test Connection' : 'Tes Koneksi'}
          </button>
          <button
            type="button"
            onClick={() => {
              if (integrations.listenerEnabled) {
                onIntegrationsChange({ ...integrations, listenerEnabled: false });
                setEulerStatus(en ? 'Listener stopped.' : 'Listener dihentikan.');
                return;
              }
              const normalized = eulerUrlInput.trim().replace(/\/+$/, '');
              if (!isValidHttpsUrl(normalized)) {
                setEulerStatus(
                  en ? 'Enter a valid HTTPS Worker URL first.' : 'Masukkan URL HTTPS Worker yang valid dulu.'
                );
                return;
              }
              const cleanUser = eulerUserInput.replace(/^@/, '').trim();
              onIntegrationsChange({
                ...integrations,
                eulerWorkerUrl: normalized,
                tiktokListenerUsername: cleanUser,
                listenerEnabled: true,
              });
              setEulerStatus(
                en
                  ? `Listener started for ${normalized}.`
                  : `Listener dimulai ke ${normalized}.`
              );
            }}
            className={`px-4 py-2 rounded-xl border font-bold text-xs whitespace-nowrap transition-colors ${
              integrations.listenerEnabled
                ? 'border-[#FF8585]/60 text-[#FF8585] hover:bg-[#FF8585]/10'
                : 'border-[#80D6A2]/60 text-[#80D6A2] hover:bg-[#80D6A2]/10'
            }`}
          >
            {integrations.listenerEnabled
              ? en ? 'Stop Listener' : 'Hentikan Listener'
              : en ? 'Start Listener' : 'Mulai Listener'}
          </button>
        </div>
        {(eulerStatus || listenerStatus) && (
          <p className="text-xs text-[#E0B15A]">{eulerStatus || listenerStatus}</p>
        )}
      </section>

      {/* LIVE Event Relay Backend */}
      <section className="bg-[#171E2A] rounded-2xl p-5 space-y-3">
        <h3 className="text-xs font-bold tracking-wider text-[#E0B15A]">
          {en ? 'SOCKET.IO EVENT RELAY (OPTIONAL)' : 'RELAY SOCKET.IO (OPSIONAL)'}
        </h3>
        <p className="text-xs text-[#929DB0] leading-relaxed">
          {en
            ? 'Public HTTPS address of your deployed GEOZEN Song Request backend. Socket.IO uses this endpoint for live comments, gifts, follows, shares, and viewer stats. Never paste the server host token here.'
            : 'Alamat HTTPS publik backend GEOZEN Song Request yang sudah aktif. Socket.IO memakai endpoint ini untuk komentar, gift, follow, share, dan statistik penonton secara real-time. Jangan masukkan token host server di sini.'}
        </p>
        <input
          type="url"
          value={backendInput}
          onChange={(e) => setBackendInput(e.target.value)}
          placeholder="https://live.example.com"
          className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono focus:outline-none focus:border-[#E0B15A]"
        />
        <button
          type="button"
          onClick={saveBackendUrl}
          className="w-full py-2.5 px-4 rounded-xl bg-[#202938] border border-[#30394A] text-white font-bold text-xs hover:border-[#E0B15A] transition-colors"
        >
          {en ? 'SAVE BACKEND URL' : 'SIMPAN URL BACKEND'}
        </button>
        {backendStatus && <p className="text-xs text-[#E0B15A]">{backendStatus}</p>}
      </section>

      {/* Provider Cards */}
      <div className="space-y-3">
        {PROVIDERS.map((provider) => (
          <ProviderCard
            key={provider.name}
            english={en}
            name={provider.name}
            subtitle={en ? provider.subtitleEn : provider.subtitleId}
            events={provider.events}
            note={en ? provider.noteEn : provider.noteId}
            credentialFields={provider.credentialFields}
            config={
              integrations.providers[provider.name] || {
                auto: true,
                endpoint: '',
                key: '',
                saved: false,
                selectedEvents: provider.events,
              }
            }
            onUpdate={(patch) => updateProvider(provider.name, patch)}
          />
        ))}
      </div>

      {/* Custom Webhooks */}
      <section className="space-y-3">
        <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
          {en ? 'CUSTOM WEBHOOKS' : 'CUSTOM WEBHOOK'}
        </p>
        <p className="text-xs text-[#929DB0]">
          {en ? (
            <>
              Test POST requests are sent directly from your browser to verify the endpoint. To forward live events when the server is active, register the URL and secret in{' '}
              <code className="font-mono text-white">GEOZEN_WEBHOOKS_JSON</code> on the backend.
            </>
          ) : (
            <>
              Test POST dikirim langsung dari browser untuk memeriksa endpoint. Agar event LIVE asli diteruskan saat server aktif, daftarkan URL dan secret di{' '}
              <code className="font-mono text-white">GEOZEN_WEBHOOKS_JSON</code> pada backend.
            </>
          )}
        </p>

        <div className="space-y-3">
          {integrations.customHooks.map((hook) => (
            <CustomHookCard
              key={hook.id}
              english={en}
              hook={hook}
              status={hookStatuses[hook.id] || (en ? 'Not tested' : 'Belum diuji')}
              testing={testingId === hook.id}
              disabledTest={testingId !== null}
              onUpdate={(patch) => updateHook(hook.id, patch)}
              onDelete={() => removeHook(hook.id)}
              onTest={() => void testWebhookPost(hook)}
            />
          ))}
        </div>

        <button
          type="button"
          onClick={addCustomHook}
          className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl border border-[#30394A] text-sm font-semibold text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
        >
          <Plus className="w-4 h-4" />
          <span>{en ? 'Add Custom Webhook' : 'Tambah Custom Webhook'}</span>
        </button>
      </section>
    </div>
  );
}

function ProviderCard({
  english,
  name,
  subtitle,
  events,
  note,
  credentialFields,
  config,
  onUpdate,
}: {
  english: boolean;
  name: string;
  subtitle: string;
  events: string[];
  note: string;
  credentialFields: boolean;
  config: ProviderConfig;
  onUpdate: (patch: Partial<ProviderConfig>) => void;
}) {
  const [expanded, setExpanded] = useState(false);
  const [revealKey, setRevealKey] = useState(false);
  const [statusMsg, setStatusMsg] = useState(
    config.saved
      ? english
        ? 'Saved on this device'
        : 'Tersimpan di perangkat'
      : english
        ? 'Not connected'
        : 'Belum terhubung'
  );

  return (
    <div className="bg-[#171E2A] rounded-2xl p-4 space-y-2.5">
      <div className="flex items-center justify-between gap-3">
        <div className="min-w-0 flex-1">
          <h3 className="text-sm font-semibold text-white">{name}</h3>
          <p className="text-xs text-[#929DB0]">{subtitle}</p>
          <p className="text-[11px] text-[#FFC16B] mt-0.5">{statusMsg}</p>
        </div>
        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            role="switch"
            aria-checked={config.auto}
            onClick={() => onUpdate({ auto: !config.auto })}
            className={`relative inline-flex h-5 w-10 items-center rounded-full transition-colors ${
              config.auto ? 'bg-[#E0B15A]' : 'bg-[#30394A]'
            }`}
          >
            <span
              className={`inline-block h-3.5 w-3.5 transform rounded-full bg-white transition-transform ${
                config.auto ? 'translate-x-5' : 'translate-x-1'
              }`}
            />
          </button>
          <button
            type="button"
            onClick={() => setExpanded((v) => !v)}
            className="p-1.5 text-[#E0B15A]"
            aria-label="Toggle provider details"
          >
            {expanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
        </div>
      </div>

      <p className="text-[11px] text-[#E0B15A]">
        {config.auto
          ? english
            ? 'Auto Activate: ON (when connected)'
            : 'Auto Activate: ON (setelah koneksi tersedia)'
          : 'Auto Activate: OFF'}
      </p>

      {expanded && (
        <div className="pt-3 border-t border-[#30394A] space-y-3">
          {!credentialFields ? (
            <>
              <div className="space-y-1.5">
                {events.map((event) => {
                  const checked = config.selectedEvents.includes(event);
                  return (
                    <label key={event} className="flex items-center gap-2 text-xs text-white cursor-pointer">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={(e) => {
                          const next = e.target.checked
                            ? [...config.selectedEvents, event]
                            : config.selectedEvents.filter((item) => item !== event);
                          onUpdate({ selectedEvents: next });
                        }}
                        className="accent-[#E0B15A]"
                      />
                      <span>{event}</span>
                    </label>
                  );
                })}
              </div>
              <p className="text-xs text-[#929DB0]">{note}</p>
              <button
                type="button"
                onClick={() =>
                  setStatusMsg(
                    english
                      ? 'Awaiting OAuth / official LIVE Events access'
                      : 'Menunggu OAuth / akses LIVE Events resmi'
                  )
                }
                className="w-full py-2 px-4 rounded-xl border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A]"
              >
                {english ? 'Connect TikTok account' : 'Hubungkan akun TikTok'}
              </button>
            </>
          ) : (
            <>
              <div>
                <label className="block text-[11px] text-[#929DB0] mb-1">
                  Webhook URL (HTTPS)
                </label>
                <input
                  type="url"
                  value={config.endpoint}
                  onChange={(e) => {
                    onUpdate({ endpoint: e.target.value });
                    setStatusMsg('Belum diuji');
                  }}
                  className="w-full px-3 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono"
                />
              </div>
              <div>
                <label className="block text-[11px] text-[#929DB0] mb-1">
                  {english ? 'API / Secret Key (optional)' : 'API / Secret Key (opsional)'}
                </label>
                <div className="relative">
                  <input
                    type={revealKey ? 'text' : 'password'}
                    value={config.key}
                    onChange={(e) => {
                      onUpdate({ key: e.target.value });
                      setStatusMsg('Belum diuji');
                    }}
                    className="w-full px-3 py-2 pr-16 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono"
                  />
                  <button
                    type="button"
                    onClick={() => setRevealKey((v) => !v)}
                    className="absolute right-2 top-1/2 -translate-y-1/2 text-[11px] text-[#E0B15A]"
                  >
                    {revealKey ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                </div>
              </div>
              <p className="text-xs text-[#929DB0]">{note}</p>
              <button
                type="button"
                onClick={() => {
                  if (!isValidHttpsUrl(config.endpoint)) {
                    setStatusMsg('Masukkan URL HTTPS yang valid.');
                  } else {
                    onUpdate({ saved: true });
                    setStatusMsg(
                      english
                        ? 'Saved on this device; provider delivery is not verified.'
                        : 'Tersimpan di perangkat; pengiriman event penyedia belum diverifikasi.'
                    );
                  }
                }}
                className="w-full py-2 px-4 rounded-xl border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A]"
              >
                {english ? 'Save configuration' : 'Simpan konfigurasi'}
              </button>
            </>
          )}
        </div>
      )}
    </div>
  );
}

function CustomHookCard({
  english,
  hook,
  status,
  testing,
  disabledTest,
  onUpdate,
  onDelete,
  onTest,
}: {
  english: boolean;
  hook: HookConfig;
  status: string;
  testing: boolean;
  disabledTest: boolean;
  onUpdate: (patch: Partial<HookConfig>) => void;
  onDelete: () => void;
  onTest: () => void;
}) {
  const [expanded, setExpanded] = useState(true);
  const [reveal, setReveal] = useState(false);

  return (
    <div className="bg-[#171E2A] rounded-2xl p-4 space-y-3">
      <div className="flex items-center justify-between gap-2">
        <span className="text-sm font-semibold text-white truncate">
          {hook.name || (english ? 'Untitled webhook' : 'Webhook tanpa nama')}
        </span>
        <div className="flex items-center gap-1 shrink-0">
          <button
            type="button"
            onClick={() => setExpanded((v) => !v)}
            className="p-1.5 text-[#E0B15A]"
          >
            {expanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
          <button
            type="button"
            onClick={onDelete}
            className="p-1.5 text-[#FF8585]"
            aria-label="Delete webhook"
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {expanded && (
        <div className="space-y-2.5">
          <input
            type="text"
            value={hook.name}
            onChange={(e) => onUpdate({ name: e.target.value })}
            placeholder={english ? 'Webhook name' : 'Nama webhook'}
            className="w-full px-3 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white"
          />
          <input
            type="url"
            value={hook.endpoint}
            onChange={(e) => onUpdate({ endpoint: e.target.value.trim() })}
            placeholder={english ? 'HTTPS endpoint' : 'Endpoint HTTPS'}
            className="w-full px-3 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono"
          />
          <div className="relative">
            <input
              type={reveal ? 'text' : 'password'}
              value={hook.key}
              onChange={(e) => onUpdate({ key: e.target.value })}
              placeholder={english ? 'Bearer token / API key (optional)' : 'Bearer token / API key (opsional)'}
              className="w-full px-3 py-2 pr-14 rounded-xl bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono"
            />
            <button
              type="button"
              onClick={() => setReveal((v) => !v)}
              className="absolute right-2 top-1/2 -translate-y-1/2 text-[11px] text-[#E0B15A]"
            >
              {reveal ? (english ? 'Hide' : 'Tutup') : (english ? 'Show' : 'Lihat')}
            </button>
          </div>
          <div className="flex items-center justify-between gap-3 pt-1">
            <span className="text-[11px] text-[#929DB0] truncate">
              {testing ? (english ? 'Sending test payload...' : 'Mengirim payload uji...') : status}
            </span>
            <button
              type="button"
              disabled={disabledTest}
              onClick={onTest}
              className="px-4 py-1.5 rounded-lg border border-[#30394A] text-xs font-semibold text-white hover:border-[#E0B15A] disabled:opacity-40 whitespace-nowrap shrink-0"
            >
              Test POST
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
