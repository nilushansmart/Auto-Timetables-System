import { useState } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAuth } from '../../hooks/useAuth';
import { getDefaultRouteForRole } from '../../context/AuthContext';
import { useToast } from '../../hooks/useToast';
import Input from '../../components/common/Input';
import Button from '../../components/common/Button';
import LanguageSwitcher from '../../components/common/LanguageSwitcher';
import { CalendarDays, ShieldCheck, Sparkles, School, Shield } from 'lucide-react';
import { motion } from 'motion/react';

export const LoginPage = () => {
  const location = useLocation();
  const [email, setEmail] = useState(location.state?.prefillEmail || '');
  const [password, setPassword] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState('');

  const { login } = useAuth();
  const { t } = useTranslation();
  const toast = useToast();
  const navigate = useNavigate();

  const requestedFrom = location.state?.from?.pathname;

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setIsLoading(true);

    try {
      const user = await login(email, password);
      toast.success(t('auth.welcomeBack', { name: user.fullName }));
      const defaultRoute = getDefaultRouteForRole(user.role);
      const isPlatformTarget = requestedFrom?.startsWith('/platform');
      const useRequested =
        requestedFrom &&
        requestedFrom !== '/login' &&
        (user.role === 'PLATFORM_ADMIN' ? isPlatformTarget : !isPlatformTarget);
      navigate(useRequested ? requestedFrom : defaultRoute, { replace: true });
    } catch (err) {
      const msg = err.response?.data?.message || t('auth.invalidCredentials');
      setError(msg);
      toast.error(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const handleFillDemo = () => {
    setEmail('admin@demoschool.lk');
    setPassword('admin123');
    setError('');
  };

  const handleFillPlatformDemo = () => {
    setEmail('platform@smarttimetables.lk');
    setPassword('admin123');
    setError('');
  };

  return (
    <div className="min-h-screen bg-linear-to-br from-indigo-900 via-slate-900 to-slate-950 flex flex-col justify-center py-12 sm:px-6 lg:px-8 text-slate-100 relative overflow-hidden">
      <div className="absolute top-4 right-4 z-20">
        <LanguageSwitcher dark />
      </div>

      <div className="absolute top-0 -left-40 w-96 h-96 bg-indigo-600/20 rounded-full blur-3xl pointer-events-none" />
      <div className="absolute bottom-0 -right-40 w-96 h-96 bg-purple-600/20 rounded-full blur-3xl pointer-events-none" />

      <motion.div
        initial={{ opacity: 0, y: 20 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.3 }}
        className="sm:mx-auto sm:w-full sm:max-w-md px-4 sm:px-0"
      >
        <div className="flex justify-center mb-4">
          <div className="w-14 h-14 rounded-2xl bg-indigo-600 text-white flex items-center justify-center shadow-xl shadow-indigo-500/25 border border-indigo-400/30">
            <CalendarDays className="w-8 h-8" />
          </div>
        </div>
        <h1 className="text-center text-3xl font-black tracking-tight text-white">
          {t('app.name')}
        </h1>
        <p className="mt-2 text-center text-sm text-slate-400">
          {t('app.subtitle')}
        </p>
      </motion.div>

      <motion.div
        initial={{ opacity: 0, scale: 0.95 }}
        animate={{ opacity: 1, scale: 1 }}
        transition={{ duration: 0.3, delay: 0.1 }}
        className="mt-8 sm:mx-auto sm:w-full sm:max-w-md px-4 sm:px-0"
      >
        <div className="bg-white/95 text-slate-900 py-8 px-6 shadow-2xl rounded-3xl border border-white/20 backdrop-blur-xl sm:px-10">
          {error && (
            <div className="mb-5 p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-semibold flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-rose-500 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            <Input
              label={t('auth.email')}
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="e.g. admin@demoschool.lk"
              required
              autoFocus
            />

            <Input
              label={t('auth.password')}
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••"
              required
            />

            <Button
              type="submit"
              variant="primary"
              size="lg"
              className="w-full mt-2"
              isLoading={isLoading}
            >
              {t('auth.signIn')}
            </Button>
          </form>

          <div className="mt-6 pt-6 border-t border-slate-100 space-y-2">
            <div className="text-xs text-slate-500 mb-2 text-center font-medium">
              {t('auth.demoAccess')}
            </div>
            <button
              type="button"
              onClick={handleFillDemo}
              className="w-full flex items-center justify-center gap-2 p-2.5 rounded-xl border border-indigo-200 bg-indigo-50/70 text-indigo-700 hover:bg-indigo-100 text-xs font-bold transition-all cursor-pointer"
            >
              <Sparkles className="w-4 h-4 text-indigo-600" />
              {t('auth.fillAdmin')} (admin@demoschool.lk)
            </button>
            <button
              type="button"
              onClick={handleFillPlatformDemo}
              className="w-full flex items-center justify-center gap-2 p-2.5 rounded-xl border border-purple-200 bg-purple-50/70 text-purple-700 hover:bg-purple-100 text-xs font-bold transition-all cursor-pointer"
            >
              <Shield className="w-4 h-4 text-purple-600" />
              {t('auth.fillPlatformAdmin')} (platform@smarttimetables.lk)
            </button>
          </div>
        </div>

        <div className="mt-6 text-center text-xs text-slate-500 flex items-center justify-center gap-1.5">
          <School className="w-3.5 h-3.5" />
          <span>{t('app.edition')}</span>
        </div>
      </motion.div>
    </div>
  );
};

export default LoginPage;
