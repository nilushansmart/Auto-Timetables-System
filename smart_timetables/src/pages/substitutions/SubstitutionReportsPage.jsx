import { useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  BarChart3,
  Scale,
  UserX,
  RefreshCw,
} from 'lucide-react';
import substitutionService from '../../services/substitutionService';
import { getErrorMessage } from '../../api/client';
import {
  pageVariants,
  cardItemVariants,
  MOTION_DURATION,
  MOTION_EASE,
} from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { TableSkeleton } from '../../components/common/Skeleton';

const getMonthOptions = () =>
  Array.from({ length: 12 }, (_, idx) => {
    const m = idx + 1;
    const label = new Date(Date.UTC(2026, idx, 1)).toLocaleString(undefined, { month: 'long' });
    return { value: String(m), label };
  });

const getCurrentMonthBounds = () => {
  const now = new Date();
  const y = now.getUTCFullYear();
  const m = now.getUTCMonth();
  const first = new Date(Date.UTC(y, m, 1)).toISOString().slice(0, 10);
  const last = new Date(Date.UTC(y, m + 1, 0)).toISOString().slice(0, 10);
  return { year: y, month: m + 1, first, last };
};

const SubstitutionReportsPage = () => {
  const { t } = useTranslation();
  const initialBounds = useMemo(() => getCurrentMonthBounds(), []);

  const [activeTab, setActiveTab] = useState('monthly');
  const [year, setYear] = useState(initialBounds.year);
  const [month, setMonth] = useState(initialBounds.month);
  const [fromDate, setFromDate] = useState(initialBounds.first);
  const [toDate, setToDate] = useState(initialBounds.last);

  const [monthlyRows, setMonthlyRows] = useState([]);
  const [fairnessReport, setFairnessReport] = useState(null);
  const [absenceRows, setAbsenceRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    Promise.all([
      substitutionService.getMonthlyReport(year, month),
      substitutionService.getFairnessReport(fromDate, toDate),
      substitutionService.getAbsenceFrequencyReport(fromDate, toDate),
    ])
      .then(([monthlyRes, fairnessRes, absenceRes]) => {
        if (!active) return;
        setMonthlyRows(Array.isArray(monthlyRes) ? monthlyRes : []);
        setFairnessReport(fairnessRes || null);
        setAbsenceRows(Array.isArray(absenceRes) ? absenceRes : []);
        setError(null);
      })
      .catch((err) => {
        if (!active) return;
        setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [year, month, fromDate, toDate, refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const handleYearChange = (val) => {
    const parsed = Number(val);
    if (!Number.isFinite(parsed) || parsed < 2000 || parsed > 2100) return;
    setLoading(true);
    setError(null);
    setYear(parsed);
  };

  const handleMonthChange = (val) => {
    const parsed = Number(val);
    if (!parsed) return;
    setLoading(true);
    setError(null);
    setMonth(parsed);
  };

  const handleRangeChange = (field, value) => {
    if (!value) return;
    setLoading(true);
    setError(null);
    if (field === 'from') setFromDate(value);
    else setToDate(value);
  };

  const monthOptions = useMemo(() => getMonthOptions(), []);

  const maxMonthlyCount = useMemo(
    () => Math.max(1, ...monthlyRows.map((r) => r.substitutionsCount || 0)),
    [monthlyRows]
  );

  const fairnessTeachers = useMemo(() => fairnessReport?.teachers || [], [fairnessReport]);
  const maxFairnessCount = useMemo(
    () => Math.max(1, ...fairnessTeachers.map((r) => r.substitutionsCount || 0)),
    [fairnessTeachers]
  );

  const tabs = [
    { id: 'monthly', label: t('substitutions.monthlyTab'), icon: BarChart3 },
    { id: 'fairness', label: t('substitutions.fairnessTab'), icon: Scale },
    { id: 'absences', label: t('substitutions.absencesTab'), icon: UserX },
  ];

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="space-y-6"
    >
      <PageHeader
        title={t('substitutions.reportsTitle')}
        subtitle={t('substitutions.reportsSubtitle')}
        actions={
          <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
            {t('common.refresh')}
          </Button>
        }
      />

      {/* Tabs + Date Filters */}
      <div className="bg-white rounded-2xl border border-slate-200 p-4 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div
          role="tablist"
          aria-label={t('substitutions.reportsTitle')}
          className="inline-flex flex-wrap items-center gap-1 bg-slate-100 p-1 rounded-xl"
        >
          {tabs.map((tab) => {
            const Icon = tab.icon;
            const selected = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={selected}
                onClick={() => setActiveTab(tab.id)}
                className={`inline-flex items-center gap-2 px-3.5 py-2 rounded-lg text-sm font-medium transition-colors cursor-pointer ${
                  selected
                    ? 'bg-white text-indigo-700 shadow-sm font-semibold'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                <Icon className="w-4 h-4" aria-hidden="true" />
                <span>{tab.label}</span>
              </button>
            );
          })}
        </div>

        {activeTab === 'monthly' ? (
          <div className="flex flex-wrap items-center gap-3">
            <Select
              aria-label={t('substitutions.monthlyTab')}
              value={String(month)}
              onChange={(e) => handleMonthChange(e.target.value)}
              options={monthOptions}
              placeholder={null}
              className="w-40"
            />
            <Input
              type="number"
              min={2020}
              max={2040}
              value={year}
              onChange={(e) => handleYearChange(e.target.value)}
              className="w-28"
              aria-label="Year"
            />
          </div>
        ) : (
          <div className="flex flex-wrap items-center gap-2">
            <Input
              type="date"
              label={t('substitutions.startDate')}
              value={fromDate}
              onChange={(e) => handleRangeChange('from', e.target.value)}
              className="w-40"
            />
            <Input
              type="date"
              label={t('substitutions.endDate')}
              value={toDate}
              onChange={(e) => handleRangeChange('to', e.target.value)}
              className="w-40"
            />
          </div>
        )}
      </div>

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      {loading ? (
        <TableSkeleton rows={6} columns={4} />
      ) : (
        <AnimatePresence mode="wait">
          {activeTab === 'monthly' && (
            <motion.div
              key="monthly"
              variants={cardItemVariants}
              initial="initial"
              animate="animate"
              exit="exit"
              className="space-y-4"
            >
              {monthlyRows.length === 0 ? (
                <EmptyState
                  icon={BarChart3}
                  title={t('common.noData')}
                  description={t('substitutions.reportsSubtitle')}
                />
              ) : (
                <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4">
                  <div className="space-y-3">
                    {monthlyRows.map((row, index) => {
                      const pct = Math.max(
                        4,
                        Math.round(((row.substitutionsCount || 0) / maxMonthlyCount) * 100)
                      );
                      return (
                        <div key={row.teacherId} className="space-y-1">
                          <div className="flex items-center justify-between text-sm">
                            <div className="font-medium text-slate-900">
                              {row.fullName}{' '}
                              {row.shortCode ? (
                                <span className="text-xs font-mono text-slate-500">
                                  ({row.shortCode})
                                </span>
                              ) : null}
                            </div>
                            <div className="flex items-center gap-2 text-xs text-slate-600">
                              <span>
                                {row.distinctDaysCovered} {t('timetable.day').toLowerCase()}
                              </span>
                              <Badge variant="primary">{row.substitutionsCount}</Badge>
                            </div>
                          </div>
                          <div className="h-2.5 w-full rounded-full bg-slate-100 overflow-hidden">
                            <motion.div
                              initial={{ scaleX: 0 }}
                              animate={{ scaleX: 1 }}
                              transition={{
                                duration: MOTION_DURATION.page,
                                ease: MOTION_EASE,
                                delay: Math.min(index * 0.03, 0.24),
                              }}
                              style={{ originX: 0, width: `${pct}%` }}
                              className="h-full rounded-full bg-indigo-500"
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </motion.div>
          )}

          {activeTab === 'fairness' && (
            <motion.div
              key="fairness"
              variants={cardItemVariants}
              initial="initial"
              animate="animate"
              exit="exit"
              className="space-y-4"
            >
              {fairnessReport && (
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  <div className="bg-white rounded-2xl border border-slate-200 p-4">
                    <div className="text-xs font-medium text-slate-500">
                      {t('substitutions.coveredCount')}
                    </div>
                    <div className="text-2xl font-bold text-slate-900 mt-1">
                      {fairnessReport.totalSubstitutions}
                    </div>
                  </div>
                  <div className="bg-white rounded-2xl border border-slate-200 p-4">
                    <div className="text-xs font-medium text-slate-500">
                      {t('substitutions.fairnessTab')}
                    </div>
                    <div className="text-lg font-bold text-indigo-700 mt-1">
                      {t('substitutions.averageLabel', {
                        avg: Number(fairnessReport.averagePerTeacher || 0).toFixed(2),
                      })}
                    </div>
                  </div>
                  <div className="bg-white rounded-2xl border border-slate-200 p-4">
                    <div className="text-xs font-medium text-slate-500">
                      {t('substitutions.periodRange') || `${fromDate} → ${toDate}`}
                    </div>
                    <div className="text-sm font-semibold text-slate-700 mt-1.5">
                      {fairnessReport.fromDate} – {fairnessReport.toDate}
                    </div>
                  </div>
                </div>
              )}

              {fairnessTeachers.length === 0 ? (
                <EmptyState
                  icon={Scale}
                  title={t('common.noData')}
                  description={t('substitutions.reportsSubtitle')}
                />
              ) : (
                <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3.5">
                  {fairnessTeachers.map((teacher, index) => {
                    const pct = Math.max(
                      teacher.substitutionsCount > 0 ? 5 : 1,
                      Math.round(((teacher.substitutionsCount || 0) / maxFairnessCount) * 100)
                    );
                    const delta = Number(teacher.deltaFromAverage || 0);
                    const isHigh = delta > 0.5;
                    const isLow = delta < -0.5;
                    const barColor = isHigh
                      ? 'bg-amber-500'
                      : isLow
                      ? 'bg-emerald-500'
                      : 'bg-indigo-500';
                    return (
                      <div key={teacher.teacherId} className="space-y-1.5">
                        <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
                          <div className="font-medium text-slate-900">
                            {teacher.fullName}
                            {teacher.shortCode ? (
                              <span className="ml-1.5 text-xs font-mono text-slate-500">
                                ({teacher.shortCode})
                              </span>
                            ) : null}
                            <span className="ml-2 text-xs text-slate-500">
                              {t('substitutions.weeklyLoad', {
                                count: teacher.weeklyScheduledLoad ?? 0,
                              })}
                            </span>
                          </div>
                          <div className="flex items-center gap-2">
                            <Badge variant={isHigh ? 'warning' : isLow ? 'success' : 'neutral'}>
                              {delta >= 0
                                ? t('substitutions.deltaAbove', { val: delta.toFixed(1) })
                                : t('substitutions.deltaBelow', { val: delta.toFixed(1) })}
                            </Badge>
                            <span className="text-sm font-bold text-slate-900 w-8 text-right">
                              {teacher.substitutionsCount}
                            </span>
                          </div>
                        </div>
                        <div className="h-2.5 w-full rounded-full bg-slate-100 overflow-hidden">
                          <motion.div
                            initial={{ scaleX: 0 }}
                            animate={{ scaleX: 1 }}
                            transition={{
                              duration: MOTION_DURATION.page,
                              ease: MOTION_EASE,
                              delay: Math.min(index * 0.025, 0.25),
                            }}
                            style={{ originX: 0, width: `${pct}%` }}
                            className={`h-full rounded-full ${barColor}`}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </motion.div>
          )}

          {activeTab === 'absences' && (
            <motion.div
              key="absences"
              variants={cardItemVariants}
              initial="initial"
              animate="animate"
              exit="exit"
            >
              {absenceRows.length === 0 ? (
                <EmptyState
                  icon={UserX}
                  title={t('common.noData')}
                  description={t('substitutions.reportsSubtitle')}
                />
              ) : (
                <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden">
                  <div className="overflow-x-auto">
                    <table className="w-full text-left border-collapse text-sm">
                      <thead>
                        <tr className="bg-slate-50 border-b border-slate-200 text-xs uppercase tracking-wider text-slate-500">
                          <th className="py-3 px-4 font-semibold">{t('master.teachersTitle')}</th>
                          <th className="py-3 px-4 font-semibold">{t('substitutions.absentTeachersCount')}</th>
                          <th className="py-3 px-4 font-semibold">{t('substitutions.fullDay')}</th>
                          <th className="py-3 px-4 font-semibold">{t('substitutions.specificPeriods')}</th>
                          <th className="py-3 px-4 font-semibold">{t('substitutions.coveredCount')}</th>
                          <th className="py-3 px-4 font-semibold">{t('substitutions.needsCoverCount')}</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {absenceRows.map((row) => (
                          <tr key={row.teacherId} className="hover:bg-slate-50/70">
                            <td className="py-3 px-4 font-medium text-slate-900">
                              {row.fullName}
                              {row.shortCode ? (
                                <span className="ml-1.5 text-xs font-mono text-slate-500">
                                  ({row.shortCode})
                                </span>
                              ) : null}
                            </td>
                            <td className="py-3 px-4 font-semibold text-slate-900">
                              {row.totalAbsentDays}
                            </td>
                            <td className="py-3 px-4 text-slate-600">{row.fullDayAbsences}</td>
                            <td className="py-3 px-4 text-slate-600">{row.partialDayAbsences}</td>
                            <td className="py-3 px-4">
                              <Badge variant="success">{row.coveredLessonsCount}</Badge>
                            </td>
                            <td className="py-3 px-4">
                              <Badge variant={row.uncoveredLessonsCount > 0 ? 'danger' : 'neutral'}>
                                {row.uncoveredLessonsCount}
                              </Badge>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </motion.div>
          )}
        </AnimatePresence>
      )}
    </motion.div>
  );
};

export default SubstitutionReportsPage;
