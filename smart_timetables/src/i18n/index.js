import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import en from './locales/en.json';
import si from './locales/si.json';
import ta from './locales/ta.json';

const VALID_LANGS = new Set(['en', 'si', 'ta']);

export function normalizeLang(lang) {
  if (!lang || typeof lang !== 'string') return 'en';
  const base = lang.trim().toLowerCase().split('-')[0];
  return VALID_LANGS.has(base) ? base : 'en';
}

export function getSavedUserLanguage(user = null) {
  try {
    const resolvedUser =
      user || JSON.parse(localStorage.getItem('user') || 'null');
    if (resolvedUser?.id) {
      const userLang = localStorage.getItem(`app_lang_user_${resolvedUser.id}`);
      if (userLang) return normalizeLang(userLang);
    }
    const globalLang = localStorage.getItem('app_lang');
    return normalizeLang(globalLang);
  } catch {
    return 'en';
  }
}

export function setLanguageForUser(lang, user = null) {
  const norm = normalizeLang(lang);
  try {
    localStorage.setItem('app_lang', norm);
    const resolvedUser =
      user || JSON.parse(localStorage.getItem('user') || 'null');
    if (resolvedUser?.id) {
      localStorage.setItem(`app_lang_user_${resolvedUser.id}`, norm);
    }
  } catch {
    // Ignore storage errors
  }
  document.documentElement.lang = norm;
  return i18n.changeLanguage(norm);
}

export function getLocalizedSubjectName(subjectOrEntry, lang = i18n.language) {
  if (!subjectOrEntry) return '';
  const norm = normalizeLang(lang);

  // Supports both Subject objects ({ nameEn, nameSi, nameTa }) and normalized/raw TimetableEntry objects
  const sub = subjectOrEntry.lesson?.subject || subjectOrEntry;
  const nameSi = sub.nameSi ?? subjectOrEntry.subjectNameSi;
  const nameTa = sub.nameTa ?? subjectOrEntry.subjectNameTa;
  const nameEn = sub.nameEn ?? subjectOrEntry.subjectNameEn;
  const code = sub.code ?? subjectOrEntry.subjectCode;

  if (norm === 'si' && nameSi && String(nameSi).trim()) return nameSi;
  if (norm === 'ta' && nameTa && String(nameTa).trim()) return nameTa;
  return nameEn || code || '';
}

const initialLang = getSavedUserLanguage();
document.documentElement.lang = initialLang;

i18n.use(initReactI18next).init({
  resources: {
    en: { translation: en },
    si: { translation: si },
    ta: { translation: ta },
  },
  lng: initialLang,
  fallbackLng: 'en',
  interpolation: {
    escapeValue: false,
  },
});

export default i18n;
