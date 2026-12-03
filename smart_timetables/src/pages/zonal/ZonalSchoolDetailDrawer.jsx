import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import { X, ShieldCheck, BookOpen, CheckCircle2, Clock } from 'lucide-react';
import zonalService from '../../services/zonalService';
import { getErrorMessage } from '../../api/client';
import { drawerSlideVariants } from '../../motion';
import Badge from '../../components/common/Badge';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';

const STATUS_VARIANT = {
  PUBLISHED: 'success',
  DRAFT: 'warning',
  NONE: 'danger',
};

const ZonalSchoolDetailBody = ({ schoolSummary }) => {
  const { t } = useTranslation();
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    let active = true;
    zonalService
      .getSchoolDetail(schoolSummary.schoolId)
      .then((res) => {
        if (!active) return;
        setDetail(res || null);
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
  }, [schoolSummary.schoolId]);

  const summary = detail?.summary || schoolSummary;
  const gaps = detail?.subjectCoverageGaps || [];

  const statusLabel =
    summary.timetableStatus === 'PUBLISHED'
      ? t('zonal.statusPublished')
      : summary.timetableStatus === 'DRAFT'
      ? t('zonal.statusDraft')
      : t('zonal.statusNone');

  return (
    <div className="space-y-5">
      <div className="rounded-xl border border-indigo-100 bg-indigo-50/60 px-3.5 py-2.5 flex items-start gap-2.5 text-xs text-indigo-900">
        <ShieldCheck className="w-4 h-4 text-indigo-600 shrink-0 mt-0.5" aria-hidden="true" />
        <span>{t('zonal.detailPiiNote')}</span>
      </div>

      <div className="space-y-1.5">
        <div className="flex flex-wrap items-center gap-2">
          <Badge variant={STATUS_VARIANT[summary.timetableStatus] || 'neutral'}>
            {statusLabel}
          </Badge>
          {summary.schoolType && <Badge variant="neutral">{summary.schoolType}</Badge>}
          {summary.censusNo && (
            <span className="text-xs font-mono text-slate-500">#{summary.censusNo}</span>
          )}
        </div>
        <h3 className="text-lg font-bold text-slate-900">{summary.schoolName}</h3>
        <p className="text-xs text-slate-500">
          {[summary.zone, summary.district, summary.province].filter(Boolean).join(' • ') || '—'}
        </p>
      </div>

      {error && <ErrorAlert message={error} />}

      <div className="grid grid-cols-2 gap-3">
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500">{t('zonal.teachersCount')}</div>
          <div className="text-lg font-bold text-slate-900 mt-0.5">{summary.teacherCount}</div>
        </div>
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500">{t('zonal.classesCount')}</div>
          <div className="text-lg font-bold text-slate-900 mt-0.5">{summary.classCount}</div>
        </div>
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500">{t('zonal.colLoad')}</div>
          <div className="text-lg font-bold text-slate-900 mt-0.5">
            {Number(summary.averageTeacherLoad || 0).toFixed(1)} / {summary.maxTeacherLoad}
          </div>
        </div>
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500">{t('zonal.noLessonTeachers')}</div>
          <div className="text-lg font-bold text-slate-900 mt-0.5">
            {summary.teachersWithNoLessonsCount}
          </div>
        </div>
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500">{t('zonal.substitutionsCount')}</div>
          <div className="text-lg font-bold text-slate-900 mt-0.5">{summary.substitutionCount}</div>
        </div>
        <div className="rounded-xl border border-slate-200 p-3">
          <div className="text-xs text-slate-500 flex items-center gap-1">
            <Clock className="w-3 h-3" aria-hidden="true" />
            <span>{t('zonal.lastActivity')}</span>
          </div>
          <div className="text-xs font-semibold text-slate-800 mt-1">
            {summary.lastActivityAt
              ? new Date(summary.lastActivityAt).toLocaleString()
              : t('platform.never')}
          </div>
        </div>
      </div>

      <div className="space-y-2.5 pt-2 border-t border-slate-200">
        <div className="flex items-center justify-between">
          <h4 className="text-sm font-bold text-slate-900 flex items-center gap-1.5">
            <BookOpen className="w-4 h-4 text-slate-500" aria-hidden="true" />
            <span>{t('zonal.uncoveredSubjectsTitle')}</span>
          </h4>
          <Badge variant={gaps.length > 0 ? 'danger' : 'success'}>{gaps.length}</Badge>
        </div>

        {loading ? (
          <CardGridSkeleton count={2} columns={1} />
        ) : gaps.length === 0 ? (
          <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 px-3.5 py-3 flex items-center gap-2 text-xs font-medium text-emerald-800">
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" aria-hidden="true" />
            <span>{t('zonal.noUncoveredSubjects')}</span>
          </div>
        ) : (
          <ul className="space-y-1.5">
            {gaps.map((gap) => (
              <li
                key={gap.subjectCode}
                className="rounded-xl border border-rose-200 bg-rose-50/50 px-3 py-2 flex items-center justify-between text-xs"
              >
                <span className="font-medium text-slate-900">{gap.subjectNameEn}</span>
                <span className="font-mono text-rose-700 font-semibold">{gap.subjectCode}</span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
};

export const ZonalSchoolDetailDrawer = ({ isOpen, schoolSummary, onClose }) => {
  const { t } = useTranslation();

  useEffect(() => {
    if (!isOpen) return undefined;
    const onKeyDown = (e) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, onClose]);

  return (
    <AnimatePresence>
      {isOpen && schoolSummary && (
        <div className="fixed inset-0 z-50 flex justify-end">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={onClose}
            className="fixed inset-0 bg-slate-900/40 backdrop-blur-xs"
          />

          <motion.div
            role="dialog"
            aria-modal="true"
            aria-label={t('zonal.detailTitle')}
            variants={drawerSlideVariants}
            initial="initial"
            animate="animate"
            exit="exit"
            className="relative z-10 w-full max-w-md bg-white h-full shadow-2xl border-l border-slate-200 flex flex-col"
          >
            <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200">
              <h2 className="text-base font-bold text-slate-900">{t('zonal.detailTitle')}</h2>
              <button
                type="button"
                onClick={onClose}
                aria-label={t('common.close')}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <X className="w-5 h-5" aria-hidden="true" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-5">
              <ZonalSchoolDetailBody key={schoolSummary.schoolId} schoolSummary={schoolSummary} />
            </div>
          </motion.div>
        </div>
      )}
    </AnimatePresence>
  );
};

export default ZonalSchoolDetailDrawer;
