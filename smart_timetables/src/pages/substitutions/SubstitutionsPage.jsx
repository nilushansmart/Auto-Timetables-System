import { useCallback, useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  UserX,
  UserCheck,
  Plus,
  ChevronLeft,
  ChevronRight,
  Edit3,
  Trash2,
  CheckCircle2,
  Clock,
  Sparkles,
  RefreshCw,
} from 'lucide-react';
import substitutionService from '../../services/substitutionService';
import teacherService from '../../services/teacherService';
import { getErrorMessage } from '../../api/client';
import { getLocalizedSubjectName } from '../../i18n';
import { useToast } from '../../hooks/useToast';
import { pageVariants, cardItemVariants, MOTION_DURATION, MOTION_EASE } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import Modal from '../../components/common/Modal';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';
import FindSubstituteDrawer from './FindSubstituteDrawer';

const ALL_PERIODS = [1, 2, 3, 4, 5, 6, 7, 8];

const shiftIsoDate = (isoDate, deltaDays) => {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return dt.toISOString().slice(0, 10);
};

const RecordAbsenceForm = ({ defaultDate, teachers, onClose, onSuccess }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [selectedTeacherIds, setSelectedTeacherIds] = useState([]);
  const [teacherQuery, setTeacherQuery] = useState('');
  const [dateMode, setDateMode] = useState('single');
  const [absentDate, setAbsentDate] = useState(defaultDate);
  const [startDate, setStartDate] = useState(defaultDate);
  const [endDate, setEndDate] = useState(defaultDate);
  const [fullDay, setFullDay] = useState(true);
  const [periodNos, setPeriodNos] = useState([1, 2, 3, 4]);
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const visibleTeachers = useMemo(() => {
    const q = teacherQuery.trim().toLowerCase();
    return teachers.filter((teacher) => {
      if (!q) return true;
      return `${teacher.fullName} ${teacher.shortCode || ''} ${teacher.staffNo || ''}`
        .toLowerCase()
        .includes(q);
    });
  }, [teachers, teacherQuery]);

  const toggleTeacher = (id) => {
    setSelectedTeacherIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  const togglePeriod = (p) => {
    setPeriodNos((prev) =>
      prev.includes(p) ? prev.filter((x) => x !== p) : [...prev, p].sort((a, b) => a - b)
    );
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (selectedTeacherIds.length === 0) {
      toast.error(t('substitutions.selectTeachers'));
      return;
    }
    if (!fullDay && periodNos.length === 0) {
      toast.error(t('substitutions.selectPeriods'));
      return;
    }
    setSubmitting(true);
    try {
      const sharedPayload =
        dateMode === 'single'
          ? { absentDate, fullDay, periodNos: fullDay ? null : periodNos, reason: reason.trim() || null }
          : { startDate, endDate, fullDay, periodNos: fullDay ? null : periodNos, reason: reason.trim() || null };
      await substitutionService.recordMultipleAbsences(selectedTeacherIds, sharedPayload);
      toast.success(t('substitutions.absenceRecorded'));
      onSuccess?.();
      onClose();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="space-y-2">
        <label className="block text-xs font-semibold text-slate-700 uppercase">
          {t('substitutions.selectTeachers')} ({selectedTeacherIds.length})
        </label>
        <Input
          value={teacherQuery}
          onChange={(e) => setTeacherQuery(e.target.value)}
          placeholder={t('substitutions.searchTeacherPlaceholder')}
        />
        <div className="max-h-40 overflow-y-auto rounded-xl border border-slate-200 divide-y divide-slate-100">
          {visibleTeachers.map((teacher) => {
            const checked = selectedTeacherIds.includes(teacher.id);
            return (
              <label
                key={teacher.id}
                className={`flex items-center justify-between px-3 py-2 text-xs cursor-pointer hover:bg-slate-50 ${
                  checked ? 'bg-indigo-50/50 font-semibold' : ''
                }`}
              >
                <span className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={checked}
                    onChange={() => toggleTeacher(teacher.id)}
                    className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
                  />
                  <span>{teacher.fullName}</span>
                </span>
                {teacher.shortCode && (
                  <span className="font-mono text-slate-400">{teacher.shortCode}</span>
                )}
              </label>
            );
          })}
        </div>
      </div>

      <div className="flex items-center gap-2">
        <button
          type="button"
          onClick={() => setDateMode('single')}
          className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
            dateMode === 'single'
              ? 'bg-indigo-600 text-white border-indigo-600'
              : 'bg-white text-slate-600 border-slate-200'
          }`}
        >
          {t('substitutions.dateModeSingle')}
        </button>
        <button
          type="button"
          onClick={() => setDateMode('range')}
          className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
            dateMode === 'range'
              ? 'bg-indigo-600 text-white border-indigo-600'
              : 'bg-white text-slate-600 border-slate-200'
          }`}
        >
          {t('substitutions.dateModeRange')}
        </button>
      </div>

      {dateMode === 'single' ? (
        <Input
          label={t('substitutions.absentDate')}
          type="date"
          value={absentDate}
          onChange={(e) => setAbsentDate(e.target.value)}
          required
        />
      ) : (
        <div className="grid grid-cols-2 gap-3">
          <Input
            label={t('substitutions.startDate')}
            type="date"
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
            required
          />
          <Input
            label={t('substitutions.endDate')}
            type="date"
            value={endDate}
            onChange={(e) => setEndDate(e.target.value)}
            required
          />
        </div>
      )}

      <div className="space-y-2">
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setFullDay(true)}
            className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
              fullDay
                ? 'bg-slate-900 text-white border-slate-900'
                : 'bg-white text-slate-600 border-slate-200'
            }`}
          >
            {t('substitutions.fullDay')}
          </button>
          <button
            type="button"
            onClick={() => setFullDay(false)}
            className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
              !fullDay
                ? 'bg-slate-900 text-white border-slate-900'
                : 'bg-white text-slate-600 border-slate-200'
            }`}
          >
            {t('substitutions.specificPeriods')}
          </button>
        </div>

        {!fullDay && (
          <div className="flex flex-wrap gap-1.5 pt-1">
            {ALL_PERIODS.map((p) => {
              const active = periodNos.includes(p);
              return (
                <button
                  key={p}
                  type="button"
                  onClick={() => togglePeriod(p)}
                  className={`w-9 h-9 rounded-xl text-xs font-bold border transition-colors cursor-pointer ${
                    active
                      ? 'bg-indigo-600 text-white border-indigo-600'
                      : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
                  }`}
                >
                  P{p}
                </button>
              );
            })}
          </div>
        )}
      </div>

      <Input
        label={t('substitutions.reason')}
        value={reason}
        onChange={(e) => setReason(e.target.value)}
        placeholder="e.g. Medical leave, zonal training"
      />

      <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
        <Button variant="outline" onClick={onClose} disabled={submitting}>
          {t('common.cancel')}
        </Button>
        <Button type="submit" variant="primary" isLoading={submitting}>
          {t('substitutions.markAbsent')}
        </Button>
      </div>
    </form>
  );
};

