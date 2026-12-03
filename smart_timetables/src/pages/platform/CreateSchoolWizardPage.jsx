import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  ArrowLeft,
  ArrowRight,
  Check,
  CheckCircle2,
  Copy,
  ExternalLink,
  Layers,
  ShieldCheck,
  Sparkles,
  BookOpen,
  Clock,
  Users,
} from 'lucide-react';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import {
  MOTION_DURATION,
  MOTION_EASE,
  pageVariants,
  stepSlideVariants,
  interactiveCardMotion,
} from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';
import { SCHOOL_TYPES, SCHOOL_TYPE_LABELS, formatCurrencyLkr } from './platformUtils';

const TOTAL_STEPS = 5;

export const CreateSchoolWizardPage = () => {
  const { t } = useTranslation();
  const toast = useToast();
  const navigate = useNavigate();

  const [step, setStep] = useState(1);
  const [direction, setDirection] = useState(1);

  const [templates, setTemplates] = useState([]);
  const [plans, setPlans] = useState([]);
  const [loadingCatalog, setLoadingCatalog] = useState(true);
  const [catalogError, setCatalogError] = useState('');

  const [form, setForm] = useState({
    name: '',
    censusNo: '',
    type: 'GOV_1AB',
    province: '',
    zone: '',
    district: '',
    timezone: 'Asia/Colombo',
    templateCode: '',
    planCode: 'FREE_TRIAL',
    trialDays: '30',
    adminFullName: '',
    adminEmail: '',
  });
  const [templateManuallyPicked, setTemplateManuallyPicked] = useState(false);
  const [stepErrors, setStepErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState('');
  const [createdResult, setCreatedResult] = useState(null);

  const loadCatalog = async () => {
    setLoadingCatalog(true);
    setCatalogError('');
    try {
      const [tmplList, planList] = await Promise.all([
        platformService.listTemplates(),
        platformService.listPlans(),
      ]);
      setTemplates(tmplList || []);
      setPlans(planList || []);
      if (tmplList?.length) {
        const match = tmplList.find((item) => item.schoolType === 'GOV_1AB') || tmplList[0];
        setForm((prev) => ({
          ...prev,
          templateCode: prev.templateCode || match.code,
        }));
      }
      if (planList?.length) {
        const trial = planList.find((p) => p.code === 'FREE_TRIAL') || planList[0];
        setForm((prev) => ({ ...prev, planCode: prev.planCode || trial.code }));
      }
    } catch (err) {
      setCatalogError(getErrorMessage(err));
    } finally {
      setLoadingCatalog(false);
    }
  };

  useEffect(() => {
    let active = true;
    Promise.all([platformService.listTemplates(), platformService.listPlans()])
      .then(([tmplList, planList]) => {
        if (!active) return;
        setTemplates(tmplList || []);
        setPlans(planList || []);
        const match = tmplList?.find((item) => item.schoolType === 'GOV_1AB') || tmplList?.[0];
        const trial = planList?.find((p) => p.code === 'FREE_TRIAL') || planList?.[0];
        setForm((prev) => ({
          ...prev,
          templateCode: prev.templateCode || match?.code || '',
          planCode: prev.planCode || trial?.code || 'FREE_TRIAL',
        }));
        setCatalogError('');
      })
      .catch((err) => {
        if (active) setCatalogError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoadingCatalog(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const handleFieldChange = (field, value) => {
    setForm((prev) => {
      const next = { ...prev, [field]: value };
      if (field === 'type' && !templateManuallyPicked && templates.length) {
        const matched = templates.find((tmpl) => tmpl.schoolType === value);
        if (matched) {
          next.templateCode = matched.code;
        }
      }
      return next;
    });
    setStepErrors((prev) => ({ ...prev, [field]: '' }));
  };

  const selectedTemplate = useMemo(
    () => templates.find((item) => item.code === form.templateCode) || null,
    [templates, form.templateCode]
  );

  const selectedPlan = useMemo(
    () => plans.find((item) => item.code === form.planCode) || null,
    [plans, form.planCode]
  );

  const validateCurrentStep = (targetStep = step) => {
    const errors = {};
    if (targetStep === 1) {
      if (!form.name.trim()) {
        errors.name = t('platform.validationRequired', { field: t('platform.schoolName') });
      }
      if (!form.type) {
        errors.type = t('platform.validationRequired', { field: t('platform.schoolType') });
      }
    } else if (targetStep === 2) {
      if (!form.templateCode) {
        errors.templateCode = t('platform.validationRequired', { field: t('platform.stepTemplate') });
      }
    } else if (targetStep === 3) {
      if (!form.planCode) {
        errors.planCode = t('platform.validationRequired', { field: t('platform.stepPlan') });
      }
      if (form.planCode === 'FREE_TRIAL') {
        const days = Number(form.trialDays);
        if (!Number.isFinite(days) || days < 1) {
          errors.trialDays = t('platform.validationRequired', { field: t('platform.trialDays') });
        }
      }
    } else if (targetStep === 4) {
      if (!form.adminFullName.trim()) {
        errors.adminFullName = t('platform.validationRequired', { field: t('platform.adminFullName') });
      }
      const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
      if (!form.adminEmail.trim() || !emailRegex.test(form.adminEmail.trim())) {
        errors.adminEmail = t('platform.validationEmail');
      }
    }
    setStepErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const handleNext = () => {
    if (!validateCurrentStep(step)) return;
    setDirection(1);
    setStep((s) => Math.min(TOTAL_STEPS, s + 1));
  };

  const handleBack = () => {
    setDirection(-1);
    setStep((s) => Math.max(1, s - 1));
  };

  const handleSubmit = async () => {
    setSubmitting(true);
    setSubmitError('');
    try {
      const payload = {
        name: form.name.trim(),
        censusNo: form.censusNo.trim() || null,
        type: form.type,
        province: form.province.trim() || null,
        zone: form.zone.trim() || null,
        district: form.district.trim() || null,
        timezone: form.timezone.trim() || 'Asia/Colombo',
        templateCode: form.templateCode,
        planCode: form.planCode,
        trialDays: form.planCode === 'FREE_TRIAL' ? Number(form.trialDays) || 30 : null,
        adminFullName: form.adminFullName.trim(),
        adminEmail: form.adminEmail.trim().toLowerCase(),
      };
      const result = await platformService.createSchool(payload);
      setCreatedResult(result);
      toast.success(t('platform.onboardingCompleteTitle'));
    } catch (err) {
      const msg = getErrorMessage(err);
      setSubmitError(msg);
      toast.error(msg);
    } finally {
      setSubmitting(false);
    }
  };

  const handleCopySetupLink = async () => {
    if (!createdResult?.passwordSetupUrl) return;
    const fullUrl = `${window.location.origin}${createdResult.passwordSetupUrl}`;
    try {
      await navigator.clipboard.writeText(fullUrl);
      toast.success(t('platform.copied'));
    } catch {
      toast.info(fullUrl);
    }
  };

  const stepsMeta = [
    { num: 1, label: t('platform.stepDetails') },
    { num: 2, label: t('platform.stepTemplate') },
    { num: 3, label: t('platform.stepPlan') },
    { num: 4, label: t('platform.stepAdmin') },
    { num: 5, label: t('platform.stepSummary') },
  ];

  const progressRatio = step / TOTAL_STEPS;

  if (createdResult) {
    return (
      <motion.div variants={pageVariants} initial="initial" animate="animate" className="max-w-3xl mx-auto sinhala-tamil-safe">
        <div className="bg-white rounded-3xl border border-slate-200 p-8 shadow-sm space-y-6">
          <div className="flex items-start gap-4">
            <div className="w-12 h-12 rounded-2xl bg-emerald-100 text-emerald-600 flex items-center justify-center shrink-0">
              <CheckCircle2 className="w-6 h-6" />
            </div>
            <div>
              <h1 className="text-2xl font-black text-slate-900">
                {t('platform.onboardingCompleteTitle')}
              </h1>
              <p className="text-sm text-slate-600 mt-1">
                {t('platform.onboardingCompleteDesc', {
                  name: createdResult.school?.name,
                  template: createdResult.templateCodeApplied,
                })}
              </p>
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
            {[
              { label: t('platform.provisionedSlots'), val: createdResult.timeSlotsCreated },
              { label: t('platform.provisionedGrades'), val: createdResult.gradesCreated },
              { label: t('platform.provisionedStreams'), val: createdResult.streamsCreated },
              { label: t('platform.provisionedSubjects'), val: createdResult.subjectsCreated },
              { label: t('platform.provisionedConstraints'), val: createdResult.constraintConfigsCreated },
            ].map((stat) => (
              <div key={stat.label} className="rounded-2xl border border-slate-200 bg-slate-50 p-3 text-center">
                <div className="text-xl font-black text-indigo-700">{stat.val}</div>
                <div className="text-[11px] font-semibold text-slate-500 mt-0.5">{stat.label}</div>
              </div>
            ))}
          </div>

          <div className="rounded-2xl border border-indigo-200 bg-indigo-50/70 p-4 space-y-3">
            <div className="text-xs font-bold uppercase tracking-wider text-indigo-800">
              {t('platform.adminEmail')}: {createdResult.adminEmail}
            </div>
            <div className="text-xs font-mono bg-white rounded-xl border border-indigo-200 px-3 py-2 text-slate-800 break-all">
              {`${window.location.origin}${createdResult.passwordSetupUrl}`}
            </div>
            <div className="flex flex-wrap gap-2.5">
              <Button variant="outline" size="sm" onClick={handleCopySetupLink}>
                <Copy className="w-3.5 h-3.5 mr-1.5" />
                {t('platform.copySetupLink')}
              </Button>
              <Button
                variant="primary"
                size="sm"
                onClick={() => window.open(createdResult.passwordSetupUrl, '_blank', 'noopener')}
              >
                <ExternalLink className="w-3.5 h-3.5 mr-1.5" />
                {t('platform.openSetupPage')}
              </Button>
            </div>
          </div>

          <div className="flex flex-wrap justify-between gap-3 pt-2 border-t border-slate-100">
            <Button
              variant="outline"
              onClick={() => {
                setCreatedResult(null);
                setStep(1);
                setForm({
                  name: '',
                  censusNo: '',
                  type: 'GOV_1AB',
                  province: '',
                  zone: '',
                  district: '',
                  timezone: 'Asia/Colombo',
                  templateCode: templates[0]?.code || '',
                  planCode: 'FREE_TRIAL',
                  trialDays: '30',
                  adminFullName: '',
                  adminEmail: '',
                });
              }}
            >
              {t('platform.createAnother')}
            </Button>
            <Button
              variant="primary"
              onClick={() => navigate(`/platform/schools/${createdResult.school?.id}`)}
            >
              {t('platform.goToSchoolDetail')}
            </Button>
          </div>
        </div>
      </motion.div>
    );
  }

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="max-w-4xl mx-auto sinhala-tamil-safe">
      <PageHeader
        title={t('platform.wizardTitle')}
        subtitle={t('platform.wizardSubtitle')}
      >
        <Button variant="outline" size="md" onClick={() => navigate('/platform/schools')}>
          <ArrowLeft className="w-4 h-4 mr-1.5" />
          {t('nav.platformSchools')}
        </Button>
      </PageHeader>

      {catalogError && (
        <div className="mb-6">
          <ErrorAlert message={catalogError} onRetry={loadCatalog} />
        </div>
      )}

      {/* Animated Progress Bar + Stepper */}
      <div className="bg-white rounded-2xl border border-slate-200 p-5 mb-6 shadow-xs">
        <div className="flex items-center justify-between gap-2 mb-3 overflow-x-auto pb-1">
          {stepsMeta.map((item) => {
            const active = item.num === step;
            const done = item.num < step;
            return (
              <div key={item.num} className="flex items-center gap-2 shrink-0">
                <div
                  className={`w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold transition-colors ${
                    done
                      ? 'bg-emerald-600 text-white'
                      : active
                        ? 'bg-indigo-600 text-white'
                        : 'bg-slate-100 text-slate-500'
                  }`}
                >
                  {done ? <Check className="w-3.5 h-3.5" /> : item.num}
                </div>
                <span
                  className={`text-xs font-semibold ${
                    active ? 'text-indigo-700' : done ? 'text-slate-800' : 'text-slate-400'
                  }`}
                >
                  {item.label}
                </span>
              </div>
            );
          })}
        </div>

        <div
          role="progressbar"
          aria-valuenow={step}
          aria-valuemin={1}
          aria-valuemax={TOTAL_STEPS}
          aria-label="School onboarding progress"
          className="h-2 w-full rounded-full bg-slate-100 overflow-hidden"
        >
          <motion.div
            initial={{ scaleX: 1 / TOTAL_STEPS }}
            animate={{ scaleX: progressRatio }}
            transition={{ duration: MOTION_DURATION.normal, ease: MOTION_EASE }}
            style={{ transformOrigin: 'left' }}
            className="h-full w-full bg-indigo-600 rounded-full"
          />
        </div>
      </div>

      {/* Step Content */}
      <div className="bg-white rounded-3xl border border-slate-200 p-6 sm:p-8 shadow-xs overflow-hidden">
        {submitError && (
          <div className="mb-5">
            <ErrorAlert message={submitError} />
          </div>
        )}

        <AnimatePresence mode="wait" custom={direction}>
          <motion.div
            key={step}
            custom={direction}
            variants={stepSlideVariants}
            initial="enter"
            animate="center"
            exit="exit"
          >
            {step === 1 && (
              <div className="space-y-4">
                <h2 className="text-lg font-bold text-slate-900">{t('platform.stepDetails')}</h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <Input
                    label={t('platform.schoolName')}
                    value={form.name}
                    onChange={(e) => handleFieldChange('name', e.target.value)}
                    error={stepErrors.name}
                    placeholder="e.g. Ananda Balika Vidyalaya"
                    required
                  />
                  <Input
                    label={t('platform.censusNo')}
                    value={form.censusNo}
                    onChange={(e) => handleFieldChange('censusNo', e.target.value)}
                    placeholder="e.g. CEN-2026-102"
                  />
                  <Select
                    label={t('platform.schoolType')}
                    value={form.type}
                    onChange={(e) => handleFieldChange('type', e.target.value)}
                    options={SCHOOL_TYPES.map((st) => ({
                      value: st,
                      label: SCHOOL_TYPE_LABELS[st] || st,
                    }))}
                    error={stepErrors.type}
                    required
                  />
                  <Input
                    label={t('platform.province')}
                    value={form.province}
                    onChange={(e) => handleFieldChange('province', e.target.value)}
                    placeholder="e.g. Western"
                  />
                  <Input
                    label={t('platform.zone')}
                    value={form.zone}
                    onChange={(e) => handleFieldChange('zone', e.target.value)}
                    placeholder="e.g. Colombo"
                  />
                  <Input
                    label={t('platform.district')}
                    value={form.district}
                    onChange={(e) => handleFieldChange('district', e.target.value)}
                    placeholder="e.g. Colombo"
                  />
                  <Input
                    label={t('platform.timezone')}
                    value={form.timezone}
                    onChange={(e) => handleFieldChange('timezone', e.target.value)}
                    placeholder="Asia/Colombo"
                  />
                </div>
              </div>
            )}

            {step === 2 && (
              <div className="space-y-4">
                <div>
                  <h2 className="text-lg font-bold text-slate-900">{t('platform.stepTemplate')}</h2>
                  <p className="text-sm text-slate-500 mt-1">{t('platform.templateHint')}</p>
                </div>
                {stepErrors.templateCode && (
                  <p className="text-xs font-semibold text-rose-600">{stepErrors.templateCode}</p>
                )}
                {loadingCatalog ? (
                  <CardGridSkeleton cards={3} />
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {templates.map((tmpl) => {
                      const selected = form.templateCode === tmpl.code;
                      return (
                        <motion.button
                          key={tmpl.code}
                          type="button"
                          onClick={() => {
                            setTemplateManuallyPicked(true);
                            handleFieldChange('templateCode', tmpl.code);
                          }}
                          {...interactiveCardMotion}
                          aria-pressed={selected}
                          className={`text-left rounded-2xl border p-5 transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer ${
                            selected
                              ? 'border-indigo-500 bg-indigo-50/50 ring-2 ring-indigo-100'
                              : 'border-slate-200 bg-white hover:border-slate-300'
                          }`}
                        >
                          <div className="flex items-start justify-between gap-2 mb-2">
                            <div>
                              <div className="font-bold text-slate-900 text-sm">{tmpl.name}</div>
                              <div className="text-xs text-slate-500 mt-0.5">{tmpl.code}</div>
                            </div>
                            <Badge variant={selected ? 'indigo' : 'slate'} size="sm">
                              {SCHOOL_TYPE_LABELS[tmpl.schoolType] || tmpl.schoolType}
                            </Badge>
                          </div>

                          <p className="text-xs text-slate-600 mb-3 line-clamp-2">
                            {tmpl.description}
                          </p>

                          <div className="flex flex-wrap gap-2 text-[11px] font-semibold text-slate-700">
                            <span className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-slate-100">
                              <Clock className="w-3 h-3 text-indigo-600" />
                              {t('platform.periodsPerDay', { count: tmpl.periodsPerDay || 8 })}
                            </span>
                            <span className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-slate-100">
                              <Layers className="w-3 h-3 text-emerald-600" />
                              {tmpl.gradesSummary || 'Grades 1–13'}
                            </span>
                            <span className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-slate-100">
                              <BookOpen className="w-3 h-3 text-purple-600" />
                              {t('platform.subjectsCount', { count: tmpl.subjectsCount || 0 })}
                            </span>
                          </div>

                          <div className="mt-3 pt-2.5 border-t border-slate-100 text-[11px] text-slate-500 space-y-0.5">
                            <div>
                              <span className="font-semibold text-slate-700">{t('platform.mediumsLabel')}: </span>
                              {tmpl.mediums?.length ? tmpl.mediums.join(', ') : 'SI, TA, EN'}
                            </div>
                            <div>
                              <span className="font-semibold text-slate-700">{t('platform.streamsLabel')}: </span>
                              {tmpl.streams?.length ? tmpl.streams.join(', ') : t('platform.noStreams')}
                            </div>
                          </div>
                        </motion.button>
                      );
                    })}
                  </div>
                )}
              </div>
            )}

            {step === 3 && (
              <div className="space-y-4">
                <h2 className="text-lg font-bold text-slate-900">{t('platform.stepPlan')}</h2>
                {loadingCatalog ? (
                  <CardGridSkeleton cards={3} />
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                    {plans.map((plan) => {
                      const selected = form.planCode === plan.code;
                      return (
                        <motion.button
                          key={plan.code}
                          type="button"
                          onClick={() => handleFieldChange('planCode', plan.code)}
                          {...interactiveCardMotion}
                          aria-pressed={selected}
                          className={`text-left rounded-2xl border p-5 transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer ${
                            selected
                              ? 'border-indigo-500 bg-indigo-50/50 ring-2 ring-indigo-100'
                              : 'border-slate-200 bg-white hover:border-slate-300'
                          }`}
                        >
                          <div className="flex items-center justify-between gap-2 mb-2">
                            <span className="font-bold text-slate-900">{plan.name}</span>
                            <Badge variant={selected ? 'indigo' : 'slate'} size="sm">
                              {plan.billingCycle}
                            </Badge>
                          </div>
                          <div className="text-lg font-black text-indigo-700 mb-2">
                            {formatCurrencyLkr(plan.priceLkr)}
                          </div>
                          <p className="text-xs text-slate-600 mb-3">{plan.description}</p>
                          <div className="text-xs text-slate-500 space-y-1">
                            <div>Max {t('platform.teachers')}: <strong>{plan.maxTeachers}</strong></div>
                            <div>Max {t('platform.classes')}: <strong>{plan.maxClasses}</strong></div>
                          </div>
                        </motion.button>
                      );
                    })}
                  </div>
                )}

                {form.planCode === 'FREE_TRIAL' && (
                  <div className="max-w-xs pt-2">
                    <Input
                      label={t('platform.trialDays')}
                      type="number"
                      min={1}
                      max={365}
                      value={form.trialDays}
                      onChange={(e) => handleFieldChange('trialDays', e.target.value)}
                      error={stepErrors.trialDays}
                    />
                  </div>
                )}
              </div>
            )}

            {step === 4 && (
              <div className="space-y-4">
                <h2 className="text-lg font-bold text-slate-900">{t('platform.stepAdmin')}</h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <Input
                    label={t('platform.adminFullName')}
                    value={form.adminFullName}
                    onChange={(e) => handleFieldChange('adminFullName', e.target.value)}
                    error={stepErrors.adminFullName}
                    placeholder="e.g. Principal Sanduni Perera"
                    required
                  />
                  <Input
                    label={t('platform.adminEmail')}
                    type="email"
                    value={form.adminEmail}
                    onChange={(e) => handleFieldChange('adminEmail', e.target.value)}
                    error={stepErrors.adminEmail}
                    placeholder="e.g. principal@school.lk"
                    required
                  />
                </div>
                <div className="rounded-2xl border border-indigo-100 bg-indigo-50/70 p-4 text-xs text-indigo-800 flex items-start gap-2.5">
                  <ShieldCheck className="w-4 h-4 text-indigo-600 shrink-0 mt-0.5" />
                  <span>{t('platform.adminLinkNote')}</span>
                </div>
              </div>
            )}

            {step === 5 && (
              <div className="space-y-5">
                <h2 className="text-lg font-bold text-slate-900">{t('platform.stepSummary')}</h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-sm">
                  <div className="rounded-2xl border border-slate-200 bg-slate-50/70 p-4 space-y-1.5">
                    <div className="text-xs font-bold uppercase tracking-wider text-slate-400">
                      {t('platform.stepDetails')}
                    </div>
                    <div className="font-bold text-slate-900">{form.name}</div>
                    <div className="text-xs text-slate-600">
                      {SCHOOL_TYPE_LABELS[form.type] || form.type}
                      {form.censusNo ? ` • ${form.censusNo}` : ''}
                    </div>
                    <div className="text-xs text-slate-600">
                      {[form.zone, form.district, form.province].filter(Boolean).join(', ') || '—'}
                    </div>
                  </div>

                  <div className="rounded-2xl border border-slate-200 bg-slate-50/70 p-4 space-y-1.5">
                    <div className="text-xs font-bold uppercase tracking-wider text-slate-400">
                      {t('platform.stepTemplate')} & {t('platform.stepPlan')}
                    </div>
                    <div className="font-bold text-slate-900 flex items-center gap-1.5">
                      <Sparkles className="w-4 h-4 text-indigo-600" />
                      {selectedTemplate?.name || form.templateCode}
                    </div>
                    <div className="text-xs text-slate-600">
                      {selectedPlan?.name || form.planCode} ({formatCurrencyLkr(selectedPlan?.priceLkr)})
                    </div>
                    <div className="text-xs text-slate-600 flex items-center gap-1.5">
                      <Users className="w-3.5 h-3.5 text-slate-400" />
                      {form.adminFullName} ({form.adminEmail})
                    </div>
                  </div>
                </div>
              </div>
            )}
          </motion.div>
        </AnimatePresence>

        <div className="flex items-center justify-between gap-3 mt-8 pt-5 border-t border-slate-100">
          <Button
            variant="outline"
            onClick={handleBack}
            disabled={step === 1 || submitting}
          >
            <ArrowLeft className="w-4 h-4 mr-1.5" />
            {t('platform.prevStep')}
          </Button>

          {step < TOTAL_STEPS ? (
            <Button variant="primary" onClick={handleNext}>
              {t('platform.nextStep')}
              <ArrowRight className="w-4 h-4 ml-1.5" />
            </Button>
          ) : (
            <Button variant="primary" onClick={handleSubmit} isLoading={submitting}>
              {t('platform.submitCreateSchool')}
            </Button>
          )}
        </div>
      </div>
    </motion.div>
  );
};

export default CreateSchoolWizardPage;
