import { ExternalLink, ShieldAlert, Radio } from 'lucide-react';
import type { Language } from '../types/geozen';

interface AccountPanelProps {
  language: Language;
}

export function AccountPanel({ language }: AccountPanelProps) {
  const en = language === 'en';
  const oauthConfigured = Boolean(
    import.meta.env.VITE_GEOZEN_OAUTH_BASE_URL &&
      import.meta.env.VITE_TIKTOK_CLIENT_KEY &&
      import.meta.env.VITE_TIKTOK_REDIRECT_URI
  );

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h2 className="text-xl font-semibold text-[var(--geo-text)]">
          {en ? 'TikTok Account & LIVE Access' : 'Akun TikTok & Akses LIVE'}
        </h2>
        <p className="text-xs text-[var(--geo-muted)] mt-1">
          {en
            ? 'Understand the separation between Login Kit authentication, LIVE publishing, and event monitoring.'
            : 'Pemisahan antara autentikasi Login Kit, publikasi LIVE, dan listener event.'}
        </p>
      </div>

      {/* TikTok Login Kit */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-4">
        <div className="flex items-start justify-between gap-4">
          <div className="space-y-1">
            <div className="text-xs font-semibold uppercase tracking-wider text-[var(--geo-accent)]">
              {en ? 'Not connected' : 'Belum terhubung'}
            </div>
            <h3 className="text-base font-semibold text-[var(--geo-text)]">
              {en
                ? 'Connect your TikTok account via official Login Kit'
                : 'Hubungkan akun TikTok melalui halaman login resmi.'}
            </h3>
            <p className="text-xs text-[var(--geo-muted)]">
              {en
                ? 'TikTok Login Kit authenticates your profile (user.info.basic). It does not grant LIVE publishing or event-listener access.'
                : 'TikTok Login Kit memverifikasi profil (user.info.basic). Ini tidak memberikan izin publikasi LIVE atau akses event-listener.'}
            </p>
          </div>
        </div>

        <button
          type="button"
          disabled={!oauthConfigured}
          className="w-full py-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-sm font-semibold disabled:opacity-40 disabled:cursor-not-allowed"
        >
          {en ? 'Connect TikTok' : 'Hubungkan TikTok'}
        </button>

        {!oauthConfigured && (
          <div className="flex items-start gap-2.5 text-xs text-[var(--geo-muted)] bg-[var(--geo-surface-2)] p-3.5 rounded-lg">
            <ShieldAlert className="w-4 h-4 text-[var(--geo-accent)] shrink-0 mt-0.5" />
            <span>
              {en
                ? 'Public TikTok OAuth variables are not set in this build (VITE_GEOZEN_OAUTH_BASE_URL, VITE_TIKTOK_CLIENT_KEY, VITE_TIKTOK_REDIRECT_URI — matching TIKTOK_CLIENT_KEY and TIKTOK_REDIRECT_URI in the Cloudflare Worker project-geo). Secrets stay encrypted on Cloudflare only.'
                : 'Variabel publik OAuth TikTok belum diisi pada build ini (VITE_GEOZEN_OAUTH_BASE_URL, VITE_TIKTOK_CLIENT_KEY, VITE_TIKTOK_REDIRECT_URI — sesuai TIKTOK_CLIENT_KEY dan TIKTOK_REDIRECT_URI di Cloudflare Worker project-geo). Semua Secret tetap hanya di Cloudflare.'}
            </span>
          </div>
        )}
      </section>

      {/* LIVE Monitor / Listener */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
        <div className="flex items-center gap-2">
          <Radio className="w-4 h-4 text-[var(--geo-accent)]" />
          <h3 className="text-sm font-semibold text-[var(--geo-text)]">
            {en ? 'TikTok LIVE Monitor (Euler Stream)' : 'Monitor TikTok LIVE (Euler Stream)'}
          </h3>
        </div>
        <p className="text-xs text-[var(--geo-muted)] leading-relaxed">
          {en
            ? 'The monitor listens to the connected TikTok account using a short-lived JWT issued by the Cloudflare Worker. The long-lived Euler API key never ships in the client.'
            : 'Monitor mendengarkan akun TikTok yang terhubung menggunakan JWT sementara dari Cloudflare Worker. API key Euler jangka panjang tidak pernah disimpan di klien.'}
        </p>
        <div className="flex flex-wrap gap-2 pt-1">
          <button
            type="button"
            disabled
            className="px-4 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-[var(--geo-muted)] opacity-50 cursor-not-allowed"
          >
            {en ? 'Connect LIVE listener' : 'Hubungkan LIVE'}
          </button>
          <button
            type="button"
            disabled
            className="px-4 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-[var(--geo-muted)] opacity-50 cursor-not-allowed"
          >
            {en ? 'Stop listener' : 'Hentikan listener'}
          </button>
        </div>
      </section>

      {/* Official LIVE Access notes */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
        <h3 className="text-sm font-semibold text-[var(--geo-text)]">
          {en ? 'Official LIVE access status: Not verified' : 'Status akses LIVE resmi: Belum terverifikasi'}
        </h3>
        <p className="text-xs text-[var(--geo-muted)] leading-relaxed">
          {en
            ? 'Official category/game settings and monitoring stay in TikTok LIVE Center until a suitable TikTok API is available. GEOZEN cannot verify account LIVE eligibility from Login Kit alone.'
            : 'Pengaturan kategori/game dan pemantauan resmi dilakukan di LIVE Center sampai API TikTok yang sesuai tersedia. GEOZEN tidak dapat memverifikasi kelayakan LIVE hanya dari Login Kit.'}
        </p>
        <div className="divide-y divide-[var(--geo-border)] text-xs pt-1">
          <div className="py-2.5 flex items-center justify-between gap-3">
            <div>
              <div className="font-medium text-[var(--geo-text)]">TikTok LIVE Center</div>
              <div className="text-[var(--geo-muted)]">
                {en ? 'Official monitoring and game category settings' : 'Pemantauan resmi dan pengaturan kategori game'}
              </div>
            </div>
            <a
              href="https://www.tiktok.com/live/studio/help/article/Before-you-go-LIVE/Apply-for-LIVE-access"
              target="_blank"
              rel="noreferrer"
              className="flex items-center gap-1 text-[var(--geo-accent)] hover:underline whitespace-nowrap shrink-0"
            >
              {en ? 'Guide' : 'Panduan'}
              <ExternalLink className="w-3.5 h-3.5" />
            </a>
          </div>
          <div className="py-2.5 flex items-center justify-between gap-3">
            <div>
              <div className="font-medium text-[var(--geo-text)]">TikTok LIVE Issues & Eligibility</div>
              <div className="text-[var(--geo-muted)]">
                {en ? 'Official help center instructions for creator access' : 'Petunjuk resmi pusat bantuan TikTok'}
              </div>
            </div>
            <a
              href="https://support.tiktok.com/id/live-gifts-wallet/tiktok-live/issues-with-tiktok-live"
              target="_blank"
              rel="noreferrer"
              className="flex items-center gap-1 text-[var(--geo-accent)] hover:underline whitespace-nowrap shrink-0"
            >
              {en ? 'Help' : 'Bantuan'}
              <ExternalLink className="w-3.5 h-3.5" />
            </a>
          </div>
        </div>
      </section>
    </div>
  );
}
