import { useTranslation } from 'react-i18next';
import { Lock, Unlock, Move, Trash2 } from 'lucide-react';
import { getLocalizedSubjectName } from '../../i18n';

export const LessonCard = ({
  entry,
  canDrag = true,
  onMoveClick,
  onDeleteClick,
  onTogglePin,
  onDragStartCard,
  onDragEndCard,
  perspective = 'class', // 'class' | 'teacher' | 'room'
  compact = false,
  substitutionInfo = null,
}) => {
  const { t, i18n } = useTranslation();
  const { lesson, room, isPinned } = entry;
  const subject = lesson?.subject;
  const teacher = lesson?.teacher;
  const classGroups = lesson?.classGroups || [];

  const handleDragStart = (e) => {
    if (!canDrag) return;
    e.dataTransfer.setData('application/json', JSON.stringify({ entry }));
    e.dataTransfer.effectAllowed = 'move';
    onDragStartCard?.(entry);
  };

  const handleDragEnd = () => {
    onDragEndCard?.();
  };

  const getSubjectColor = (code = '') => {
    const colors = [
      'bg-indigo-50 border-indigo-200 text-indigo-900',
      'bg-emerald-50 border-emerald-200 text-emerald-900',
      'bg-amber-50 border-amber-200 text-amber-900',
      'bg-sky-50 border-sky-200 text-sky-900',
      'bg-purple-50 border-purple-200 text-purple-900',
      'bg-rose-50 border-rose-200 text-rose-900',
      'bg-teal-50 border-teal-200 text-teal-900',
    ];
    let hash = 0;
    for (let i = 0; i < code.length; i++) {
      hash = code.charCodeAt(i) + ((hash << 5) - hash);
    }
    const index = Math.abs(hash) % colors.length;
    return colors[index];
  };

  const colorClass = getSubjectColor(subject?.code);
  const localizedName = getLocalizedSubjectName(entry, i18n.language);
  const subjectLabel = localizedName || subject?.code || 'Lesson';

  return (
    <div
      draggable={canDrag}
      onDragStart={handleDragStart}
      onDragEnd={handleDragEnd}
      className={`group relative rounded-xl border ${
        compact ? 'p-2' : 'p-2.5'
      } text-xs shadow-xs transition-all select-none sinhala-tamil-safe ${colorClass} ${
        isPinned ? 'ring-2 ring-amber-400 border-amber-400' : ''
      } ${
        canDrag ? 'cursor-grab active:cursor-grabbing hover:shadow-md hover:-translate-y-0.5' : ''
      }`}
    >
      <div className="flex items-start justify-between gap-1 mb-1">
        <div className="flex flex-wrap items-center gap-1 min-w-0">
          <span
            className="font-bold tracking-tight text-xs sinhala-tamil-safe"
            title={subjectLabel}
          >
            {subjectLabel}
          </span>
          {isPinned && (
            <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded-md bg-amber-200/90 text-amber-950 text-[9px] font-bold uppercase tracking-wide shrink-0">
              <Lock className="w-2.5 h-2.5" aria-hidden="true" />
              {t('timetable.pinned')}
            </span>
          )}
        </div>

        <div className="no-print flex items-center gap-0.5 shrink-0">
          {canDrag && onTogglePin && (
            <button
              type="button"
              aria-pressed={Boolean(isPinned)}
              aria-label={isPinned ? `${t('timetable.unpinLesson')}: ${subjectLabel}` : `${t('timetable.pinLesson')}: ${subjectLabel}`}
              title={isPinned ? t('timetable.unpinLesson') : t('timetable.pinLesson')}
              onClick={(e) => {
                e.stopPropagation();
                onTogglePin(entry);
              }}
              className={`p-1 rounded transition-colors cursor-pointer ${
                isPinned
                  ? 'bg-amber-100 text-amber-800 hover:bg-amber-200'
                  : 'opacity-0 group-hover:opacity-100 focus:opacity-100 hover:bg-black/5 text-slate-600'
              }`}
            >
              {isPinned ? (
                <Lock className="w-3 h-3" aria-hidden="true" />
              ) : (
                <Unlock className="w-3 h-3" aria-hidden="true" />
              )}
            </button>
          )}

          {canDrag && (
            <div className="opacity-0 group-hover:opacity-100 focus-within:opacity-100 transition-opacity flex items-center gap-0.5">
              {onMoveClick && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onMoveClick(entry);
                  }}
                  aria-label={`${t('timetable.moveSlot')}: ${subjectLabel}`}
                  className="p-1 rounded hover:bg-black/5 text-slate-600 cursor-pointer"
                  title={t('timetable.moveSlot')}
                >
                  <Move className="w-3 h-3" aria-hidden="true" />
                </button>
              )}
              {onDeleteClick && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onDeleteClick(entry);
                  }}
                  aria-label={`${t('timetable.removeEntry')}: ${subjectLabel}`}
                  className="p-1 rounded hover:bg-rose-100 text-rose-600 cursor-pointer"
                  title={t('timetable.removeEntry')}
                >
                  <Trash2 className="w-3 h-3" aria-hidden="true" />
                </button>
              )}
            </div>
          )}
        </div>
      </div>

      <div className="space-y-0.5 text-[11px] opacity-90 leading-snug">
        {subject?.code && localizedName !== subject.code && (
          <div className="text-[10px] font-mono opacity-75">{subject.code}</div>
        )}
        {perspective !== 'teacher' && teacher && (
          <div className="font-medium text-slate-700 truncate">
            {teacher.callingName || teacher.fullName}
          </div>
        )}
        {perspective !== 'class' && classGroups.length > 0 && (
          <div className="font-medium text-slate-600 truncate">
            {classGroups.map((c) => c.name).join(', ')}
          </div>
        )}
        {perspective !== 'room' && room && (
          <div className="text-[10px] text-slate-500 truncate">
            {room.name}
          </div>
        )}
        {substitutionInfo && (
          <div
            className={`mt-1.5 px-2 py-1 rounded-lg border border-dashed text-[10px] font-bold leading-tight ${
              substitutionInfo.substitution?.outcome === 'ASSIGNED'
                ? 'border-amber-400 bg-amber-100/80 text-amber-950'
                : substitutionInfo.substitution?.outcome === 'FREE_PERIOD'
                ? 'border-sky-400 bg-sky-100/80 text-sky-900'
                : substitutionInfo.substitution?.outcome === 'MERGE_CLASSES'
                ? 'border-violet-400 bg-violet-100/80 text-violet-900'
                : 'border-rose-400 bg-rose-100/80 text-rose-900'
            }`}
          >
            {substitutionInfo.substitution?.outcome === 'ASSIGNED'
              ? t('substitutions.coverLabel', {
                  name: substitutionInfo.substitution.substituteTeacherName,
                })
              : substitutionInfo.substitution?.outcome === 'FREE_PERIOD'
              ? t('substitutions.freePeriodLabel')
              : substitutionInfo.substitution?.outcome === 'MERGE_CLASSES'
              ? t('substitutions.mergedLabel')
              : `${t('substitutions.needsCoverColumn')} (${
                  substitutionInfo.absence?.teacherShortCode ||
                  substitutionInfo.absence?.teacherFullName ||
                  ''
                })`}
          </div>
        )}
      </div>
    </div>
  );
};

export default LessonCard;
