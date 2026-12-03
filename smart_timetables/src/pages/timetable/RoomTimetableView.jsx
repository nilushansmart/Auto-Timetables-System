import { useState, useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import Select from '../../components/common/Select';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import TimetableSlotCell from '../../components/timetable/TimetableSlotCell';
import { useAuth } from '../../hooks/useAuth';
import { DoorOpen } from 'lucide-react';
import timetableService from '../../services/timetableService';

export const RoomTimetableView = ({
  versionId,
  timeSlots = [],
  rooms = [],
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
  onSelectedRoomChange,
  viewDayOfWeek = null,
  substitutionByEntryId = {},
}) => {
  const { t } = useTranslation();
  const [selectedRoomId, setSelectedRoomId] = useState('');
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const { isTeacher } = useAuth();
  const activeRoomId = selectedRoomId || (rooms.length > 0 ? String(rooms[0].id) : '');

  useEffect(() => {
    if (activeRoomId) {
      onSelectedRoomChange?.(activeRoomId);
    }
  }, [activeRoomId, onSelectedRoomChange]);

  useEffect(() => {
    const fetchEntries = async () => {
      if (!versionId || !activeRoomId) return;
      setLoading(true);
      setError('');
      try {
        const data = await timetableService.getEntriesByRoom(
          Number(versionId),
          Number(activeRoomId),
          lessonLookup
        );
        setEntries(data || []);
      } catch (err) {
        setError(err.response?.data?.message || 'Failed to load room timetable entries');
      } finally {
        setLoading(false);
      }
    };
    fetchEntries();
  }, [versionId, activeRoomId, refreshKey, lessonLookup]);

  const days = [1, 2, 3, 4, 5];
  const visibleDays = viewDayOfWeek ? [viewDayOfWeek] : days;
  const periods = Array.from(new Set(timeSlots.map((s) => s.periodNo))).sort((a, b) => a - b);
  const gridStyle = {
    gridTemplateColumns: `115px repeat(${Math.max(1, periods.length)}, minmax(140px, 1fr))`,
  };

  return (
    <div className="space-y-4">
      <div className="no-print max-w-xs">
        <Select
          id="room-view-select"
          label={t('timetable.selectRoom')}
          value={activeRoomId}
          onChange={(e) => {
            setSelectedRoomId(e.target.value);
            onSelectedRoomChange?.(e.target.value);
          }}
          options={rooms.map((r) => ({
            value: String(r.id),
            label: `${r.name} (${r.type})`,
          }))}
          placeholder={t('timetable.chooseRoom')}
        />
      </div>

      {error && <ErrorAlert title="Could not load room schedule" message={error} />}

      {loading ? (
        <div className="flex justify-center py-20">
          <Spinner size="lg" />
        </div>
      ) : !activeRoomId ? (
        <EmptyState
          icon={DoorOpen}
          title={t('timetable.selectRoom')}
          description={t('timetable.chooseRoom')}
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
              {visibleDays.map((dayNum) => (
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
                          onMoveEntry(draggedEntry, targetSlot.id, Number(activeRoomId))
                        }
                        canEdit={!isTeacher()}
                        onMoveClick={onMoveClick}
                        onDeleteClick={onDeleteClick}
                        onTogglePin={onTogglePin}
                        onDragStartEntry={(entry) =>
                          onDragStartEntry?.(entry, Number(activeRoomId))
                        }
                        onDragEndEntry={onDragEndEntry}
                        draggingEntry={draggingEntry}
                        conflictInfo={dragConflictsBySlotId[slot.id] || null}
                        perspective="room"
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

export default RoomTimetableView;
