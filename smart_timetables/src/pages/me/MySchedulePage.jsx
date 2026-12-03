import { useEffect, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  Calendar,
  ChevronLeft,
  ChevronRight,
  RefreshCw,
  ShieldAlert,
  Sparkles,
  BookOpen,
  MapPin,
  Users,
  Clock,
} from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import teacherSelfService from '../../services/teacherSelfService';
import teacherService from '../../services/teacherService';
import { getErrorMessage } from '../../api/client';
import { getLocalizedSubjectName } from '../../i18n';
import { pageVariants, stepSlideVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';

const shiftIsoDate = (isoDate, deltaDays) => {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return dt.toISOString().slice(0, 10);
};

const getMondayOfIsoWeek = (isoDate) => {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const day = dt.getUTCDay(); // 0 = Sun, 1 = Mon ... 6 = Sat
  const diffToMonday = day === 0 ? -6 : 1 - day;
  dt.setUTCDate(dt.getUTCDate() + diffToMonday);
  return dt.toISOString().slice(0, 10);
};

const MySchedulePage = () => {
  const { t, i18n } = useTranslation();
  const { user } = useAuth();
  const canPreviewTeacher = ['SCHOOL_ADMIN', 'COORDINATOR'].includes(user?.role);

  const [viewMode, setViewMode] = useState('today');
  const [selectedDate, setSelectedDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [direction, setDirection] = useState(1);
  const [previewTeacherId, setPreviewTeacherId] = useState('');
  const [teachers, setTeachers] = useState([]);

  const [todayData, setTodayData] = useState(null);
  const [weekData, setWeekData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);

  const touchStartXRef = useRef(null);
  const weekStart = useMemo(() => getMondayOfIsoWeek(selectedDate), [selectedDate]);

  useEffect(() => {
    if (!canPreviewTeacher) return;
    let active = true;
    teacherService
      .getTeachers({ size: 200 })
      .then((res) => {
        if (!active) return;
        const list = Array.isArray(res) ? res : res?.content || [];
        setTeachers(list);
      })
      .catch(() => {
        // Non-blocking for teacher preview list
      });
    return () => {
      active = false;
    };
  }, [canPreviewTeacher]);

  useEffect(() => {
    let active = true;
    const teacherIdArg = previewTeacherId || undefined;
    const req =
      viewMode === 'today'
        ? teacherSelfService.getMyToday(selectedDate, teacherIdArg)
        : teacherSelfService.getMyWeek(weekStart, teacherIdArg);

    req
      .then((data) => {
        if (!active) return;
        if (viewMode === 'today') {
          setTodayData(data || null);
        } else {
          setWeekData(data || null);
        }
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
  }, [viewMode, selectedDate, weekStart, previewTeacherId, refreshTick]);

  const navigateStep = (delta) => {
    const stepDays = viewMode === 'week' ? delta * 7 : delta;
    setDirection(delta >= 0 ? 1 : -1);
    setLoading(true);
    setError(null);
    setSelectedDate((prev) => shiftIsoDate(prev, stepDays));
  };

  const handleDateInput = (nextDate) => {
    if (!nextDate) return;
    setDirection(nextDate >= selectedDate ? 1 : -1);
    setLoading(true);
    setError(null);
    setSelectedDate(nextDate);
  };

  const handleViewChange = (nextMode) => {
    if (nextMode === viewMode) return;
    setLoading(true);
    setError(null);
    setViewMode(nextMode);
  };

  const handleTeacherPreviewChange = (nextTeacherId) => {
    setLoading(true);
    setError(null);
    setPreviewTeacherId(nextTeacherId);
  };

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const handleTouchStart = (e) => {
    if (e.touches && e.touches.length === 1) {
      touchStartXRef.current = e.touches[0].clientX;
    }
  };

  const handleTouchEnd = (e) => {
    if (touchStartXRef.current === null || !e.changedTouches?.length) return;
    const endX = e.changedTouches[0].clientX;
    const dx = endX - touchStartXRef.current;
    touchStartXRef.current = null;
    if (Math.abs(dx) >= 48) {
      navigateStep(dx < 0 ? 1 : -1);
    }
  };

  const teacherOptions = useMemo(() => {
    return [
      { value: '', label: t('meSchedule.previewTeacher') },
      ...teachers.map((item) => ({
        value: item.id,
        label: item.shortCode ? `${item.fullName} (${item.shortCode})` : item.fullName,
      })),
    ];
  }, [teachers, t]);

  const getSubjectTitle = (slot) =>
    getLocalizedSubjectName(
      {
        nameEn: slot.subjectNameEn,
        nameSi: slot.subjectNameSi,
        nameTa: slot.subjectNameTa,
        code: slot.subjectCode,
      },
      i18n.language
    );

  const renderSlotCard = (slot, keyPrefix = 'today') => {
    const isSub = slot.entryType === 'SUBSTITUTION';
    return (
      <div
        key={`${keyPrefix}-${slot.timeSlotId}-${slot.timetableEntryId || slot.substitutionId}`}
        className={`rounded-2xl border p-4 transition-shadow ${
          isSub
            ? 'border-2 border-amber-400 bg-amber-50/75 shadow-sm'
            : 'border-slate-200 bg-white hover:shadow-xs'
        }`}
      >
        <div className="flex flex-wrap items-start justify-between gap-2 mb-2.5">
          <div className="flex items-center gap-2">
            <span
              className={`inline-flex items-center justify-center px-2.5 py-1 rounded-xl text-xs font-bold ${
                isSub ? 'bg-amber-200 text-amber-950' : 'bg-slate-900 text-white'
              }`}
            >
              P{slot.periodNo}
            </span>
            {slot.startTime && slot.endTime && (
              <span className="inline-flex items-center gap-1 text-xs text-slate-600 font-medium">
                <Clock className="w-3.5 h-3.5 text-slate-400" aria-hidden="true" />
                {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
              </span>
            )}
          </div>

          <div className="flex items-center gap-1.5">
            {isSub ? (
              <Badge variant="warning">
                <Sparkles className="w-3 h-3 mr-1 inline" aria-hidden="true" />
                {t('meSchedule.coverDuty')}
              </Badge>
            ) : (
              <Badge variant="neutral">{t('meSchedule.regularLesson')}</Badge>
            )}
            {slot.teacherAbsentOnSlot && (
              <Badge variant="danger">{t('meSchedule.markedAbsent')}</Badge>
            )}
          </div>
        </div>

        <div className="sinhala-tamil-safe text-base font-bold text-slate-900 flex items-center gap-2">
          <BookOpen className="w-4 h-4 text-slate-400 shrink-0" aria-hidden="true" />
          <span>{getSubjectTitle(slot)}</span>
          {slot.subjectCode && (
            <span className="text-xs font-mono font-normal text-slate-500">
              ({slot.subjectCode})
            </span>
          )}
        </div>

        <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-700">
          {slot.classNames?.length > 0 && (
            <span className="inline-flex items-center gap-1 font-semibold text-slate-800">
              <Users className="w-3.5 h-3.5 text-slate-400" aria-hidden="true" />
              {slot.classNames.join(', ')}
            </span>
          )}
          {slot.roomName && (
            <span className="inline-flex items-center gap-1 text-slate-600">
              <MapPin className="w-3.5 h-3.5 text-slate-400" aria-hidden="true" />
              {slot.roomName}
            </span>
          )}
        </div>

        {isSub && slot.originalTeacherName && (
          <div className="mt-2.5 pt-2 border-t border-amber-200/80 text-xs font-medium text-amber-900">
            {t('meSchedule.coveringFor', { name: slot.originalTeacherName })}
            {slot.notes ? <span className="block text-amber-800 mt-0.5">{slot.notes}</span> : null}
          </div>
        )}
      </div>
    );
  };

  const todayRegularCount = useMemo(
    () => (todayData?.slots || []).filter((s) => s.entryType !== 'SUBSTITUTION').length,
    [todayData]
  );
  const todayCoverCount = useMemo(
    () => (todayData?.slots || []).filter((s) => s.entryType === 'SUBSTITUTION').length,
    [todayData]
  );

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="max-w-2xl mx-auto space-y-4 pb-8"
    >
      <PageHeader
        title={t('meSchedule.title')}
        subtitle={t('meSchedule.subtitle')}
        actions={
          <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
            {t('common.refresh')}
          </Button>
        }
      />

      {/* Mobile-first Controls Card */}
      <div className="bg-white rounded-2xl border border-slate-200 p-3 sm:p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div
            role="tablist"
            aria-label={t('meSchedule.title')}
            className="inline-flex bg-slate-100 p-1 rounded-xl"
          >
            <button
              type="button"
              role="tab"
              aria-selected={viewMode === 'today'}
              onClick={() => handleViewChange('today')}
              className={`px-3.5 py-1.5 rounded-lg text-sm font-semibold transition-colors cursor-pointer ${
                viewMode === 'today' ? 'bg-white text-indigo-700 shadow-xs' : 'text-slate-600'
              }`}
            >
              {t('meSchedule.todayTab')}
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={viewMode === 'week'}
              onClick={() => handleViewChange('week')}
              className={`px-3.5 py-1.5 rounded-lg text-sm font-semibold transition-colors cursor-pointer ${
                viewMode === 'week' ? 'bg-white text-indigo-700 shadow-xs' : 'text-slate-600'
              }`}
            >
              {t('meSchedule.weekTab')}
            </button>
          </div>

          <div className="flex items-center gap-1 bg-slate-50 border border-slate-200 rounded-xl p-1">
            <button
              type="button"
              onClick={() => navigateStep(-1)}
              aria-label={t('common.previous')}
              className="p-2 rounded-lg text-slate-600 hover:bg-white cursor-pointer"
            >
              <ChevronLeft className="w-4 h-4" aria-hidden="true" />
            </button>
            <Input
              type="date"
              aria-label={t('substitutions.pickDate')}
              value={selectedDate}
              onChange={(e) => handleDateInput(e.target.value)}
              className="w-36 border-0 bg-transparent py-1 text-sm focus:ring-0"
            />
            <button
              type="button"
              onClick={() => navigateStep(1)}
              aria-label={t('common.next')}
              className="p-2 rounded-lg text-slate-600 hover:bg-white cursor-pointer"
            >
              <ChevronRight className="w-4 h-4" aria-hidden="true" />
            </button>
          </div>
        </div>

        {canPreviewTeacher && (
          <Select
            value={previewTeacherId}
            onChange={(e) => handleTeacherPreviewChange(e.target.value)}
            options={teacherOptions}
            placeholder={null}
            aria-label={t('meSchedule.previewTeacher')}
          />
        )}

        <p className="text-[11px] text-slate-400 text-center sm:hidden">
          {t('meSchedule.swipeHint')}
        </p>
      </div>

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      <div onTouchStart={handleTouchStart} onTouchEnd={handleTouchEnd}>
        {loading ? (
          <CardGridSkeleton count={4} columns={1} />
        ) : (
          <AnimatePresence mode="wait" custom={direction}>
            {viewMode === 'today' ? (
              <motion.div
                key={`today-${selectedDate}-${previewTeacherId}`}
                custom={direction}
                variants={stepSlideVariants}
                initial="enter"
                animate="center"
                exit="exit"
                className="space-y-3"
              >
                {todayData && (
                  <>
                    <div className="bg-white rounded-2xl border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="text-xs font-medium text-slate-500">
                          {todayData.dayName} • {todayData.date}
                        </div>
                        <div className="text-base font-bold text-slate-900">
                          {todayData.teacherFullName || t('meSchedule.title')}
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <Badge variant="neutral">
                          {t('meSchedule.regularPeriods')}: {todayRegularCount}
                        </Badge>
                        {todayCoverCount > 0 && (
                          <Badge variant="warning">
                            {t('meSchedule.coverDuties')}: {todayCoverCount}
                          </Badge>
                        )}
                      </div>
                    </div>

                    {todayData.absent && (
                      <div className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 flex items-start gap-2.5 text-rose-900 text-sm">
                        <ShieldAlert className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" aria-hidden="true" />
                        <div>
                          <div className="font-semibold">
                            {t('meSchedule.markedAbsent')}
                            {todayData.fullDayAbsent ? ` (${t('substitutions.fullDay')})` : ''}
                          </div>
                          {todayData.absenceReason && (
                            <div className="text-xs text-rose-700 mt-0.5">
                              {todayData.absenceReason}
                            </div>
                          )}
                        </div>
                      </div>
                    )}

                    {(todayData.slots || []).length === 0 ? (
                      <EmptyState
                        icon={Calendar}
                        title={t('meSchedule.freeDayTitle')}
                        description={t('meSchedule.freeDayDesc')}
                      />
                    ) : (
                      <div className="space-y-2.5">
                        {todayData.slots.map((slot) => renderSlotCard(slot, 'today'))}
                      </div>
                    )}
                  </>
                )}
              </motion.div>
            ) : (
              <motion.div
                key={`week-${weekStart}-${previewTeacherId}`}
                custom={direction}
                variants={stepSlideVariants}
                initial="enter"
                animate="center"
                exit="exit"
                className="space-y-4"
              >
                {weekData && (
                  <>
                    <div className="bg-white rounded-2xl border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="text-xs font-medium text-slate-500">
                          {weekData.weekStart} – {weekData.weekEnd}
                        </div>
                        <div className="text-base font-bold text-slate-900">
                          {weekData.teacherFullName || t('meSchedule.title')}
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <Badge variant="neutral">
                          {t('meSchedule.regularPeriods')}: {weekData.regularPeriodsCount}
                        </Badge>
                        <Badge variant={weekData.substitutionDutiesCount > 0 ? 'warning' : 'neutral'}>
                          {t('meSchedule.coverDuties')}: {weekData.substitutionDutiesCount}
                        </Badge>
                      </div>
                    </div>

                    {(weekData.days || []).map((dayItem) => (
                      <section
                        key={dayItem.date}
                        className="bg-white rounded-2xl border border-slate-200 p-3.5 space-y-2.5"
                      >
                        <button
                          type="button"
                          onClick={() => {
                            setLoading(true);
                            setSelectedDate(dayItem.date);
                            setViewMode('today');
                          }}
                          className="w-full flex items-center justify-between text-left cursor-pointer group"
                        >
                          <div>
                            <span className="text-sm font-bold text-slate-900 group-hover:text-indigo-700 transition-colors">
                              {dayItem.dayName}
                            </span>
                            <span className="ml-2 text-xs text-slate-500">{dayItem.date}</span>
                          </div>
                          <div className="flex items-center gap-1.5">
                            {dayItem.absent && (
                              <Badge variant="danger">{t('meSchedule.markedAbsent')}</Badge>
                            )}
                            <Badge variant="neutral">{(dayItem.slots || []).length}</Badge>
                          </div>
                        </button>

                        {(dayItem.slots || []).length === 0 ? (
                          <p className="text-xs text-slate-400 italic py-1">
                            {t('meSchedule.freeDayTitle')}
                          </p>
                        ) : (
                          <div className="space-y-2">
                            {dayItem.slots.map((slot) => renderSlotCard(slot, dayItem.date))}
                          </div>
                        )}
                      </section>
                    ))}
                  </>
                )}
              </motion.div>
            )}
          </AnimatePresence>
        )}
      </div>
    </motion.div>
  );
};

export default MySchedulePage;