const EditAbsenceForm = ({ absence, onClose, onSuccess }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [fullDay, setFullDay] = useState(Boolean(absence.fullDay));
  const [periodNos, setPeriodNos] = useState(absence.periodNos || [1, 2, 3, 4]);
  const [reason, setReason] = useState(absence.reason || '');
  const [saving, setSaving] = useState(false);

  const togglePeriod = (p) => {
    setPeriodNos((prev) =>
      prev.includes(p) ? prev.filter((x) => x !== p) : [...prev, p].sort((a, b) => a - b)
    );
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!fullDay && periodNos.length === 0) {
      toast.error(t('substitutions.selectPeriods'));
      return;
    }
    setSaving(true);
    try {
      await substitutionService.updateAbsence(absence.id, {
        fullDay,
        periodNos: fullDay ? null : periodNos,
        reason: reason.trim(),
      });
      toast.success(t('substitutions.absenceUpdated'));
      onSuccess?.();
      onClose();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="text-xs font-bold text-slate-700">
        {absence.teacherFullName} • {absence.absentDate}
      </div>
      <div className="flex items-center gap-2">
        <button
          type="button"
          onClick={() => setFullDay(true)}
          className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
            fullDay ? 'bg-slate-900 text-white border-slate-900' : 'bg-white text-slate-600 border-slate-200'
          }`}
        >
          {t('substitutions.fullDay')}
        </button>
        <button
          type="button"
          onClick={() => setFullDay(false)}
          className={`px-3 py-1.5 rounded-xl text-xs font-semibold border cursor-pointer ${
            !fullDay ? 'bg-slate-900 text-white border-slate-900' : 'bg-white text-slate-600 border-slate-200'
          }`}
        >
          {t('substitutions.specificPeriods')}
        </button>
      </div>
      {!fullDay && (
        <div className="flex flex-wrap gap-1.5">
          {ALL_PERIODS.map((p) => {
            const active = periodNos.includes(p);
            return (
              <button
                key={p}
                type="button"
                onClick={() => togglePeriod(p)}
                className={`w-9 h-9 rounded-xl text-xs font-bold border cursor-pointer ${
                  active ? 'bg-indigo-600 text-white border-indigo-600' : 'bg-white text-slate-600 border-slate-200'
                }`}
              >
                P{p}
              </button>
            );
          })}
        </div>
      )}
      <Input
        label={t('substitutions.reason')}
        value={reason}
        onChange={(e) => setReason(e.target.value)}
      />
      <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
        <Button variant="outline" onClick={onClose} disabled={saving}>
          {t('common.cancel')}
        </Button>
        <Button type="submit" variant="primary" isLoading={saving}>
          {t('common.save')}
        </Button>
      </div>
    </form>
  );
};

export const SubstitutionsPage = () => {
  const { t, i18n } = useTranslation();
  const toast = useToast();

  const [selectedDate, setSelectedDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [absences, setAbsences] = useState([]);
  const [teachers, setTeachers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [recordOpen, setRecordOpen] = useState(false);
  const [editTarget, setEditTarget] = useState(null);
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const [drawerContext, setDrawerContext] = useState(null); // { absence, entry }
  const [justAssignedId, setJustAssignedId] = useState(null);

  const reloadAll = useCallback(async (targetDate = selectedDate) => {
    setLoading(true);
    setError('');
    try {
      const [absList, tPage] = await Promise.all([
        substitutionService.listAbsences({ from: targetDate, to: targetDate }),
        teacherService.getTeachers({ size: 200 }),
      ]);
      setAbsences(Array.isArray(absList) ? absList : []);
      setTeachers(Array.isArray(tPage?.content) ? tPage.content : []);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [selectedDate]);

  useEffect(() => {
    let active = true;
    Promise.all([
      substitutionService.listAbsences({ from: selectedDate, to: selectedDate }),
      teacherService.getTeachers({ size: 200 }),
    ])
      .then(([absList, tPage]) => {
        if (!active) return;
        setAbsences(Array.isArray(absList) ? absList : []);
        setTeachers(Array.isArray(tPage?.content) ? tPage.content : []);
        setError('');
      })
      .catch((err) => {
        if (active) setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [selectedDate]);

  const flatEntries = useMemo(() => {
    const list = [];
    for (const abs of absences) {
      for (const entry of abs.affectedEntries || []) {
        list.push({ absence: abs, entry });
      }
    }
    return list.sort((a, b) => (a.entry.periodNo ?? 0) - (b.entry.periodNo ?? 0));
  }, [absences]);

  const uncoveredByPeriod = useMemo(() => {
    const grouped = new Map();
    for (const item of flatEntries) {
      if (item.entry.substitution) continue;
      const p = item.entry.periodNo ?? 0;
      if (!grouped.has(p)) grouped.set(p, []);
      grouped.get(p).push(item);
    }
    return Array.from(grouped.entries()).sort((a, b) => a[0] - b[0]);
  }, [flatEntries]);

  const assignedByPeriod = useMemo(() => {
    const grouped = new Map();
    for (const item of flatEntries) {
      if (!item.entry.substitution) continue;
      const p = item.entry.periodNo ?? 0;
      if (!grouped.has(p)) grouped.set(p, []);
      grouped.get(p).push(item);
    }
    return Array.from(grouped.entries()).sort((a, b) => a[0] - b[0]);
  }, [flatEntries]);

  const needsCoverCount = flatEntries.filter((x) => !x.entry.substitution).length;
  const coveredCount = flatEntries.length - needsCoverCount;

  const handleDeleteAbsence = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await substitutionService.deleteAbsence(deleteTarget.id);
      toast.success(t('substitutions.absenceDeleted'));
      setDeleteTarget(null);
      await reloadAll(selectedDate);
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setDeleting(false);
    }
  };

  const handleAssignedEntry = async (entryId) => {
    setJustAssignedId(entryId);
    await reloadAll(selectedDate);
    setTimeout(() => setJustAssignedId(null), 1600);
  };

  const renderLessonCard = ({ absence, entry }) => {
    const sub = entry.substitution;
    const isCovered = Boolean(sub);
    const subjectLabel = getLocalizedSubjectName(entry, i18n.language) || entry.subjectCode;
    const isHighlighted = justAssignedId === entry.timetableEntryId;

    return (
      <motion.div
        layout
        key={`${absence.id}-${entry.timetableEntryId}`}
        variants={cardItemVariants}
        initial="initial"
        animate="animate"
        exit={{ opacity: 0, y: -6, transition: { duration: MOTION_DURATION.instant } }}
        transition={{ duration: MOTION_DURATION.normal, ease: MOTION_EASE }}
        className={`rounded-2xl border p-4 bg-white shadow-xs transition-colors ${
          isHighlighted
            ? 'border-emerald-400 ring-2 ring-emerald-200'
            : isCovered
              ? 'border-emerald-200/80'
              : 'border-amber-200/90'
        }`}
      >
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <div className="flex items-center gap-2 flex-wrap">
              <Badge variant="indigo" size="sm">
                P{entry.periodNo}
              </Badge>
              <span className="font-bold text-slate-900 text-sm">{subjectLabel}</span>
              <span className="text-xs font-semibold text-slate-600">
                ({entry.classNames?.join(', ') || 'Class'})
              </span>
            </div>
            <div className="text-xs text-slate-500 flex items-center gap-2 flex-wrap">
              <span className="inline-flex items-center gap-1">
                <Clock className="w-3 h-3" />
                {entry.startTime?.slice(0, 5)}–{entry.endTime?.slice(0, 5)}
              </span>
              {entry.roomName && <span>• {entry.roomName}</span>}
              <span>• Absent: <strong className="text-slate-700">{absence.teacherFullName}</strong></span>
            </div>
          </div>

          <Button
            variant={isCovered ? 'outline' : 'primary'}
            size="sm"
            onClick={() => setDrawerContext({ absence, entry })}
          >
            <Sparkles className="w-3.5 h-3.5 mr-1" />
            {isCovered ? t('substitutions.changeSubstitute') : t('substitutions.findSubstitute')}
          </Button>
        </div>

        {sub && (
          <div className="mt-3 pt-2.5 border-t border-slate-100 flex items-center justify-between gap-2 text-xs">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
              {sub.outcome === 'ASSIGNED' ? (
                <span className="font-semibold text-emerald-800">
                  {sub.substituteTeacherName} {sub.substituteShortCode ? `(${sub.substituteShortCode})` : ''}
                </span>
              ) : (
                <Badge variant={sub.outcome === 'FREE_PERIOD' ? 'amber' : 'purple'} size="sm">
                  {sub.outcome === 'FREE_PERIOD'
                    ? t('substitutions.outcomeFreePeriod')
                    : t('substitutions.outcomeMergeClasses')}
                </Badge>
              )}
            </div>
            {sub.notes && <span className="text-slate-500 truncate">{sub.notes}</span>}
          </div>
        )}
      </motion.div>
    );
  };

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="space-y-6 sinhala-tamil-safe">
      <PageHeader title={t('substitutions.title')} subtitle={t('substitutions.subtitle')}>
        <div className="flex items-center gap-2 flex-wrap">
          <Button
            variant="outline"
            size="sm"
            onClick={() => setSelectedDate((d) => shiftIsoDate(d, -1))}
            aria-label="Previous day"
          >
            <ChevronLeft className="w-4 h-4" />
          </Button>
          <input
            type="date"
            aria-label={t('substitutions.pickDate')}
            value={selectedDate}
            onChange={(e) => e.target.value && setSelectedDate(e.target.value)}
            className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-sm font-semibold text-slate-800 focus:outline-none focus:ring-2 focus:ring-indigo-200"
          />
          <Button
            variant="outline"
            size="sm"
            onClick={() => setSelectedDate((d) => shiftIsoDate(d, 1))}
            aria-label="Next day"
          >
            <ChevronRight className="w-4 h-4" />
          </Button>
          <Button variant="outline" size="sm" onClick={() => reloadAll(selectedDate)} disabled={loading}>
            <RefreshCw className="w-4 h-4" />
          </Button>
          <Button variant="primary" size="md" onClick={() => setRecordOpen(true)}>
            <Plus className="w-4 h-4 mr-1.5" />
            {t('substitutions.markAbsent')}
          </Button>
        </div>
      </PageHeader>

      {error && <ErrorAlert message={error} onRetry={() => reloadAll(selectedDate)} />}

      {/* KPI Summary */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        {[
          { label: t('substitutions.absentTeachersCount'), val: absences.length, color: 'text-rose-700 bg-rose-50 border-rose-200' },
          { label: t('substitutions.affectedLessonsCount'), val: flatEntries.length, color: 'text-slate-900 bg-white border-slate-200' },
          { label: t('substitutions.needsCoverCount'), val: needsCoverCount, color: 'text-amber-800 bg-amber-50 border-amber-200' },
          { label: t('substitutions.coveredCount'), val: coveredCount, color: 'text-emerald-800 bg-emerald-50 border-emerald-200' },
        ].map((kpi) => (
          <div key={kpi.label} className={`rounded-2xl border p-4 shadow-xs ${kpi.color}`}>
            <div className="text-xs font-semibold uppercase tracking-wide opacity-80">{kpi.label}</div>
            <div className="text-2xl font-black mt-1">{kpi.val}</div>
          </div>
        ))}
      </div>

      {/* Absent Teachers Badges Bar */}
      {absences.length > 0 && (
        <div className="flex flex-wrap gap-2.5">
          {absences.map((abs) => (
            <div
              key={abs.id}
              className="inline-flex items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3.5 py-2 text-xs shadow-xs"
            >
              <UserX className="w-4 h-4 text-rose-500 shrink-0" />
              <span className="font-bold text-slate-900">{abs.teacherFullName}</span>
              <Badge variant={abs.fullDay ? 'rose' : 'amber'} size="sm">
                {abs.fullDay
                  ? t('substitutions.fullDay')
                  : `P${(abs.periodNos || []).join(', P')}`}
              </Badge>
              {abs.reason && <span className="text-slate-500">({abs.reason})</span>}
              <button
                type="button"
                onClick={() => setEditTarget(abs)}
                title={t('substitutions.editAbsence')}
                className="p-1 text-slate-400 hover:text-indigo-600 rounded cursor-pointer"
              >
                <Edit3 className="w-3.5 h-3.5" />
              </button>
              <button
                type="button"
                onClick={() => setDeleteTarget(abs)}
                title={t('substitutions.deleteAbsence')}
                className="p-1 text-slate-400 hover:text-rose-600 rounded cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            </div>
          ))}
        </div>
      )}

      {loading ? (
        <CardGridSkeleton cards={4} />
      ) : absences.length === 0 ? (
        <EmptyState
          icon={UserCheck}
          title={t('substitutions.noAbsencesTitle')}
          description={t('substitutions.noAbsencesDesc', { date: selectedDate })}
          actionLabel={t('substitutions.markAbsent')}
          onAction={() => setRecordOpen(true)}
        />
      ) : (
        <div className="grid grid-cols-1 xl:grid-cols-2 gap-6 items-start">
          {/* Needs Cover Column */}
          <section aria-label={t('substitutions.needsCoverColumn')} className="space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-black text-slate-900 flex items-center gap-2">
                <span>{t('substitutions.needsCoverColumn')}</span>
                <Badge variant="amber" size="sm">{needsCoverCount}</Badge>
              </h2>
            </div>

            {uncoveredByPeriod.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-slate-200 bg-white/70 p-6 text-center text-xs text-slate-500">
                All affected lessons have been handled.
              </div>
            ) : (
              uncoveredByPeriod.map(([period, items]) => (
                <div key={`unc-${period}`} className="space-y-2.5">
                  <div className="text-xs font-bold uppercase tracking-wider text-slate-400 px-1">
                    {t('substitutions.periodHeading', { period })}
                  </div>
                  <AnimatePresence>
                    <div className="space-y-2.5">{items.map(renderLessonCard)}</div>
                  </AnimatePresence>
                </div>
              ))
            )}
          </section>

          {/* Assigned & Handled Column */}
          <section aria-label={t('substitutions.assignedColumn')} className="space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-black text-slate-900 flex items-center gap-2">
                <span>{t('substitutions.assignedColumn')}</span>
                <Badge variant="emerald" size="sm">{coveredCount}</Badge>
              </h2>
            </div>

            {assignedByPeriod.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-slate-200 bg-white/70 p-6 text-center text-xs text-slate-500">
                Assigned covers, free periods, and merged lessons appear here.
              </div>
            ) : (
              assignedByPeriod.map(([period, items]) => (
                <div key={`cov-${period}`} className="space-y-2.5">
                  <div className="text-xs font-bold uppercase tracking-wider text-slate-400 px-1">
                    {t('substitutions.periodHeading', { period })}
                  </div>
                  <AnimatePresence>
                    <div className="space-y-2.5">{items.map(renderLessonCard)}</div>
                  </AnimatePresence>
                </div>
              ))
            )}
          </section>
        </div>
      )}

      {/* Record Absence Modal */}
      <Modal
        isOpen={recordOpen}
        onClose={() => setRecordOpen(false)}
        title={t('substitutions.markAbsent')}
        maxWidth="max-w-lg"
      >
        {recordOpen && (
          <RecordAbsenceForm
            key={selectedDate}
            defaultDate={selectedDate}
            teachers={teachers}
            onClose={() => setRecordOpen(false)}
            onSuccess={() => reloadAll(selectedDate)}
          />
        )}
      </Modal>

      {/* Edit Absence Modal */}
      <Modal
        isOpen={Boolean(editTarget)}
        onClose={() => setEditTarget(null)}
        title={t('substitutions.editAbsence')}
      >
        {editTarget && (
          <EditAbsenceForm
            key={editTarget.id}
            absence={editTarget}
            onClose={() => setEditTarget(null)}
            onSuccess={() => reloadAll(selectedDate)}
          />
        )}
      </Modal>

      {/* Delete Absence Confirm */}
      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        onClose={() => !deleting && setDeleteTarget(null)}
        onConfirm={handleDeleteAbsence}
        isLoading={deleting}
        title={t('substitutions.confirmDeleteAbsenceTitle', { name: deleteTarget?.teacherFullName })}
        message={t('substitutions.confirmDeleteAbsenceMsg')}
        confirmText={t('common.delete')}
      />

      {/* Find Substitute Slide-over Drawer */}
      <FindSubstituteDrawer
        isOpen={Boolean(drawerContext)}
        onClose={() => setDrawerContext(null)}
        absence={drawerContext?.absence}
        entry={drawerContext?.entry}
        onAssigned={handleAssignedEntry}
      />
    </motion.div>
  );
};

export default SubstitutionsPage;
