import { useTranslation } from 'react-i18next';
import { Globe } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { normalizeLang, setLanguageForUser } from '../../i18n';

const LANG_OPTIONS = [
  { code: 'en', label: 'EN', fullName: 'English' },
  { code: 'si', label: 'සිං', fullName: 'සිංහල' },
  { code: 'ta', label: 'தமி', fullName: 'தமிழ்' },
];

export const LanguageSwitcher = ({ compact = false, dark = false }) => {
  const { i18n, t } = useTranslation();
  const auth = useAuth();
  const currentLang = normalizeLang(i18n.language);

  const handleSelect = (code) => {
    setLanguageForUser(code, auth?.user || null);
  };

  return (
    <div
      role="group"
      aria-label={t('common.language')}
      className={`inline-flex items-center rounded-xl border p-0.5 ${
        dark
          ? 'border-white/20 bg-white/10 text-white'
          : 'border-slate-200 bg-slate-100/80 text-slate-700'
      }`}
    >
      {!compact && (
        <Globe
          className={`w-3.5 h-3.5 mx-1.5 shrink-0 ${dark ? 'text-indigo-200' : 'text-slate-400'}`}
          aria-hidden="true"
        />
      )}
      {LANG_OPTIONS.map((opt) => {
        const active = currentLang === opt.code;
        return (
          <button
            key={opt.code}
            type="button"
            onClick={() => handleSelect(opt.code)}
            aria-pressed={active}
            title={opt.fullName}
            className={`px-2 py-1 text-xs font-bold rounded-lg transition-all cursor-pointer ${
              active
                ? dark
                  ? 'bg-white text-indigo-900 shadow-xs'
                  : 'bg-white text-indigo-700 shadow-xs'
                : dark
                ? 'text-slate-200 hover:bg-white/10'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            {compact ? opt.label : opt.fullName}
          </button>
        );
      })}
    </div>
  );
};

export default LanguageSwitcher;
