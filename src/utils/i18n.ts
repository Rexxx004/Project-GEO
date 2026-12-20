import type { AppTab, Language } from '../types/geozen';

export function getNavLabel(tab: AppTab, language: Language): string {
  if (language === 'en') {
    switch (tab) {
      case 'Studio':
        return 'Studio';
      case 'Editor':
        return 'Editor';
      case 'Output':
        return 'Output';
      case 'Songs':
        return 'Music';
      case 'Account Management':
        return 'Account';
      case 'Settings':
        return 'Settings';
    }
  }
  switch (tab) {
    case 'Studio':
      return 'Home';
    case 'Editor':
      return 'Editor';
    case 'Output':
      return 'Output';
    case 'Songs':
      return 'Musik';
    case 'Account Management':
      return 'Akun';
    case 'Settings':
      return 'Setelan';
  }
}

export function t(language: Language, idText: string, enText: string): string {
  return language === 'en' ? enText : idText;
}
