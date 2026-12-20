import React, { useState } from 'react';
import { ExternalLink, Eye, EyeOff } from 'lucide-react';
import { LanguageCode } from '../types';
import { LiveAccessStatus } from '../lib/storage';

interface AccountManagementProps {
  language: LanguageCode;
  tiktokConnected: boolean;
  tiktokDisplayName: string;
  tiktokStatus: string;
  onTikTokLogin: () => void;
  onRequestLogout: () => void;
  streamMode: 'TikTok account' | 'Custom RTMP (fallback)';
  onStreamModeChange: (mode: 'TikTok account' | 'Custom RTMP (fallback)') => void;
  rtmpUrl: string;
  onRtmpUrlChange: (url: string) => void;
  streamKey: string;
  onStreamKeyChange: (key: string) => void;
  rtmpConfigSaved: boolean;
  onSaveRtmp: () => { ok: boolean; message: string };
  liveStudioAccess: LiveAccessStatus;
  onLiveStudioAccessChange: (val: LiveAccessStatus) => void;
  thirdPartyAccess: LiveAccessStatus;
  onThirdPartyAccessChange: (val: LiveAccessStatus) => void;
}

const ACCESS_OPTIONS: { value: LiveAccessStatus; id: string; en: string }[] = [
  { value: 'not_started', id: 'Belum dimulai', en: 'Not started' },
  { value: 'submitted', id: 'Sudah diajukan (catatan)', en: 'Submitted (reported)' },
  { value: 'approved_reported', id: 'Disetujui (catatan)', en: 'Approved (reported)' },
];

