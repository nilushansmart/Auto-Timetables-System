import { useState, useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import Select from '../../components/common/Select';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import TimetableSlotCell from '../../components/timetable/TimetableSlotCell';
import { useAuth } from '../../hooks/useAuth';
import { useToast } from '../../hooks/useToast';
import { GraduationCap } from 'lucide-react';
import masterService from '../../services/masterService';
import timetableService from '../../services/timetableService';

export const ClassTimetableView = ({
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
  onSelectedClassChange,
  viewDayOfWeek = null,
  substitutionByEntryId = {},
}) => {
  const { t } = useTranslation();
  const [classes, setClasses] = useState([]);
  const [selectedClassId, setSelectedClassId] = useState('');
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const { isTeacher } = useAuth();
  const toast = useToast();

  useEffect(() => {
    const fetchClasses = async () => {
      try {
        const clsData = await masterService.getClasses(null, { size: 100 });
        const list = Array.isArray(clsData) ? clsData : clsData.content || [];
        setClasses(list);
        if (list.length > 0) {
          const defaultId = String(list[0].id);
          setSelectedClassId((prev) => {
            const next = prev || defaultId;
            onSelectedClassChange?.(next);
            return next;
          });
        }
      } catch {
        toast.error('Failed to load classes');
      }
    };
    fetchClasses();
  }, [toast, onSelectedClassChange]);

  useEffect(() => {
    const fetchEntries = async () => {
      if (!versionId || !selectedClassId) return;
      setLoading(true);
      setError('');
      try {
        const data = await timetableService.getEntriesByClass(
          Number(versionId),
          Number(selectedClassId),
          lessonLookup
        );
        setEntries(data || []);
      } catch (err) {
        setError(err.response?.data?.message || 'Failed to load class timetable entries');
      } finally {
        setLoading(false);
      }
    };
    fetchEntries();
  }, [versionId, selectedClassId, refreshKey, lessonLookup]);

  const days = [1, 2, 3, 4, 5];
  const periods = Array.from(new Set(timeSlots.map((s) => s.periodNo))).sort((a, b) => a - b);
  const gridStyle = {
    gridTemplateColumns: `115px repeat(${Math.max(1, periods.length)}, minmax(140px, 1fr))`,
  };

  return (
    <div className="space-y-4">
      <div className="no-print flex items-center gap-3 max-w-xs">
        <Select
          id="class-view-select"
          label={t('timetable.selectClass')}
          value={selectedClassId}
          onChange={(e) => {
            setSelectedClassId(e.target.value);
            onSelectedClassChange?.(e.target.value);
          }}
          options={classes.map((c) => ({
            value: String(c.id),
            label: `${c.name}${c.gradeNo ? ` (Grade ${c.gradeNo})` : ''}`,
          }))}
          placeholder={t('timetable.chooseClass')}
        />
      </div>

      {error && <ErrorAlert title="Could not load class schedule" message={error} />}

      {loading ? (
        <div className="flex justify-center py-20">
          <Spinner size="lg" />
        </div>
      ) : !selectedClassId ? (
        <EmptyState
          icon={GraduationCap}
          title={t('timetable.selectClass')}
          description={t('timetable.chooseClass')}
        />
      ) : periods.length === 0 ? (
        <EmptyState
          icon={GraduationCap}
          title={t('nav.timeGrid')}
          description={t('timetable.chooseClass')}
        />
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
                        perspective="class"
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

export default ClassTimetableView;
