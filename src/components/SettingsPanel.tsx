import { useRef, useState } from 'react';
import { Download, Heart, RotateCcw, ZoomIn } from 'lucide-react';
import { QRCodeCanvas } from 'qrcode.react';
import type { AccentName, Language } from '../types/geozen';
import { GEOZEN_QRIS_PAYLOAD } from '../data/catalog';

interface SettingsPanelProps {
  language: Language;
  onLanguageChange: (lang: Language) => void;
  darkTheme: boolean;
  onDarkThemeChange: (dark: boolean) => void;
  accent: AccentName;
  onAccentChange: (accent: AccentName) => void;
  captureActive: boolean;
  onResetAllData: () => void;
}

const ACCENTS: { name: AccentName; idLabel: string; hex: string }[] = [
  { name: 'Amber', idLabel: 'Emas', hex: '#E0B15A' },
  { name: 'Blue', idLabel: 'Biru', hex: '#64B5F6' },
  { name: 'Violet', idLabel: 'Ungu', hex: '#B39DDB' },
  { name: 'Emerald', idLabel: 'Hijau', hex: '#66BB6A' },
];

export function SettingsPanel({
  language,
  onLanguageChange,
  darkTheme,
  onDarkThemeChange,
  accent,
  onAccentChange,
  captureActive,
  onResetAllData,
}: SettingsPanelProps) {
  const en = language === 'en';
  const [showLargeQr, setShowLargeQr] = useState(false);
  const [saveMessage, setSaveMessage] = useState('');
  const [confirmReset, setConfirmReset] = useState(false);
  const qrWrapRef = useRef<HTMLDivElement | null>(null);

  const downloadQrPng = () => {
    const canvas = qrWrapRef.current?.querySelector('canvas');
    if (!canvas) {
      setSaveMessage(en ? 'QR canvas unavailable.' : 'QR belum tersedia.');
      return;
    }
    const url = canvas.toDataURL('image/png');
    const a = document.createElement('a');
    a.href = url;
    a.download = 'GEOZEN_QRIS.png';
    a.click();
    setSaveMessage(en ? 'QRIS image downloaded.' : 'Gambar QRIS diunduh.');
  };

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h2 className="text-xl font-semibold text-[var(--geo-text)]">
          {en ? 'App Settings' : 'Pengaturan Aplikasi'}
        </h2>
        <p className="text-xs text-[var(--geo-muted)] mt-1">
          {en
            ? 'Language, appearance, accent color, browser permissions, and developer support.'
            : 'Bahasa, tampilan, warna aksen, izin browser, dan dukungan pengembang.'}
        </p>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6 items-start">
        {/* Language */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
          <h3 className="text-sm font-semibold text-[var(--geo-text)]">
            {en ? 'App language' : 'Bahasa aplikasi'}
          </h3>
          <p className="text-xs text-[var(--geo-muted)]">
            {en
              ? 'Choose the language used across GEOZEN. Saved locally.'
              : 'Pilih bahasa yang digunakan aplikasi. Disimpan secara lokal.'}
          </p>
          <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
            <button
              type="button"
              onClick={() => onLanguageChange('id')}
              className={`flex-1 py-2 rounded-md text-xs font-medium ${
                language === 'id'
                  ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                  : 'text-[var(--geo-muted)]'
              }`}
            >
              Bahasa Indonesia
            </button>
            <button
              type="button"
              onClick={() => onLanguageChange('en')}
              className={`flex-1 py-2 rounded-md text-xs font-medium ${
                language === 'en'
                  ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                  : 'text-[var(--geo-muted)]'
              }`}
            >
              English
            </button>
          </div>
        </section>

        {/* Appearance */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
          <h3 className="text-sm font-semibold text-[var(--geo-text)]">
            {en ? 'Appearance' : 'Tampilan'}
          </h3>
          <p className="text-xs text-[var(--geo-muted)]">
            {en
              ? 'Switch between dark and light studio themes.'
              : 'Pilih tampilan gelap atau terang.'}
          </p>
          <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
            <button
              type="button"
              onClick={() => onDarkThemeChange(true)}
              className={`flex-1 py-2 rounded-md text-xs font-medium ${
                darkTheme
                  ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                  : 'text-[var(--geo-muted)]'
              }`}
            >
              {en ? 'Dark' : 'Gelap'}
            </button>
            <button
              type="button"
              onClick={() => onDarkThemeChange(false)}
              className={`flex-1 py-2 rounded-md text-xs font-medium ${
                !darkTheme
                  ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                  : 'text-[var(--geo-muted)]'
              }`}
            >
              {en ? 'Light' : 'Terang'}
            </button>
          </div>
        </section>

        {/* Accent color */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
          <h3 className="text-sm font-semibold text-[var(--geo-text)]">
            {en ? 'Accent color' : 'Warna aksen'}
          </h3>
          <p className="text-xs text-[var(--geo-muted)]">
            {en
              ? 'Changes the highlight color used across controls.'
              : 'Mengubah warna sorotan di seluruh GEOZEN.'}
          </p>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
            {ACCENTS.map((item) => {
              const active = accent === item.name;
              return (
                <button
                  key={item.name}
                  type="button"
                  onClick={() => onAccentChange(item.name)}
                  className={`flex items-center justify-center gap-2 py-2 px-2 rounded-lg border text-xs font-medium transition-colors ${
                    active
                      ? 'border-[var(--geo-accent)] bg-[var(--geo-accent-soft)] text-[var(--geo-text)]'
                      : 'border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)]'
                  }`}
                >
                  <span
                    className="w-3 h-3 rounded-full shrink-0"
                    style={{ backgroundColor: item.hex }}
                  />
                  <span>{en ? item.name : item.idLabel}</span>
                </button>
              );
            })}
          </div>
        </section>

        {/* Browser Capabilities / Permissions */}
        <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 space-y-3">
          <h3 className="text-sm font-semibold text-[var(--geo-text)]">
            {en ? 'Permissions & Capabilities' : 'Izin & Kapabilitas'}
          </h3>
          <div className="divide-y divide-[var(--geo-border)] text-xs">
            <div className="py-2 flex items-center justify-between">
              <span className="text-[var(--geo-text)]">Screen Capture API</span>
              <span className={captureActive ? 'text-emerald-400 font-medium' : 'text-[var(--geo-muted)]'}>
                {captureActive
                  ? en
                    ? 'Active'
                    : 'Aktif'
                  : typeof navigator !== 'undefined' && typeof navigator.mediaDevices?.getDisplayMedia === 'function'
                    ? en
                      ? 'Ready'
                      : 'Siap'
                    : en
                      ? 'Unavailable'
                      : 'Tidak tersedia'}
              </span>
            </div>
            <div className="py-2 flex items-center justify-between">
              <span className="text-[var(--geo-text)]">Microphone API</span>
              <span className="text-[var(--geo-muted)]">
                {typeof navigator !== 'undefined' && typeof navigator.mediaDevices?.getUserMedia === 'function'
                  ? en
                    ? 'Available'
                    : 'Tersedia'
                  : en
                    ? 'Unavailable'
                    : 'Tidak tersedia'}
              </span>
            </div>
            <div className="py-2 flex items-center justify-between">
              <span className="text-[var(--geo-text)]">Notifications</span>
              <span className="text-[var(--geo-muted)]">
                {typeof Notification !== 'undefined' ? Notification.permission : 'unavailable'}
              </span>
            </div>
          </div>
        </section>
      </div>

      {/* Support GEOZEN (QRIS) */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 flex flex-col sm:flex-row gap-6 items-start sm:items-center">
        <div
          ref={qrWrapRef}
          onClick={() => setShowLargeQr(true)}
          className="bg-white p-3 rounded-xl cursor-pointer shrink-0 border border-slate-200"
          title={en ? 'Click to enlarge QRIS' : 'Klik untuk memperbesar QRIS'}
        >
          <QRCodeCanvas value={GEOZEN_QRIS_PAYLOAD} size={156} level="M" includeMargin />
        </div>
        <div className="space-y-3 min-w-0 flex-1">
          <div className="flex items-center gap-2 text-xs font-semibold text-[var(--geo-accent)]">
            <Heart className="w-4 h-4" />
            SUPPORT GEOZEN
          </div>
          <h3 className="text-base font-semibold text-[var(--geo-text)]">
            {en ? 'Support GEOZEN development' : 'Dukung pengembangan GEOZEN'}
          </h3>
          <p className="text-xs text-[var(--geo-muted)] leading-relaxed">
            {en
              ? 'Donations are voluntary. Verify the recipient name (Kuli Teyvat · QRIS) in your payment app before confirming.'
              : 'Donasi bersifat sukarela. Pastikan nama penerima (Kuli Teyvat · QRIS) sesuai di aplikasi pembayaran sebelum menyelesaikan transaksi.'}
          </p>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => setShowLargeQr(true)}
              className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-[var(--geo-text)] hover:border-[var(--geo-accent)]"
            >
              <ZoomIn className="w-3.5 h-3.5" />
              {en ? 'Enlarge' : 'Perbesar'}
            </button>
            <button
              type="button"
              onClick={downloadQrPng}
              className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold hover:opacity-90"
            >
              <Download className="w-3.5 h-3.5" />
              {en ? 'Save QRIS' : 'Simpan QRIS'}
            </button>
          </div>
          {saveMessage && <div className="text-xs text-[var(--geo-accent)]">{saveMessage}</div>}
        </div>
      </section>

      {/* Local Data & Version */}
      <section className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 flex flex-wrap items-center justify-between gap-4">
        <div className="text-xs text-[var(--geo-muted)]">
          <div className="font-semibold text-[var(--geo-text)]">GEOZEN · v0.1.0</div>
          <div className="mt-0.5">
            {en
              ? 'All presets and settings are stored locally in your browser.'
              : 'Semua preset dan pengaturan disimpan secara lokal di browser Anda.'}
          </div>
        </div>
        {confirmReset ? (
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => {
                onResetAllData();
                setConfirmReset(false);
              }}
              className="px-3.5 py-2 rounded-lg bg-rose-500 text-white text-xs font-semibold"
            >
              {en ? 'Confirm reset' : 'Ya, reset'}
            </button>
            <button
              type="button"
              onClick={() => setConfirmReset(false)}
              className="px-3.5 py-2 rounded-lg border border-[var(--geo-border)] text-xs text-[var(--geo-muted)]"
            >
              {en ? 'Cancel' : 'Batal'}
            </button>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmReset(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-rose-400 hover:bg-rose-500/10"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            {en ? 'Reset local data' : 'Reset data lokal'}
          </button>
        )}
      </section>

      {showLargeQr && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
          onClick={() => setShowLargeQr(false)}
        >
          <div
            className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-6 max-w-sm w-full flex flex-col items-center gap-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="text-sm font-semibold text-[var(--geo-accent)]">QRIS · Kuli Teyvat</div>
            <div className="bg-white p-4 rounded-xl">
              <QRCodeCanvas value={GEOZEN_QRIS_PAYLOAD} size={260} level="M" includeMargin />
            </div>
            <p className="text-xs text-[var(--geo-muted)] text-center">
              {en
                ? 'Scan using any payment app supporting QRIS.'
                : 'Scan menggunakan aplikasi pembayaran yang mendukung QRIS.'}
            </p>
            <button
              type="button"
              onClick={() => setShowLargeQr(false)}
              className="w-full py-2.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold"
            >
              {en ? 'Close' : 'Tutup'}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
