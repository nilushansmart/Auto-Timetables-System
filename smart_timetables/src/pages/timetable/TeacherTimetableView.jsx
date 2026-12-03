import { useState, useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import Select from '../../components/common/Select';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import TimetableSlotCell from '../../components/timetable/TimetableSlotCell';
import Badge from '../../components/common/Badge';
import { useAuth } from '../../hooks/useAuth';
import { useToast } from '../../hooks/useToast';
import { Users, Smartphone, LayoutGrid, Lock } from 'lucide-react';
import teacherService from '../../services/teacherService';
import timetableService from '../../services/timetableService';
import { getLocalizedSubjectName } from '../../i18n';

export const TeacherTimetableView = ({
  versionId,
  timeSlots = [],
  lessonLookup,
  refreshKey,
  onMoveEntry,
  onMoveClick,
  onDeleteClick,
  onTogglePin,
  onDragStartEntry,
  onDragEndEntry,
  draggingEntry,
  dragConflictsBySlotId = {},
  onSelectedTeacherChange,
  viewDayOfWeek = null,
  substitutionByEntryId = {},
}) => {
  const { t, i18n } = useTranslation();
  const { user, isTeacher } = useAuth();
  const [teachers, setTeachers] = useState([]);
  const [selectedTeacherId, setSelectedTeacherId] = useState('');
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [mobileDay, setMobileDay] = useState(1);
  const [mobileView, setMobileView] = useState(false);

  const toast = useToast();

  useEffect(() => {
    const fetchTeachers = async () => {
      try {
        const tData = await teacherService.getTeachers({ size: 100 });
        const list = tData.content || [];
        setTeachers(list);

        if (isTeacher() && user?.email) {
          const matched = list.find((item) => item.email === user.email);
          if (matched) {
            const matchedId = String(matched.id);
            setSelectedTeacherId(matchedId);
            onSelectedTeacherChange?.(matchedId);
            return;
          }
        }

        if (list.length > 0) {
          const defaultId = String(list[0].id);
          setSelectedTeacherId((prev) => {
            const next = prev || defaultId;
            onSelectedTeacherChange?.(next);
            return next;
          });
        }
      } catch {
        toast.error('Failed to load teachers');
      }
    };
    fetchTeachers();
  }, [user, isTeacher, toast, onSelectedTeacherChange]);

  useEffect(() => {
    const fetchEntries = async () => {
      if (!versionId || !selectedTeacherId) return;
      setLoading(true);
      setError('');
      try {
        const data = await timetableService.getEntriesByTeacher(
          Number(versionId),
          Number(selectedTeacherId),
          lessonLookup
        );
        setEntries(data || []);
      } catch (err) {
        setError(err.response?.data?.message || 'Failed to load teacher timetable entries');
      } finally {
        setLoading(false);
      }
    };
    fetchEntries();
  }, [versionId, selectedTeacherId, refreshKey, lessonLookup]);

  const days = [1, 2, 3, 4, 5];
  const periods = Array.from(new Set(timeSlots.map((s) => s.periodNo))).sort((a, b) => a - b);
  const gridStyle = {
    gridTemplateColumns: `115px repeat(${Math.max(1, periods.length)}, minmax(140px, 1fr))`,
  };

  return (
    <div className="space-y-4">
      <div className="no-print flex flex-col sm:flex-row items-start sm:items-end justify-between gap-3">
        <div className="max-w-xs w-full">
          <Select
            id="teacher-view-select"
            label={t('timetable.selectTeacher')}
            value={selectedTeacherId}
            onChange={(e) => {
              setSelectedTeacherId(e.target.value);
              onSelectedTeacherChange?.(e.target.value);
            }}
            options={teachers.map((item) => ({
              value: String(item.id),
              label: `${item.fullName} (${item.shortCode || 'Teacher'})`,
            }))}
            disabled={isTeacher() && !!selectedTeacherId}
            placeholder={t('timetable.chooseTeacher')}
          />
        </div>

        <div className="flex items-center gap-2 text-xs font-semibold">
          <button
            type="button"
            onClick={() => setMobileView(false)}
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg border transition-all cursor-pointer ${
              !mobileView
                ? 'bg-indigo-50 border-indigo-200 text-indigo-700'
                : 'bg-white border-slate-200 text-slate-500'
            }`}
          >
            <LayoutGrid className="w-4 h-4" />
            <span className="hidden sm:inline">{t('timetable.weeklyGrid')}</span>
          </button>
          <button
            type="button"
            onClick={() => setMobileView(true)}
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg border transition-all cursor-pointer ${
              mobileView
                ? 'bg-indigo-50 border-indigo-200 text-indigo-700'
                : 'bg-white border-slate-200 text-slate-500'
            }`}
          >
            <Smartphone className="w-4 h-4" />
            <span>{t('timetable.mobileCards')}</span>
          </button>
        </div>
      </div>

      {error && <ErrorAlert title="Could not load teacher schedule" message={error} />}

      {loading ? (
        <div className="flex justify-center py-20">
          <Spinner size="lg" />
        </div>
      ) : !selectedTeacherId ? (
        <EmptyState
          icon={Users}
          title={t('timetable.selectTeacher')}
          description={t('timetable.chooseTeacher')}
        />
      ) : mobileView ? (
        <div className="space-y-4">
          <div className="flex items-center justify-between gap-1 p-1 bg-slate-100 rounded-2xl overflow-x-auto">
            {days.map((dNum) => (
              <button
                key={dNum}
                type="button"
                onClick={() => setMobileDay(dNum)}
                className={`flex-1 py-2 px-3 text-xs font-bold rounded-xl transition-all cursor-pointer text-center ${
                  mobileDay === dNum
                    ? 'bg-white text-indigo-700 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {t(`common.days.${dNum}`)}
              </button>
            ))}
          </div>

          <div className="space-y-3">
            {periods.map((p) => {
              const slot = timeSlots.find(
                (s) => s.dayOfWeek === mobileDay && s.periodNo === p
              );
              if (!slot) return null;

              const slotEntries = entries.filter((e) => e.timeSlot?.id === slot.id);
              const isTeaching = slot.slotType === 'TEACHING';

              return (
                <div
                  key={slot.id}
                  className={`p-4 rounded-2xl border transition-all ${
                    !isTeaching
                      ? 'bg-slate-50 border-slate-200 opacity-75'
                      : slotEntries.length > 0
                      ? 'bg-white border-indigo-100 shadow-xs ring-1 ring-indigo-50'
                      : 'bg-white border-slate-200'
                  }`}
                >
                  <div className="flex items-center justify-between mb-2 pb-2 border-b border-slate-100">
                    <span className="font-bold text-xs text-slate-700">
                      {t('common.period')} {slot.periodNo}
                    </span>
                    <span className="text-xs font-mono text-slate-400">
                      {slot.startTime?.substring(0, 5)} - {slot.endTime?.substring(0, 5)}
                    </span>
                  </div>

                  {!isTeaching ? (
                    <div className="text-xs font-bold uppercase tracking-wider text-slate-400">
                      {slot.slotType}
                    </div>
                  ) : slotEntries.length > 0 ? (
                    slotEntries.map((e) => (
                      <div key={e.id} className="space-y-1 sinhala-tamil-safe">
                        <div className="flex items-center justify-between gap-2">
                          <span className="font-black text-sm text-indigo-950">
                            {getLocalizedSubjectName(e, i18n.language)} ({e.lesson?.subject?.code})
                          </span>
                          <div className="flex items-center gap-1.5">
                            {e.isPinned && (
                              <Badge variant="amber" size="sm">
                                <Lock className="w-3 h-3 mr-1" />
                                {t('timetable.pinned')}
                              </Badge>
                            )}
                            {e.room && (
                              <Badge variant="emerald" size="sm">
                                {e.room.name}
                              </Badge>
                            )}
                          </div>
                        </div>
                        <div className="text-xs text-slate-600">
                          {e.lesson?.classGroups?.map((c) => c.name).join(', ')}
                        </div>
                      </div>
                    ))
                  ) : (
                    <div className="text-xs text-slate-400 italic">{t('common.freePeriod')}</div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      ) : (
        <div className="print-grid-container overflow-x-auto rounded-2xl border border-slate-200 bg-white shadow-xs p-4">
          <div style={{ minWidth: `${125 + periods.length * 145}px` }}>
            <div style={gridStyle} className="grid gap-2 pb-3 mb-2 border-b border-slate-100 text-center">
              <div className="font-bold text-xs uppercase tracking-wider text-slate-400 p-2">
                {t('common.day')}
              </div>
              {periods.map((p) => {
                const sampleSlot = timeSlots.find((s) => s.periodNo === p);
                return (
                  <div key={p} className="p-2 rounded-xl bg-slate-50 font-bold text-xs text-slate-700">
                    <div>{t('common.period')} {p}</div>
                    {sampleSlot && (
                      <div className="text-[10px] font-normal text-slate-400">
                        {sampleSlot.startTime?.substring(0, 5)} - {sampleSlot.endTime?.substring(0, 5)}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            <div className="space-y-2">
              {(viewDayOfWeek ? [viewDayOfWeek] : days).map((dayNum) => (
                <div key={dayNum} style={gridStyle} className="grid gap-2 items-stretch">
                  <div className="flex flex-col items-center justify-center p-2 rounded-xl bg-slate-50/80 border border-slate-100 font-bold text-xs text-slate-800 text-center sinhala-tamil-safe">
                    <span>{t(`common.days.${dayNum}`)}</span>
                  </div>

                  {periods.map((p) => {
                    const slot = timeSlots.find(
                      (s) => s.dayOfWeek === dayNum && s.periodNo === p
                    );

                    if (!slot) {
                      return (
                        <div
                          key={`${dayNum}-${p}`}
                          className="min-h-[92px] rounded-xl bg-slate-50/30 border border-slate-100/50"
                        />
                      );
                    }

                    const slotEntries = entries.filter((e) => e.timeSlot?.id === slot.id);

                    return (
                      <TimetableSlotCell
                        key={slot.id}
                        dayOfWeek={dayNum}
                        timeSlot={slot}
                        entries={slotEntries}
                        onDropEntry={(draggedEntry, targetSlot) =>
                          onMoveEntry(draggedEntry, targetSlot.id)
                        }
                        canEdit={!isTeacher()}
                        onMoveClick={onMoveClick}
                        onDeleteClick={onDeleteClick}
                        onTogglePin={onTogglePin}
                        onDragStartEntry={(entry) => onDragStartEntry?.(entry)}
                        onDragEndEntry={onDragEndEntry}
                        draggingEntry={draggingEntry}
                        conflictInfo={dragConflictsBySlotId[slot.id] || null}
                        perspective="teacher"
                        substitutionByEntryId={substitutionByEntryId}
                      />
                    );
                  })}
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default TeacherTimetableView;
