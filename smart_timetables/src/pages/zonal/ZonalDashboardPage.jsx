import { Suspense, lazy, useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  Building2,
  Users,
  CheckCircle2,
  AlertTriangle,
  Download,
  RefreshCw,
  ShieldCheck,
  Clock,
} from 'lucide-react';
import zonalService from '../../services/zonalService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import { pageVariants, cardStaggerVariants, cardItemVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import CountUpNumber from '../../components/common/CountUpNumber';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';
import ZonalSchoolDetailDrawer from './ZonalSchoolDetailDrawer';

const ZonalChartsPanel = lazy(() => import('./ZonalChartsPanel'));

const STATUS_STYLE = {
  PUBLISHED: {
    badge: 'success',
    card: 'border-emerald-200 bg-emerald-50/40 hover:border-emerald-300',
    dot: 'bg-emerald-500',
  },
  DRAFT: {
    badge: 'warning',
    card: 'border-amber-200 bg-amber-50/40 hover:border-amber-300',
    dot: 'bg-amber-500',
  },
  NONE: {
    badge: 'danger',
    card: 'border-rose-200 bg-rose-50/40 hover:border-rose-300',
    dot: 'bg-rose-500',
  },
};

const ZonalDashboardPage = () => {
  const { t } = useTranslation();
  const toast = useToast();

  const [dashboard, setDashboard] = useState(null);
  const [comparison, setComparison] = useState(null);
  const [groupBy, setGroupBy] = useState('zone');
  const [loading, setLoading] = useState(true);
  const [loadingComparison, setLoadingComparison] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);
  const [selectedSchool, setSelectedSchool] = useState(null);

  useEffect(() => {
    let active = true;
    Promise.all([
      zonalService.getDashboard(),
      zonalService.compareSchools(groupBy),
    ])
      .then(([dashData, compareData]) => {
        if (!active) return;
        setDashboard(dashData || null);
        setComparison(compareData || null);
        setError(null);
      })
      .catch((err) => {
        if (!active) return;
        setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) {
          setLoading(false);
          setLoadingComparison(false);
        }
      });

    return () => {
      active = false;
    };
  }, [groupBy, refreshTick]);

  const handleGroupByChange = (nextGroupBy) => {
    if (nextGroupBy === groupBy) return;
    setLoadingComparison(true);
    setGroupBy(nextGroupBy);
  };

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const handleExportCsv = async () => {
    setExporting(true);
    try {
      await zonalService.exportCsv({}, 'zonal-overview-aggregates.csv');
      toast.success(t('zonal.exportSuccess'));
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setExporting(false);
    }
  };

  const schools = dashboard?.schools || [];
  const groups = comparison?.groups || dashboard?.byZone || [];

  const getStatusLabel = (status) => {
    if (status === 'PUBLISHED') return t('zonal.statusPublished');
    if (status === 'DRAFT') return t('zonal.statusDraft');
    return t('zonal.statusNone');
  };

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="space-y-6"
    >
      <PageHeader
        title={t('zonal.overviewTitle')}
        subtitle={t('zonal.overviewSubtitle')}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-indigo-50 text-indigo-700 border border-indigo-200 text-xs font-semibold">
              <ShieldCheck className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{t('zonal.readOnlyBadge')}</span>
            </span>
            <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
              {t('common.refresh')}
            </Button>
            <Button
              variant="primary"
              icon={Download}
              onClick={handleExportCsv}
              isLoading={exporting}
            >
              {t('zonal.exportCsv')}
            </Button>
          </div>
        }
      />

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      {loading ? (
        <div className="space-y-6">
          <CardGridSkeleton count={4} columns={4} />
          <CardGridSkeleton count={6} columns={3} />
        </div>
      ) : dashboard ? (
        <div className="space-y-6">
          {/* Animated KPI Stat Cards */}
          <motion.div
            variants={cardStaggerVariants}
            initial="initial"
            animate="animate"
            className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4"
          >
            <motion.div
              variants={cardItemVariants}
              className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3.5"
            >
              <div className="w-11 h-11 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center shrink-0">
                <Building2 className="w-5 h-5" aria-hidden="true" />
              </div>
              <div className="min-w-0">
                <div className="text-xs font-medium text-slate-500">{t('zonal.totalSchools')}</div>
                <div className="text-2xl font-bold text-slate-900">
                  <CountUpNumber value={dashboard.totalSchools} />
                </div>
                <div className="text-[11px] text-slate-500 mt-0.5 truncate">
                  {dashboard.schoolsDraftOnly} {t('zonal.statusDraft')} · {dashboard.schoolsNoTimetable}{' '}
                  {t('zonal.statusNone')}
                </div>
              </div>
            </motion.div>

            <motion.div
              variants={cardItemVariants}
              className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3.5"
            >
              <div className="w-11 h-11 rounded-xl bg-sky-50 text-sky-600 flex items-center justify-center shrink-0">
                <Users className="w-5 h-5" aria-hidden="true" />
              </div>
              <div className="min-w-0">
                <div className="text-xs font-medium text-slate-500">{t('zonal.totalTeachers')}</div>
                <div className="text-2xl font-bold text-slate-900">
                  <CountUpNumber value={dashboard.totalTeachers} />
                </div>
                <div className="text-[11px] text-slate-500 mt-0.5 truncate">
                  {dashboard.totalClasses} {t('zonal.classesCount')} ·{' '}
                  {Number(dashboard.averageTeacherLoad || 0).toFixed(1)} {t('zonal.avgLoadLabel')}
                </div>
              </div>
            </motion.div>

            <motion.div
              variants={cardItemVariants}
              className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3.5"
            >
              <div className="w-11 h-11 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center shrink-0">
                <CheckCircle2 className="w-5 h-5" aria-hidden="true" />
              </div>
              <div className="min-w-0">
                <div className="text-xs font-medium text-slate-500">
                  {t('zonal.publishedTimetables')}
                </div>
                <div className="text-2xl font-bold text-emerald-700">
                  <CountUpNumber value={dashboard.schoolsPublished} />
                  <span className="text-sm font-medium text-slate-400 ml-1">
                    / {dashboard.totalSchools}
                  </span>
                </div>
                <div className="text-[11px] text-slate-500 mt-0.5 flex items-center gap-1 truncate">
                  <Clock className="w-3 h-3 shrink-0" aria-hidden="true" />
                  <span>
                    {dashboard.latestActivityAt
                      ? new Date(dashboard.latestActivityAt).toLocaleDateString()
                      : t('platform.never')}
                  </span>
                </div>
              </div>
            </motion.div>

            <motion.div
              variants={cardItemVariants}
              className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3.5"
            >
              <div className="w-11 h-11 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
                <AlertTriangle className="w-5 h-5" aria-hidden="true" />
              </div>
              <div className="min-w-0">
                <div className="text-xs font-medium text-slate-500">
                  {t('zonal.attentionItems')}
                </div>
                <div className="text-2xl font-bold text-slate-900">
                  <CountUpNumber value={dashboard.totalSubjectCoverageGaps} />
                  <span className="text-sm font-semibold text-amber-700 ml-2">
                    (<CountUpNumber value={dashboard.totalSubstitutions} /> {t('zonal.substitutionsCount')})
                  </span>
                </div>
                <div className="text-[11px] text-slate-500 mt-0.5 truncate">
                  {dashboard.totalTeachersWithNoLessons} {t('zonal.noLessonTeachers')}
                </div>
              </div>
            </motion.div>
          </motion.div>

          {/* Map-Free School Timetable Status Board */}
          <section className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-bold text-slate-900">{t('zonal.statusBoardTitle')}</h2>
                <p className="text-xs text-slate-500 mt-0.5">{t('zonal.statusBoardSubtitle')}</p>
              </div>
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <Badge variant="success">{t('zonal.statusPublished')}: {dashboard.schoolsPublished}</Badge>
                <Badge variant="warning">{t('zonal.statusDraft')}: {dashboard.schoolsDraftOnly}</Badge>
                <Badge variant="danger">{t('zonal.statusNone')}: {dashboard.schoolsNoTimetable}</Badge>
              </div>
            </div>

            {schools.length === 0 ? (
              <EmptyState
                icon={Building2}
                title={t('zonal.noSchoolsTitle')}
                description={t('zonal.noSchoolsDesc')}
              />
            ) : (
              <motion.div
                variants={cardStaggerVariants}
                initial="initial"
                animate="animate"
                className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-3"
              >
                {schools.map((school) => {
                  const style = STATUS_STYLE[school.timetableStatus] || STATUS_STYLE.NONE;
                  return (
                    <motion.button
                      key={school.schoolId}
                      type="button"
                      variants={cardItemVariants}
                      onClick={() => setSelectedSchool(school)}
                      className={`text-left rounded-xl border p-3.5 transition-colors cursor-pointer focus:outline-none focus:ring-2 focus:ring-indigo-500 ${style.card}`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <div className="text-sm font-bold text-slate-900 truncate">
                            {school.schoolName}
                          </div>
                          <div className="text-[11px] text-slate-600 truncate mt-0.5">
                            {[school.zone, school.schoolType].filter(Boolean).join(' · ') || '—'}
                          </div>
                        </div>
                        <span
                          className={`w-2.5 h-2.5 rounded-full shrink-0 mt-1.5 ${style.dot}`}
                          aria-hidden="true"
                        />
                      </div>

                      <div className="mt-3 flex items-center justify-between gap-2 text-xs">
                        <Badge variant={style.badge}>{getStatusLabel(school.timetableStatus)}</Badge>
                        <span className="text-slate-600 font-medium tabular-nums">
                          {school.teacherCount}T / {school.classCount}C
                        </span>
                      </div>
                    </motion.button>
                  );
                })}
              </motion.div>
            )}
          </section>

          {/* Lazy-Loaded Charts */}
          <Suspense fallback={<CardGridSkeleton count={2} columns={2} />}>
            <ZonalChartsPanel
              groups={groups}
              schools={schools}
              groupBy={groupBy}
              onGroupByChange={handleGroupByChange}
              loadingComparison={loadingComparison}
            />
          </Suspense>
        </div>
      ) : null}

      <ZonalSchoolDetailDrawer
        isOpen={Boolean(selectedSchool)}
        schoolSummary={selectedSchool}
        onClose={() => setSelectedSchool(null)}
      />
    </motion.div>
  );
};

export default ZonalDashboardPage;