export function AccountManagement({
  language,
  tiktokConnected,
  tiktokDisplayName,
  tiktokStatus,
  onTikTokLogin,
  onRequestLogout,
  streamMode,
  onStreamModeChange,
  rtmpUrl,
  onRtmpUrlChange,
  streamKey,
  onStreamKeyChange,
  rtmpConfigSaved,
  onSaveRtmp,
  liveStudioAccess,
  onLiveStudioAccessChange,
  thirdPartyAccess,
  onThirdPartyAccessChange,
}: AccountManagementProps) {
  const en = language === 'en';
  const [revealKey, setRevealKey] = useState(false);
  const [rtmpFeedback, setRtmpFeedback] = useState('');

  return (
    <div className="space-y-5 max-w-3xl">
      <div>
        <h2 className="text-xl font-bold text-white">
          {en ? 'TikTok account' : 'Akun TikTok'}
        </h2>
      </div>

      {/* TikTok Connection Card */}
      <section className="bg-[#171E2A] rounded-2xl p-5 space-y-3">
        <p
          className={`text-[11px] font-bold tracking-wider ${
            tiktokConnected ? 'text-[#80D6A2]' : 'text-[#E0B15A]'
          }`}
        >
          {tiktokConnected
            ? en
              ? 'CONNECTED'
              : 'TERHUBUNG'
            : en
              ? 'NOT CONNECTED'
              : 'BELUM TERHUBUNG'}
        </p>
        <p className="text-sm font-semibold text-white">
          {tiktokConnected
            ? tiktokDisplayName || (en ? 'TikTok account connected' : 'Akun TikTok terhubung')
            : en
              ? 'Connect your TikTok account via the official sign-in page.'
              : 'Hubungkan akun TikTok melalui halaman login resmi.'}
        </p>
        {tiktokStatus && <p className="text-xs text-[#929DB0]">{tiktokStatus}</p>}

        {tiktokConnected ? (
          <button
            type="button"
            onClick={onRequestLogout}
            className="w-full py-2.5 px-4 rounded-xl border border-[#30394A] text-sm font-semibold text-white hover:border-[#FF8585] hover:text-[#FF8585] transition-colors"
          >
            {en ? 'Disconnect account' : 'Putuskan akun'}
          </button>
        ) : (
          <button
            type="button"
            onClick={onTikTokLogin}
            className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors"
          >
            <span>{en ? 'Login with TikTok' : 'Login TikTok'}</span>
            <ExternalLink className="w-4 h-4" />
          </button>
        )}
      </section>

      {/* Streaming Method */}
      <div className="space-y-2">
        <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
          {en ? 'STREAMING METHOD' : 'METODE SIARAN'}
        </p>
        <section className="bg-[#171E2A] rounded-2xl p-5 space-y-4">
          <h3 className="text-sm font-semibold text-white">
            {en ? 'Choose output method' : 'Pilih metode output'}
          </h3>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => onStreamModeChange('TikTok account')}
              className={`px-4 py-2 text-xs font-semibold rounded-lg border transition-colors whitespace-nowrap shrink-0 ${
                streamMode === 'TikTok account'
                  ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
                  : 'bg-[#202938] border-[#30394A] text-white/80 hover:text-white'
              }`}
            >
              {en ? 'TikTok account' : 'Akun TikTok'}
            </button>
            <button
              type="button"
              onClick={() => onStreamModeChange('Custom RTMP (fallback)')}
              className={`px-4 py-2 text-xs font-semibold rounded-lg border transition-colors whitespace-nowrap shrink-0 ${
                streamMode === 'Custom RTMP (fallback)'
                  ? 'bg-[#30291D] border-[#E0B15A] text-[#E0B15A]'
                  : 'bg-[#202938] border-[#30394A] text-white/80 hover:text-white'
              }`}
            >
              RTMP fallback
            </button>
          </div>

          {streamMode === 'Custom RTMP (fallback)' ? (
            <div className="space-y-3">
              <p className="text-xs text-[#929DB0]">
                {en
                  ? 'Optional fallback method. Use only if your account already has external streaming access from TikTok or your destination provider.'
                  : 'Metode cadangan opsional. Gunakan hanya jika akun sudah mendapat akses streaming eksternal dari TikTok atau penyedia tujuan.'}
              </p>

              <div>
                <label htmlFor="rtmp-url" className="block text-xs text-[#929DB0] mb-1.5">
                  Server URL (rtmp:// {en ? 'or' : 'atau'} rtmps://)
                </label>
                <input
                  id="rtmp-url"
                  type="url"
                  value={rtmpUrl}
                  onChange={(e) => {
                    onRtmpUrlChange(e.target.value);
                    setRtmpFeedback('');
                  }}
                  placeholder="rtmps://push.example.com/live"
                  className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono focus:outline-none focus:border-[#E0B15A]"
                />
              </div>

              <div>
                <label htmlFor="rtmp-key" className="block text-xs text-[#929DB0] mb-1.5">
                  Stream key
                </label>
                <div className="relative">
                  <input
                    id="rtmp-key"
                    type={revealKey ? 'text' : 'password'}
                    value={streamKey}
                    onChange={(e) => {
                      onStreamKeyChange(e.target.value);
                      setRtmpFeedback('');
                    }}
                    placeholder="••••••••••••"
                    className="w-full px-3.5 py-2.5 pr-20 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono focus:outline-none focus:border-[#E0B15A]"
                  />
                  <button
                    type="button"
                    onClick={() => setRevealKey((v) => !v)}
                    className="absolute right-2 top-1/2 -translate-y-1/2 flex items-center gap-1 px-2 py-1 text-[11px] font-semibold text-[#E0B15A] hover:text-[#F3D18A]"
                  >
                    {revealKey ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                    <span>{revealKey ? (en ? 'Hide' : 'Tutup') : en ? 'Show' : 'Lihat'}</span>
                  </button>
                </div>
              </div>

              <button
                type="button"
                onClick={() => {
                  const res = onSaveRtmp();
                  setRtmpFeedback(res.message);
                }}
                className="w-full py-2.5 px-4 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors"
              >
                {rtmpConfigSaved
                  ? en
                    ? 'Configuration saved'
                    : 'Konfigurasi tersimpan'
                  : en
                    ? 'Save RTMP configuration'
                    : 'Simpan konfigurasi RTMP'}
              </button>
              {rtmpFeedback && <p className="text-xs text-[#E0B15A]">{rtmpFeedback}</p>}
            </div>
          ) : (
            <p className="text-xs text-[#929DB0] leading-relaxed">
              {en
                ? 'TikTok login only connects your basic profile. Direct LIVE publishing, comments, gifts, and viewer statistics require separate official LIVE access not currently enabled in GEOZEN.'
                : 'Login TikTok hanya menghubungkan profil dasar. Fitur mulai LIVE langsung, komentar, gift, dan statistik penonton memerlukan akses LIVE resmi terpisah yang belum tersedia di integrasi GEOZEN saat ini.'}
            </p>
          )}

          <p
            className={`text-xs font-medium ${
              rtmpConfigSaved && streamMode === 'Custom RTMP (fallback)'
                ? 'text-[#80D6A2]'
                : 'text-[#E0B15A]'
            }`}
          >
            {en ? 'Configuration status: ' : 'Status konfigurasi: '}
            {rtmpConfigSaved && streamMode === 'Custom RTMP (fallback)'
              ? en
                ? 'saved on this device.'
                : 'tersimpan di perangkat.'
              : streamMode === 'TikTok account'
                ? en
                  ? 'awaiting official publishing integration.'
                  : 'menunggu integrasi publikasi resmi.'
                : en
                  ? 'not saved yet.'
                  : 'belum disimpan.'}
          </p>
        </section>
      </div>

      {/* LIVE Access Eligibility & Self-Reported Tracker from TIKTOK_SETUP.md */}
      <section className="bg-[#171E2A] rounded-2xl p-5 space-y-4">
        <div className="space-y-1">
          <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
            {en ? 'LIVE ACCESS & ELIGIBILITY' : 'AKSES & ELIGIBILITAS LIVE'}
          </p>
          <p className="text-xs text-[#929DB0] leading-relaxed">
            {en
              ? 'Official TikTok LIVE status: Not verified. Use the local tracker below for your own notes; these values are user-reported and do not enable TikTok publishing.'
              : 'Status resmi TikTok LIVE: Belum diverifikasi. Gunakan pelacak lokal di bawah sebagai catatan pribadi; nilai ini bukan verifikasi TikTok dan tidak mengaktifkan output publikasi.'}
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div className="bg-[#202938] rounded-xl p-3.5 space-y-2">
            <label htmlFor="live-studio-status" className="block text-xs font-semibold text-white">
              TikTok LIVE Studio
            </label>
            <select
              id="live-studio-status"
              value={liveStudioAccess}
              onChange={(e) => onLiveStudioAccessChange(e.target.value as LiveAccessStatus)}
              className="w-full px-3 py-2 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white"
            >
              {ACCESS_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {en ? opt.en : opt.id}
                </option>
              ))}
            </select>
            <p className="text-[10px] text-[#929DB0]">
              {en ? 'User-reported note (not verified)' : 'Catatan pengguna (belum diverifikasi)'}
            </p>
          </div>

          <div className="bg-[#202938] rounded-xl p-3.5 space-y-2">
            <label htmlFor="third-party-status" className="block text-xs font-semibold text-white">
              {en ? 'Third-party streaming' : 'Streaming pihak ketiga'}
            </label>
            <select
              id="third-party-status"
              value={thirdPartyAccess}
              onChange={(e) => onThirdPartyAccessChange(e.target.value as LiveAccessStatus)}
              className="w-full px-3 py-2 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white"
            >
              {ACCESS_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {en ? opt.en : opt.id}
                </option>
              ))}
            </select>
            <p className="text-[10px] text-[#929DB0]">
              {en ? 'User-reported note (not verified)' : 'Catatan pengguna (belum diverifikasi)'}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap gap-2">
          <a
            href="https://www.tiktok.com/live/studio/help/article/Before-you-go-LIVE/Apply-for-LIVE-access"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[#30394A] text-xs font-medium text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
          >
            <span>TikTok LIVE Studio</span>
            <ExternalLink className="w-3.5 h-3.5" />
          </a>
          <a
            href="https://streamlabs.com/platforms/tiktok"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[#30394A] text-xs font-medium text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
          >
            <span>Streamlabs</span>
            <ExternalLink className="w-3.5 h-3.5" />
          </a>
          <a
            href="https://support.streamelements.com/hc/en-us/articles/18771457842066-SE-Live-The-Complete-Guide-Setup-Features-Multistreaming-Troubleshooting"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[#30394A] text-xs font-medium text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
          >
            <span>SE.Live Guide</span>
            <ExternalLink className="w-3.5 h-3.5" />
          </a>
          <a
            href="https://support.tiktok.com/id/live-gifts-wallet/tiktok-live/issues-with-tiktok-live"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[#30394A] text-xs font-medium text-white hover:border-[#E0B15A] hover:text-[#E0B15A] transition-colors"
          >
            <span>{en ? 'TikTok LIVE Help' : 'Bantuan TikTok LIVE'}</span>
            <ExternalLink className="w-3.5 h-3.5" />
          </a>
        </div>
      </section>
    </div>
  );
}
