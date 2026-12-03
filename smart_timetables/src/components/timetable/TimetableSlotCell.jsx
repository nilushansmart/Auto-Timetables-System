import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import LessonCard from './LessonCard';
import { Layers, AlertCircle, CheckCircle2 } from 'lucide-react';

const CLASH_SHORT_LABELS = {
  TEACHER_DOUBLE_BOOKING: 'Teacher clash',
  ROOM_DOUBLE_BOOKING: 'Room clash',
  CLASS_DOUBLE_BOOKING: 'Class clash',
  TEACHER_UNAVAILABLE: 'Teacher unavailable',
  NON_TEACHING_SLOT: 'Break / non-teaching',
};

export const TimetableSlotCell = ({
  dayOfWeek,
  timeSlot,
  entries = [],
  onDropEntry,
  canEdit = true,
  onMoveClick,
  onDeleteClick,
  onTogglePin,
  onDragStartEntry,
  onDragEndEntry,
  draggingEntry = null,
  conflictInfo = null,
  perspective = 'class',
  substitutionByEntryId = {},
}) => {
  const { t } = useTranslation();
  const [isDragOver, setIsDragOver] = useState(false);

  const isTeaching = timeSlot.slotType === 'TEACHING';
  const isDragActive = Boolean(draggingEntry);
  const isSourceSlot = Boolean(draggingEntry && draggingEntry.timeSlot?.id === timeSlot.id);

  const groupedRender = (() => {
    if (entries.length <= 1) {
      return { groups: [], singles: entries };
    }

    const byGroup = new Map();
    const fallbackGroup = [];
    for (const entry of entries) {
      if (entry.lessonGroupId != null) {
        const key = String(entry.lessonGroupId);
        if (!byGroup.has(key)) byGroup.set(key, []);
        byGroup.get(key).push(entry);
      } else {
        fallbackGroup.push(entry);
      }
    }

    const groups = [];
    const singles = [];
    for (const [key, list] of byGroup.entries()) {
      if (list.length > 1) {
        groups.push({
          key,
          label: list[0].lessonGroupName || t('timetable.parallelGroup'),
          items: list,
        });
      } else {
        singles.push(list[0]);
      }
    }

    if (fallbackGroup.length > 1) {
      groups.push({
        key: 'parallel-shared',
        label: t('timetable.parallelBasket'),
        items: fallbackGroup,
      });
    } else if (fallbackGroup.length === 1 && groups.length === 0) {
      return {
        groups: [
          {
            key: 'parallel-combined',
            label: entries.find((e) => e.lessonGroupName)?.lessonGroupName || t('timetable.parallelGroup'),
            items: entries,
          },
        ],
        singles: [],
      };
    } else {
      singles.push(...fallbackGroup);
    }

    return { groups, singles };
  })();

  const handleDragOver = (e) => {
    if (!canEdit || !isTeaching) return;
    e.preventDefault();
    e.dataTransfer.dropEffect = 'move';
    setIsDragOver(true);
  };

  const handleDragLeave = () => {
    setIsDragOver(false);
  };

  const handleDrop = (e) => {
    if (!canEdit || !isTeaching) return;
    e.preventDefault();
    setIsDragOver(false);
    try {
      const dataStr = e.dataTransfer.getData('application/json');
      if (dataStr) {
        const { entry } = JSON.parse(dataStr);
        if (entry && entry.timeSlot?.id !== timeSlot.id) {
          onDropEntry(entry, timeSlot);
        }
      }
    } catch (err) {
      console.error('Failed to parse dropped entry data', err);
    }
  };

  if (!isTeaching) {
    return (
      <div
        className={`h-full min-h-[92px] p-2 rounded-xl border flex flex-col items-center justify-center text-center transition-all ${
          isDragActive
            ? 'bg-slate-200/70 border-slate-300 opacity-65'
            : 'bg-slate-100/70 border-slate-200/80'
        }`}
      >
        <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
          {timeSlot.slotType}
        </span>
        <span className="text-[10px] text-slate-400">
          {timeSlot.startTime?.substring(0, 5)} - {timeSlot.endTime?.substring(0, 5)}
        </span>
      </div>
    );
  }

  let dragRingClasses = 'border-slate-200 bg-white hover:border-slate-300';
  if (isDragOver) {
    if (conflictInfo?.hasClash) {
      dragRingClasses = 'border-rose-500 bg-rose-100/80 ring-2 ring-rose-300 scale-[1.01]';
    } else {
      dragRingClasses = 'border-indigo-500 bg-indigo-50/70 ring-2 ring-indigo-200 scale-[1.01]';
    }
  } else if (isDragActive && !isSourceSlot && conflictInfo) {
    if (conflictInfo.hasClash) {
      dragRingClasses = 'border-rose-300 bg-rose-50/70 ring-1 ring-rose-200';
    } else {
      dragRingClasses = 'border-emerald-300 bg-emerald-50/40 ring-1 ring-emerald-200';
    }
  } else if (isSourceSlot) {
    dragRingClasses = 'border-indigo-400 border-dashed bg-indigo-50/30';
  }

  const clashShortLabel = conflictInfo?.hasClash
    ? CLASH_SHORT_LABELS[conflictInfo.clashType] || t('timetable.clashHere')
    : null;

  return (
    <div
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
      title={conflictInfo?.hasClash ? conflictInfo.reason : undefined}
      data-slot-id={timeSlot.id}
      data-day={dayOfWeek}
      data-conflict={conflictInfo?.hasClash ? 'true' : 'false'}
      className={`min-h-[92px] p-1.5 rounded-xl border transition-all flex flex-col gap-1.5 ${dragRingClasses}`}
    >
      {isDragActive && !isSourceSlot && conflictInfo && (
        <div
          className={`no-print flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-bold leading-tight ${
            conflictInfo.hasClash
              ? 'bg-rose-100 text-rose-800 border border-rose-200'
              : 'bg-emerald-100 text-emerald-800 border border-emerald-200'
          }`}
        >
          {conflictInfo.hasClash ? (
            <>
              <AlertCircle className="w-3 h-3 shrink-0" aria-hidden="true" />
              <span className="truncate">{clashShortLabel}</span>
            </>
          ) : (
            <>
              <CheckCircle2 className="w-3 h-3 shrink-0" aria-hidden="true" />
              <span>{t('timetable.availableSlot')}</span>
            </>
          )}
        </div>
      )}

      {entries.length > 0 ? (
        <>
          {groupedRender.groups.map((grp) => (
            <div
              key={grp.key}
              className="rounded-xl border border-violet-200 bg-violet-50/50 p-1.5 space-y-1"
            >
              <div className="flex items-center gap-1 px-1 text-[10px] font-bold uppercase tracking-wider text-violet-800 sinhala-tamil-safe">
                <Layers className="w-3 h-3 shrink-0" aria-hidden="true" />
                <span className="truncate">{grp.label}</span>
              </div>
              <div className="space-y-1">
                {grp.items.map((entry) => (
                  <LessonCard
                    key={entry.id}
                    entry={entry}
                    compact
                    canDrag={canEdit}
                    onMoveClick={onMoveClick}
                    onDeleteClick={onDeleteClick}
                    onTogglePin={onTogglePin}
                    onDragStartCard={onDragStartEntry}
                    onDragEndCard={onDragEndEntry}
                    perspective={perspective}
                    substitutionInfo={substitutionByEntryId[entry.id] || null}
                  />
                ))}
              </div>
            </div>
          ))}

          {groupedRender.singles.map((entry) => (
            <LessonCard
              key={entry.id}
              entry={entry}
              canDrag={canEdit}
              onMoveClick={onMoveClick}
              onDeleteClick={onDeleteClick}
              onTogglePin={onTogglePin}
              onDragStartCard={onDragStartEntry}
              onDragEndCard={onDragEndEntry}
              perspective={perspective}
              substitutionInfo={substitutionByEntryId[entry.id] || null}
            />
          ))}
        </>
      ) : (
        <div className="flex-1 flex items-center justify-center text-slate-400 text-xs italic">
          {isDragOver
            ? conflictInfo?.hasClash
              ? t('timetable.clashHere')
              : t('timetable.dropHere')
            : t('common.empty')}
        </div>
      )}
    </div>
  );
};

export default TimetableSlotCell;
