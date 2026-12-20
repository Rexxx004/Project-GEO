import React from 'react';
import { Globe, ShieldCheck } from 'lucide-react';
import { LanguageCode } from '../types';
import { GeozenLogoMark } from './GeozenIcons';

interface FirstLaunchSetupProps {
  language: LanguageCode;
  onLanguageChange: (code: LanguageCode) => void;
  onTikTokLogin: () => void;
  onContinue: () => void;
}

export function FirstLaunchSetup({
  language,
  onLanguageChange,
  onTikTokLogin,
  onContinue,
}: FirstLaunchSetupProps) {
  const isEnglish = language === 'en';

  return (
    <div className="min-h-screen bg-[#0B0F16] text-white flex items-center justify-center px-6 py-10">
      <div className="w-full max-w-lg flex flex-col items-center text-center gap-5">
        <GeozenLogoMark className="w-16 h-16" />
        <div>
          <h1 className="text-3xl font-extrabold tracking-tight text-[#E0B15A]">GEOZEN</h1>
          <p className="text-sm font-semibold text-white mt-1">
            {isEnglish ? 'Mobile LIVE Studio' : 'Studio LIVE untuk Android'}
          </p>
        </div>

        <div className="space-y-1.5">
          <h2 className="text-xl font-bold text-white">
            {isEnglish ? 'Welcome to GEOZEN' : 'Selamat datang di GEOZEN'}
          </h2>
          <p className="text-xs text-[#929DB0] max-w-md leading-relaxed">
            {isEnglish
              ? 'Choose your language, then connect your TikTok account to prepare your LIVE workspace.'
              : 'Pilih bahasa, lalu hubungkan akun TikTok untuk menyiapkan ruang kerja LIVE.'}
          </p>
        </div>

        <div className="flex items-center gap-2 p-1 bg-[#171E2A] rounded-lg border border-[#30394A]">
          <button
            type="button"
            onClick={() => onLanguageChange('id')}
            className={`px-4 py-2 text-xs font-semibold rounded-md transition-colors whitespace-nowrap shrink-0 ${
              language === 'id'
                ? 'bg-[#30291D] text-[#E0B15A] border border-[#E0B15A]/40'
                : 'text-[#929DB0] hover:text-white'
            }`}
          >
            Bahasa Indonesia
          </button>
          <button
            type="button"
            onClick={() => onLanguageChange('en')}
            className={`px-4 py-2 text-xs font-semibold rounded-md transition-colors whitespace-nowrap shrink-0 ${
              language === 'en'
                ? 'bg-[#30291D] text-[#E0B15A] border border-[#E0B15A]/40'
                : 'text-[#929DB0] hover:text-white'
            }`}
          >
            English
          </button>
        </div>

        <div className="w-full bg-[#171E2A] rounded-2xl p-5 text-left space-y-3 border border-white/5">
          <h3 className="text-base font-bold text-white">
            {isEnglish ? 'TikTok account' : 'Akun TikTok'}
          </h3>
          <p className="text-xs text-[#929DB0] leading-relaxed">
            {isEnglish
              ? 'Connect your TikTok account securely in your browser. GEOZEN never asks for or stores your TikTok password.'
              : 'Hubungkan akun TikTok dengan aman melalui browser. GEOZEN tidak meminta atau menyimpan password TikTok.'}
          </p>
          <button
            type="button"
            onClick={onTikTokLogin}
            className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl border border-[#30394A] text-sm font-semibold text-[#E0B15A] hover:bg-[#202938] transition-colors"
          >
            <Globe className="w-4 h-4" />
            <span>
              {isEnglish
                ? 'Continue with TikTok in browser'
                : 'Lanjutkan dengan TikTok di browser'}
            </span>
          </button>
        </div>

        <div className="w-full bg-[#171E2A] rounded-2xl p-5 text-left space-y-2.5 border border-white/5">
          <div className="flex items-center gap-2 text-sm font-bold text-white">
            <ShieldCheck className="w-4 h-4 text-[#E0B15A]" />
            <span>{isEnglish ? 'Browser permissions' : 'Izin perangkat / browser'}</span>
          </div>
          <p className="text-xs text-[#929DB0] leading-relaxed">
            {isEnglish
              ? 'Camera: use a camera overlay. Microphone: capture your voice during LIVE. Notifications: show LIVE and capture service status.'
              : 'Kamera: untuk overlay kamera. Mikrofon: menangkap suara saat LIVE. Notifikasi: menampilkan status LIVE dan layanan capture.'}
          </p>
          <p className="text-[11px] text-[#929DB0] leading-relaxed">
            {isEnglish
              ? 'You can continue if you skip an optional permission; the related feature stays unavailable until you allow it in browser settings.'
              : 'Anda tetap bisa lanjut tanpa memberikan semua izin; fitur terkait belum aktif sampai izin diberikan lewat pengaturan browser.'}
          </p>
          <p className="text-[11px] text-[#E0B15A] font-medium">
            {isEnglish
              ? 'Screen recording permission is requested separately when you press Go LIVE.'
              : 'Izin perekaman layar diminta terpisah saat menekan Mulai LIVE.'}
          </p>
        </div>

        <button
          type="button"
          onClick={onContinue}
          className="w-full py-3 px-5 rounded-xl bg-[#E0B15A] text-[#17130D] font-bold text-sm hover:bg-[#F3D18A] transition-colors"
        >
          {isEnglish ? 'Continue and review permissions' : 'Lanjutkan & atur izin'}
        </button>

        <p className="text-[11px] text-[#929DB0] max-w-md">
          {isEnglish
            ? 'TikTok login opens in your browser. Publishing and LIVE features still depend on official TikTok approval.'
            : 'Login TikTok dibuka melalui browser. Akses publikasi dan fitur LIVE tetap mengikuti izin resmi TikTok.'}
        </p>
      </div>
    </div>
  );
}
