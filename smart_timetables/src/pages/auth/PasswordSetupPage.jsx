import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams, Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import { KeyRound, CheckCircle2, AlertTriangle, ArrowLeft, ShieldCheck } from 'lucide-react';
import authService from '../../services/authService';
import { getErrorMessage } from '../../api/client';
import { pageVariants } from '../../motion';
import Input from '../../components/common/Input';
import Button from '../../components/common/Button';
import LanguageSwitcher from '../../components/common/LanguageSwitcher';
import { Skeleton } from '../../components/common/Skeleton';

export const PasswordSetupPage = () => {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';
  const { t } = useTranslation();
  const navigate = useNavigate();

  const [checking, setChecking] = useState(true);
  const [tokenInfo, setTokenInfo] = useState(null);
  const [tokenError, setTokenError] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [completed, setCompleted] = useState(false);

  useEffect(() => {
    let active = true;
    const checkToken = async () => {
      if (!token) {
        setTokenError(t('auth.setupMissingToken'));
        setChecking(false);
        return;
      }
      setChecking(true);
      setTokenError('');
      try {
        const res = await authService.validateSetupToken(token);
        if (!active) return;
        if (!res?.valid) {
          setTokenError(t('auth.setupInvalidToken'));
        } else {
          setTokenInfo(res);
        }
      } catch (err) {
        if (!active) return;
        setTokenError(getErrorMessage(err, t('auth.setupInvalidToken')));
      } finally {
        if (active) setChecking(false);
      }
    };
    checkToken();
    return () => {
      active = false;
    };
  }, [token, t]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setFormError('');
    if (password.length < 8) {
      setFormError(t('auth.setupPasswordLength'));
      return;
    }
    if (password !== confirmPassword) {
      setFormError(t('auth.setupPasswordMismatch'));
      return;
    }
    setSubmitting(true);
    try {
      await authService.completePasswordSetup(token, password);
      setCompleted(true);
    } catch (err) {
      setFormError(getErrorMessage(err, t('auth.setupFailed')));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-linear-to-br from-indigo-900 via-slate-900 to-slate-950 flex flex-col justify-center py-12 px-4 sm:px-6 lg:px-8 text-slate-100 relative overflow-hidden">
      <div className="absolute top-4 right-4 z-20">
        <LanguageSwitcher dark />
      </div>

      <motion.div
        variants={pageVariants}
        initial="initial"
        animate="animate"
        className="sm:mx-auto sm:w-full sm:max-w-md"
      >
        <div className="bg-white/95 text-slate-900 py-8 px-6 shadow-2xl rounded-3xl border border-white/20 backdrop-blur-xl sm:px-10 sinhala-tamil-safe">
          <div className="flex items-center gap-3 mb-5">
            <div className="w-11 h-11 rounded-2xl bg-indigo-50 text-indigo-600 flex items-center justify-center border border-indigo-100 shrink-0">
              <KeyRound className="w-5 h-5" />
            </div>
            <div>
              <h1 className="text-xl font-black text-slate-900 tracking-tight">
                {t('auth.setupTitle')}
              </h1>
              <p className="text-xs text-slate-500 mt-0.5">
                {t('auth.setupSubtitle')}
              </p>
            </div>
          </div>

          {checking ? (
            <div className="space-y-4 py-4">
              <Skeleton className="h-12 w-full rounded-xl" />
              <Skeleton className="h-10 w-full rounded-xl" />
              <Skeleton className="h-10 w-full rounded-xl" />
            </div>
          ) : tokenError ? (
            <div className="space-y-4">
              <div className="p-4 rounded-2xl bg-rose-50 border border-rose-200 text-rose-700 text-sm flex items-start gap-3">
                <AlertTriangle className="w-5 h-5 text-rose-500 shrink-0 mt-0.5" />
                <div>
                  <p className="font-bold">{t('auth.setupInvalidTitle')}</p>
                  <p className="text-xs mt-1">{tokenError}</p>
                </div>
              </div>
              <Link
                to="/login"
                className="inline-flex items-center gap-2 text-sm font-semibold text-indigo-600 hover:text-indigo-700"
              >
                <ArrowLeft className="w-4 h-4" />
                {t('auth.backToLogin')}
              </Link>
            </div>
          ) : completed ? (
            <div className="space-y-5">
              <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-200 text-emerald-800 text-sm flex items-start gap-3">
                <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
                <div>
                  <p className="font-bold">{t('auth.setupSuccessTitle')}</p>
                  <p className="text-xs mt-1">{t('auth.setupSuccessDesc', { email: tokenInfo?.email })}</p>
                </div>
              </div>
              <Button
                variant="primary"
                size="lg"
                className="w-full"
                onClick={() => navigate('/login', { state: { prefillEmail: tokenInfo?.email } })}
              >
                {t('auth.proceedToLogin')}
              </Button>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-4">
              <div className="p-3.5 rounded-2xl bg-slate-50 border border-slate-200 text-xs space-y-1">
                <div className="font-bold text-slate-800">
                  {tokenInfo?.schoolName || t('platform.newSchoolAccount')}
                </div>
                <div className="text-slate-600">
                  {tokenInfo?.fullName} • <span className="font-semibold">{tokenInfo?.email}</span>
                </div>
              </div>

              {formError && (
                <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-semibold flex items-center gap-2">
                  <ShieldCheck className="w-4 h-4 text-rose-500 shrink-0" />
                  <span>{formError}</span>
                </div>
              )}

              <Input
                label={t('auth.newPassword')}
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                required
                minLength={8}
                autoFocus
              />

              <Input
                label={t('auth.confirmPassword')}
                type="password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="••••••••"
                required
                minLength={8}
              />

              <Button
                type="submit"
                variant="primary"
                size="lg"
                className="w-full"
                isLoading={submitting}
              >
                {t('auth.activateAccount')}
              </Button>
            </form>
          )}
        </div>
      </motion.div>
    </div>
  );
};

export default PasswordSetupPage;
