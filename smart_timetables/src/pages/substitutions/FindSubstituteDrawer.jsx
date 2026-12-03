import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  UserCheck,
  Sparkles,
  Coffee,
  GitMerge,
  Trash2,
  AlertCircle,
} from 'lucide-react';
import substitutionService from '../../services/substitutionService';
import { getErrorMessage } from '../../api/client';
import { getLocalizedSubjectName } from '../../i18n';
import { useToast } from '../../hooks/useToast';
import {
  drawerSlideVariants,
  MOTION_DURATION,
  MOTION_EASE,
} from '../../motion';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import EmptyState from '../../components/common/EmptyState';
import { CardGridSkeleton } from '../../components/common/Skeleton';

export const FindSubstituteDrawer = ({
  isOpen,
  onClose,
  absence,
  entry,
  onAssigned,
}) => {
  const { t, i18n } = useTranslation();
  const toast = useToast();

  const [candidates, setCandidates] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [actionBusyId, setActionBusyId] = useState(null);
  const [actionError, setActionError] = useState('');
  const [notes, setNotes] = useState('');
  const [mergedIntoEntryId, setMergedIntoEntryId] = useState('');

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === 'Escape' && isOpen) onClose();
    };
    if (isOpen) {
      document.body.style.overflow = 'hidden';
      window.addEventListener('keydown', onKeyDown);
    } else {
      document.body.style.overflow = '';
    }
    return () => {
      document.body.style.overflow = '';
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [isOpen, onClose]);

  useEffect(() => {
    if (!isOpen || !absence?.id || !entry?.timetableEntryId) return;
    let active = true;
    substitutionService
      .getSuggestionsForEntry(absence.id, entry.timetableEntryId)
      .then((res) => {
        if (!active) return;
        setCandidates(Array.isArray(res?.candidates) ? res.candidates : []);
        setLoadError('');
        setActionError('');
        setNotes(entry.substitution?.notes || '');
        setMergedIntoEntryId(
          entry.substitution?.mergedIntoEntryId ? String(entry.substitution.mergedIntoEntryId) : ''
        );
      })
      .catch((err) => {
        if (active) setLoadError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [isOpen, absence?.id, entry]);

  const maxScore = candidates.reduce((max, c) => Math.max(max, c.score || 0), 100);

  const handleAssignCandidate = async (candidate) => {
    setActionBusyId(`assign-${candidate.teacherId}`);
    setActionError('');
    try {
      await substitutionService.assignSubstitution(absence.id, entry.timetableEntryId, {
        outcome: 'ASSIGNED',
        substituteTeacherId: candidate.teacherId,
        notes: notes.trim() || null,
      });
      toast.success(t('substitutions.assignedSuccess'));
      onAssigned?.(entry.timetableEntryId);
      onClose();
    } catch (err) {
      const msg = getErrorMessage(err);
      setActionError(msg);
      toast.error(msg);
    } finally {
      setActionBusyId(null);
    }
  };

  const handleOutcome = async (outcome) => {
    setActionBusyId(outcome);
    setActionError('');
    try {
      await substitutionService.assignSubstitution(absence.id, entry.timetableEntryId, {
        outcome,
        substituteTeacherId: null,
        mergedIntoEntryId:
          outcome === 'MERGE_CLASSES' && mergedIntoEntryId
            ? Number(mergedIntoEntryId)
            : null,
        notes: notes.trim() || null,
      });
      toast.success(t('substitutions.assignedSuccess'));
      onAssigned?.(entry.timetableEntryId);
      onClose();
    } catch (err) {
      const msg = getErrorMessage(err);
      setActionError(msg);
      toast.error(msg);
    } finally {
      setActionBusyId(null);
    }
  };

  const handleRemove = async () => {
    setActionBusyId('remove');
    setActionError('');
    try {
      await substitutionService.removeSubstitution(absence.id, entry.timetableEntryId);
      toast.success(t('substitutions.removeCover'));
      onAssigned?.(entry.timetableEntryId);
      onClose();
    } catch (err) {
      const msg = getErrorMessage(err);
      setActionError(msg);
      toast.error(msg);
    } finally {
      setActionBusyId(null);
    }
  };

  const subjectLabel = entry
    ? getLocalizedSubjectName(entry, i18n.language) || entry.subjectCode
    : '';

  return (
    <AnimatePresence>
      {isOpen && entry && (
        <div className="fixed inset-0 z-50 flex justify-end">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: MOTION_DURATION.instant }}
            className="fixed inset-0 bg-slate-900/40 backdrop-blur-xs"
            onClick={onClose}
          />

          <motion.aside
            variants={drawerSlideVariants}
            initial="initial"
            animate="animate"
            exit="exit"
            role="dialog"
            aria-modal="true"
            aria-label={t('substitutions.drawerTitle')}
            className="relative z-10 w-full max-w-xl bg-white h-full shadow-2xl border-l border-slate-200 flex flex-col sinhala-tamil-safe"
          >
            {/* Header */}
            <div className="px-6 py-4 border-b border-slate-200 flex items-start justify-between gap-3">
              <div>
                <h2 className="text-lg font-black text-slate-900">
                  {t('substitutions.drawerTitle')}
                </h2>
                <p className="text-xs text-slate-500 mt-0.5">
                  {subjectLabel} • {entry.classNames?.join(', ')} • {t('substitutions.periodHeading', { period: entry.periodNo })}
                </p>
              </div>
              <button
                type="button"
                onClick={onClose}
                aria-label={t('common.close')}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Body */}
            <div className="flex-1 overflow-y-auto p-6 space-y-5">
              {actionError && (
                <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-semibold flex items-start gap-2">
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                  <span>{actionError}</span>
                </div>
              )}

              {loadError && (
                <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-semibold">
                  {loadError}
                </div>
              )}

              {loading ? (
                <CardGridSkeleton cards={3} />
              ) : candidates.length === 0 ? (
                <EmptyState
                  icon={UserCheck}
                  title={t('substitutions.noCandidatesTitle')}
                  description={t('substitutions.noCandidatesDesc')}
                />
              ) : (
                <div className="space-y-3">
                  {candidates.map((cand, index) => {
                    const ratio = Math.min(1, Math.max(0.08, (cand.score || 0) / Math.max(1, maxScore)));
                    const isAssignedCurrent =
                      entry.substitution?.outcome === 'ASSIGNED' &&
                      entry.substitution?.substituteTeacherId === cand.teacherId;

                    return (
                      <div
                        key={cand.teacherId}
                        className={`rounded-2xl border p-4 transition-colors ${
                          isAssignedCurrent
                            ? 'border-emerald-400 bg-emerald-50/40'
                            : index === 0
                              ? 'border-indigo-200 bg-indigo-50/30'
                              : 'border-slate-200 bg-white'
                        }`}
                      >
                        <div className="flex items-start justify-between gap-3 mb-2">
                          <div>
                            <div className="flex items-center gap-2 flex-wrap">
                              <span className="font-bold text-slate-900 text-sm">
                                {cand.fullName}
                              </span>
                              {cand.shortCode && (
                                <span className="text-[11px] font-mono px-1.5 py-0.5 rounded bg-slate-100 text-slate-600">
                                  {cand.shortCode}
                                </span>
                              )}
                              <Badge
                                variant={cand.qualified ? 'emerald' : 'slate'}
                                size="sm"
                              >
                                {cand.qualified
                                  ? t('substitutions.qualifiedBadge')
                                  : t('substitutions.fallbackBadge')}
                              </Badge>
                            </div>
                            <div className="text-[11px] text-slate-500 mt-1 flex flex-wrap gap-3">
                              <span>{t('substitutions.weeklyLoad', { count: cand.weeklyLoad })}</span>
                              <span>{t('substitutions.dailyLoad', { count: cand.dailyLoad })}</span>
                              <span>{t('substitutions.recentSubs', { count: cand.recentSubstitutions })}</span>
                            </div>
                          </div>

                          <Button
                            variant={isAssignedCurrent ? 'secondary' : 'primary'}
                            size="sm"
                            isLoading={actionBusyId === `assign-${cand.teacherId}`}
                            disabled={Boolean(actionBusyId) || isAssignedCurrent}
                            onClick={() => handleAssignCandidate(cand)}
                          >
                            <Sparkles className="w-3.5 h-3.5 mr-1" />
                            {isAssignedCurrent ? t('substitutions.outcomeAssigned') : t('substitutions.assignCover')}
                          </Button>
                        </div>

                        {/* Animated Match-Score Bar (scaleX only) */}
                        <div className="mt-2.5 space-y-1">
                          <div className="flex items-center justify-between text-[11px] font-semibold">
                            <span className="text-slate-500">{t('substitutions.matchScore')}</span>
                            <span className="text-indigo-700">{cand.score}</span>
                          </div>
                          <div className="h-2 w-full rounded-full bg-slate-100 overflow-hidden">
                            <motion.div
                              initial={{ scaleX: 0 }}
                              animate={{ scaleX: ratio }}
                              transition={{ duration: MOTION_DURATION.normal, ease: MOTION_EASE }}
                              style={{ transformOrigin: 'left' }}
                              className={`h-full w-full rounded-full ${
                                cand.qualified ? 'bg-indigo-600' : 'bg-slate-400'
                              }`}
                            />
                          </div>
                        </div>

                        {/* Reasons chips */}
                        {cand.reasons?.length > 0 && (
                          <div className="mt-3 flex flex-wrap gap-1.5">
                            {cand.reasons.map((reason, rIdx) => (
                              <span
                                key={rIdx}
                                className="text-[11px] px-2 py-0.5 rounded-lg bg-slate-100 text-slate-700 border border-slate-200/70"
                              >
                                {reason}
                              </span>
                            ))}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}

              {/* No Cover / Merge Classes / Notes */}
              <div className="rounded-2xl border border-slate-200 bg-slate-50/70 p-4 space-y-3">
                <Input
                  label={t('substitutions.notesOptional')}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  placeholder="e.g. Revision worksheet or combined in Hall B"
                />
                <Input
                  label={t('substitutions.mergeTargetEntry')}
                  type="number"
                  value={mergedIntoEntryId}
                  onChange={(e) => setMergedIntoEntryId(e.target.value)}
                  placeholder="Optional timetableEntryId"
                />
                <div className="flex flex-wrap gap-2 pt-1">
                  <Button
                    variant="outline"
                    size="sm"
                    isLoading={actionBusyId === 'FREE_PERIOD'}
                    disabled={Boolean(actionBusyId)}
                    onClick={() => handleOutcome('FREE_PERIOD')}
                  >
                    <Coffee className="w-3.5 h-3.5 mr-1.5 text-amber-600" />
                    {t('substitutions.noCoverFreePeriod')}
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    isLoading={actionBusyId === 'MERGE_CLASSES'}
                    disabled={Boolean(actionBusyId)}
                    onClick={() => handleOutcome('MERGE_CLASSES')}
                  >
                    <GitMerge className="w-3.5 h-3.5 mr-1.5 text-purple-600" />
                    {t('substitutions.mergeClasses')}
                  </Button>
                  {entry.substitution && (
                    <Button
                      variant="danger"
                      size="sm"
                      isLoading={actionBusyId === 'remove'}
                      disabled={Boolean(actionBusyId)}
                      onClick={handleRemove}
                    >
                      <Trash2 className="w-3.5 h-3.5 mr-1.5" />
                      {t('substitutions.removeCover')}
                    </Button>
                  )}
                </div>
              </div>
            </div>
          </motion.aside>
        </div>
      )}
    </AnimatePresence>
  );
};

export default FindSubstituteDrawer;
