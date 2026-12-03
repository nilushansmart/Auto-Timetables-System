import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  ChevronLeft,
  ChevronRight,
  Printer,
  RefreshCw,
  UserX,
  CheckCircle2,
  Clock,
  Layers,
  ArrowRight,
} from 'lucide-react';
import substitutionService from '../../services/substitutionService';
import { getErrorMessage } from '../../api/client';
import { getLocalizedSubjectName } from '../../i18n';
import { pageVariants, cardItemVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { TableSkeleton } from '../../components/common/Skeleton';

const shiftIsoDate = (isoDate, deltaDays) => {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return dt.toISOString().slice(0, 10);
};

const OUTCOME_BADGE_MAP = {
  ASSIGNED: 'success',
  FREE_PERIOD: 'info',
  MERGE_CLASSES: 'warning',
};

const SubstitutionOverviewPage = () => {
  const { t, i18n } = useTranslation();

  const [selectedDate, setSelectedDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [absences, setAbsences] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    substitutionService
      .listAbsences({ from: selectedDate, to: selectedDate })
      .then((res) => {
        if (!active) return;
        setAbsences(Array.isArray(res) ? res : []);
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
  }, [selectedDate, refreshTick]);

  const handleDateChange = (nextDate) => {
    if (!nextDate) return;
    setLoading(true);
    setError(null);
    setSelectedDate(nextDate);
  };

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const rows = useMemo(() => {
    const items = [];
    for (const absence of absences) {
      for (const entry of absence.affectedEntries || []) {
        items.push({
          key: `${absence.id}-${entry.timetableEntryId}`,
          absence,
          entry,
          substitution: entry.substitution || null,
        });
      }
    }
    items.sort((a, b) => {
      const pDiff = (a.entry.periodNo || 0) - (b.entry.periodNo || 0);
      if (pDiff !== 0) return pDiff;
      return (a.absence.teacherFullName || '').localeCompare(b.absence.teacherFullName || '');
    });
    return items;
  }, [absences]);

  const stats = useMemo(() => {
    const totalAffected = rows.length;
    const covered = rows.filter((r) => Boolean(r.substitution)).length;
    return {
      absentTeachers: absences.length,
      totalAffected,
      covered,
      needsCover: totalAffected - covered,
    };
  }, [absences, rows]);

  const getOutcomeLabel = (sub) => {
    if (!sub) return t('substitutions.outcomeUncovered');
    if (sub.outcome === 'ASSIGNED') return t('substitutions.outcomeAssigned');
    if (sub.outcome === 'FREE_PERIOD') return t('substitutions.outcomeFreePeriod');
    if (sub.outcome === 'MERGE_CLASSES') return t('substitutions.outcomeMergeClasses');
    return sub.outcome;
  };

  const getSubjectTitle = (entry) =>
    getLocalizedSubjectName(
      {
        nameEn: entry.subjectNameEn,
        nameSi: entry.subjectNameSi,
        nameTa: entry.subjectNameTa,
        code: entry.subjectCode,
      },
      i18n.language
    );

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="space-y-6"
    >
      {/* Print-only header for physical staff-room notice board */}
      <div className="hidden print:block border-b-2 border-slate-800 pb-3 mb-4">
        <div className="flex items-baseline justify-between">
          <div>
            <h1 className="text-xl font-bold text-slate-900">{t('substitutions.overviewTitle')}</h1>
            <p className="text-xs text-slate-600">{t('substitutions.overviewSubtitle')}</p>
          </div>
          <div className="text-right">
            <div className="text-sm font-bold text-slate-900">{selectedDate}</div>
            <div className="text-xs text-slate-600">
              {t('substitutions.absentTeachersCount')}: {stats.absentTeachers} |{' '}
              {t('substitutions.coveredCount')}: {stats.covered}/{stats.totalAffected}
            </div>
          </div>
        </div>
      </div>

      <div className="no-print print:hidden">
        <PageHeader
          title={t('substitutions.overviewTitle')}
          subtitle={t('substitutions.overviewSubtitle')}
          actions={
            <div className="flex flex-wrap items-center gap-2">
              <div className="flex items-center gap-1 bg-white border border-slate-200 rounded-xl p-1">
                <button
                  type="button"
                  onClick={() => handleDateChange(shiftIsoDate(selectedDate, -1))}
                  aria-label={t('common.previous')}
                  className="p-1.5 rounded-lg text-slate-600 hover:bg-slate-100 cursor-pointer"
                >
                  <ChevronLeft className="w-4 h-4" aria-hidden="true" />
                </button>
                <Input
                  type="date"
                  aria-label={t('substitutions.pickDate')}
                  value={selectedDate}
                  onChange={(e) => handleDateChange(e.target.value)}
                  className="w-40 border-0 py-1 text-sm focus:ring-0"
                />
                <button
                  type="button"
                  onClick={() => handleDateChange(shiftIsoDate(selectedDate, 1))}
                  aria-label={t('common.next')}
                  className="p-1.5 rounded-lg text-slate-600 hover:bg-slate-100 cursor-pointer"
                >
                  <ChevronRight className="w-4 h-4" aria-hidden="true" />
                </button>
              </div>

              <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
                {t('common.refresh')}
              </Button>
              <Button variant="secondary" icon={Printer} onClick={() => window.print()}>
                {t('substitutions.printSheet')}
              </Button>
              <Link
                to="/substitutions"
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-sm font-semibold bg-indigo-600 text-white hover:bg-indigo-700 transition-colors"
              >
                <span>{t('nav.substitutions')}</span>
                <ArrowRight className="w-4 h-4" aria-hidden="true" />
              </Link>
            </div>
          }
        />
      </div>

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 print:hidden">
        <div className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-rose-50 text-rose-600 flex items-center justify-center shrink-0">
            <UserX className="w-5 h-5" aria-hidden="true" />
          </div>
          <div>
            <div className="text-xs font-medium text-slate-500">
              {t('substitutions.absentTeachersCount')}
            </div>
            <div className="text-xl font-bold text-slate-900">{stats.absentTeachers}</div>
          </div>
        </div>
        <div className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center shrink-0">
            <Layers className="w-5 h-5" aria-hidden="true" />
          </div>
          <div>
            <div className="text-xs font-medium text-slate-500">
              {t('substitutions.affectedLessonsCount')}
            </div>
            <div className="text-xl font-bold text-slate-900">{stats.totalAffected}</div>
          </div>
        </div>
        <div className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
            <Clock className="w-5 h-5" aria-hidden="true" />
          </div>
          <div>
            <div className="text-xs font-medium text-slate-500">
              {t('substitutions.needsCoverCount')}
            </div>
            <div className="text-xl font-bold text-amber-700">{stats.needsCover}</div>
          </div>
        </div>
        <div className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center shrink-0">
            <CheckCircle2 className="w-5 h-5" aria-hidden="true" />
          </div>
          <div>
            <div className="text-xs font-medium text-slate-500">
              {t('substitutions.coveredCount')}
            </div>
            <div className="text-xl font-bold text-emerald-700">{stats.covered}</div>
          </div>
        </div>
      </div>

      {loading ? (
        <TableSkeleton rows={6} columns={6} />
      ) : absences.length === 0 ? (
        <EmptyState
          icon={UserX}
          title={t('substitutions.noAbsencesTitle')}
          description={t('substitutions.noAbsencesDesc', { date: selectedDate })}
        />
      ) : (
        <div className="space-y-6">
          {/* Absent Teachers Summary List */}
          <motion.section
            variants={cardItemVariants}
            initial="initial"
            animate="animate"
            className="bg-white rounded-2xl border border-slate-200 p-4 print:border-slate-300"
          >
            <h2 className="text-sm font-bold text-slate-800 mb-3">
              {t('substitutions.absentTeachersCount')} ({absences.length})
            </h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
              {absences.map((absence) => (
                <div
                  key={absence.id}
                  className="rounded-xl border border-slate-200 bg-slate-50/70 px-3 py-2 flex items-start justify-between gap-2"
                >
                  <div className="min-w-0">
                    <div className="text-sm font-semibold text-slate-900 truncate">
                      {absence.teacherFullName}
                      {absence.teacherShortCode ? (
                        <span className="ml-1.5 text-xs font-mono text-slate-500">
                          ({absence.teacherShortCode})
                        </span>
                      ) : null}
                    </div>
                    <div className="text-xs text-slate-600 mt-0.5">
                      {absence.fullDay
                        ? t('substitutions.fullDay')
                        : `${t('substitutions.specificPeriods')}: P${(absence.periodNos || []).join(', P')}`}
                    </div>
                    {absence.reason && (
                      <div className="text-xs text-slate-500 truncate mt-0.5">{absence.reason}</div>
                    )}
                  </div>
                  <Badge variant={absence.coveredEntriesCount >= absence.affectedEntriesCount ? 'success' : 'warning'}>
                    {absence.coveredEntriesCount}/{absence.affectedEntriesCount}
                  </Badge>
                </div>
              ))}
            </div>
          </motion.section>

          {/* Complete Period-by-Period Cover Table */}
          <motion.section
            variants={cardItemVariants}
            initial="initial"
            animate="animate"
            className="bg-white rounded-2xl border border-slate-200 overflow-hidden print:border-slate-300"
          >
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-sm">
                <thead>
                  <tr className="bg-slate-50 border-b border-slate-200 text-xs uppercase tracking-wider text-slate-500">
                    <th className="py-3 px-4 font-semibold">{t('timetable.period')}</th>
                    <th className="py-3 px-4 font-semibold">{t('master.teachersTitle')}</th>
                    <th className="py-3 px-4 font-semibold">{t('timetable.class')}</th>
                    <th className="py-3 px-4 font-semibold">{t('timetable.subject')}</th>
                    <th className="py-3 px-4 font-semibold">{t('timetable.room')}</th>
                    <th className="py-3 px-4 font-semibold">{t('common.status')}</th>
                    <th className="py-3 px-4 font-semibold">{t('substitutions.assignCover')}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {rows.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="py-8 text-center text-slate-500 text-sm">
                        {t('common.noData')}
                      </td>
                    </tr>
                  ) : (
                    rows.map(({ key, absence, entry, substitution }) => (
                      <tr key={key} className="hover:bg-slate-50/70 transition-colors">
                        <td className="py-3 px-4 whitespace-nowrap">
                          <div className="font-semibold text-slate-900">
                            {t('substitutions.periodHeading', { period: entry.periodNo })}
                          </div>
                          {entry.startTime && entry.endTime && (
                            <div className="text-xs text-slate-500">
                              {entry.startTime.slice(0, 5)} – {entry.endTime.slice(0, 5)}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-medium text-slate-900">{absence.teacherFullName}</div>
                          {absence.teacherShortCode && (
                            <div className="text-xs font-mono text-slate-500">
                              {absence.teacherShortCode}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 font-semibold text-slate-800">
                          {(entry.classNames || []).join(', ') || '—'}
                        </td>
                        <td className="py-3 px-4 sinhala-tamil-safe">
                          <div className="font-medium text-slate-900">{getSubjectTitle(entry)}</div>
                          {entry.subjectCode && (
                            <div className="text-xs font-mono text-slate-500">
                              {entry.subjectCode}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 text-slate-600">{entry.roomName || '—'}</td>
                        <td className="py-3 px-4 whitespace-nowrap">
                          <Badge variant={substitution ? OUTCOME_BADGE_MAP[substitution.outcome] || 'neutral' : 'danger'}>
                            {getOutcomeLabel(substitution)}
                          </Badge>
                        </td>
                        <td className="py-3 px-4">
                          {substitution ? (
                            <div>
                              <div className="font-semibold text-slate-900">
                                {substitution.outcome === 'ASSIGNED'
                                  ? substitution.substituteTeacherName
                                  : getOutcomeLabel(substitution)}
                                {substitution.substituteShortCode ? (
                                  <span className="ml-1 text-xs font-mono text-slate-500">
                                    ({substitution.substituteShortCode})
                                  </span>
                                ) : null}
                              </div>
                              {substitution.notes && (
                                <div className="text-xs text-slate-500 mt-0.5">{substitution.notes}</div>
                              )}
                            </div>
                          ) : (
                            <span className="text-xs font-medium text-rose-600">
                              {t('substitutions.outcomeUncovered')}
                            </span>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </motion.section>
        </div>
      )}
    </motion.div>
  );
};

export default SubstitutionOverviewPage;
