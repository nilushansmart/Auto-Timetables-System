import { useMemo } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'motion/react';
import { AlertTriangle, CheckCircle2, ArrowUpRight } from 'lucide-react';
import Badge from '../common/Badge';

const CONSTRAINT_EXPLANATIONS = {
  TEACHER_CONFLICT: {
    title: 'Teacher Double-Booked in Same Slot',
    guidance:
      'One teacher is assigned to two lessons at the exact same day and period. Unpin conflicting slots, reassign one lesson to another teacher, or spread periods further.',
    route: '/teachers',
    routeLabel: 'Review Teachers',
  },
  CLASS_CONFLICT: {
    title: 'Class Double-Booked in Same Slot',
    guidance:
      'A class was forced into two non-grouped lessons at the same time (often from conflicting pinned entries or tight weekly load).',
    route: '/lessons',
    routeLabel: 'Review Lessons',
  },
  TEACHER_UNAVAILABLE: {
    title: 'Scheduled During Teacher Unavailable Slot',
    guidance:
      'A lesson could only fit inside a slot marked Unavailable for its teacher. Relax unavailability or free another teaching slot.',
    route: '/teachers',
    routeLabel: 'Edit Teacher Availability',
  },
  TEACHER_MAX_PERIODS_DAY: {
    title: 'Teacher Exceeded Daily Period Limit',
    guidance:
      'A teacher ended up with more periods in one day than their max periods/day setting allows.',
    route: '/teachers',
    routeLabel: 'Adjust Teacher Limits',
  },
  PARALLEL_GROUP_SYNC: {
    title: 'Parallel Group / Basket Misaligned',
    guidance:
      'Parallel lessons in the same religion split or O/L basket could not share the same time slots with distinct teachers and rooms.',
    route: '/lessons',
    routeLabel: 'Check Lesson Groups',
  },
  DOUBLE_PERIOD: {
    title: 'Double Period Could Not Stay Consecutive',
    guidance:
      'A 2-period block could not find two consecutive same-day teaching periods (without crossing an interval) in the same room.',
    route: '/time-grid',
    routeLabel: 'Check Time Grid Intervals',
  },
  ROOM_CONFLICT: {
    title: 'Room Double-Booked in Same Slot',
    guidance:
      'Two classes were placed in the same room during the same period (often when specialized labs are scarce or pinned together).',
    route: '/rooms',
    routeLabel: 'Check Rooms & Labs',
  },
  ROOM_REQUIREMENT: {
    title: 'Missing Required Room Type or Fixed Room',
    guidance:
      'A lesson could not be placed in its fixed room or required room type (e.g., Science Lab / ICT Lab).',
    route: '/rooms',
    routeLabel: 'Manage Rooms',
  },
  ROOM_CAPACITY: {
    title: 'Room Too Small for Class Size',
    guidance:
      'The assigned room has fewer seats than the enrolled students (or combined A/L classes). Add a larger hall/room or adjust class student count.',
    route: '/rooms',
    routeLabel: 'Check Room Capacities',
  },
};

function parseConstraintReport(constraintReportJson) {
  if (!constraintReportJson) return null;
  if (typeof constraintReportJson === 'object') return constraintReportJson;
  try {
    return JSON.parse(constraintReportJson);
  } catch {
    return null;
  }
}

export const UnmetConstraintsPanel = ({ version }) => {
  const report = useMemo(
    () => parseConstraintReport(version?.constraintReport),
    [version?.constraintReport]
  );

  if (!version) return null;

  const hasHardFailure =
    (version.hardScore != null && version.hardScore < 0) ||
    (report?.brokenConstraints && report.brokenConstraints.length > 0);

  if (!hasHardFailure) {
    return null;
  }

  const brokenList = report?.brokenConstraints || [];

  return (
    <motion.section
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.2 }}
      aria-labelledby="unmet-constraints-heading"
      className="rounded-2xl border border-amber-300 bg-amber-50/70 shadow-xs overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-4 border-b border-amber-200/80 bg-amber-100/60">
        <div className="flex items-start gap-3">
          <div className="w-9 h-9 rounded-xl bg-amber-200/80 text-amber-800 flex items-center justify-center shrink-0">
            <AlertTriangle className="w-5 h-5" aria-hidden="true" />
          </div>
          <div>
            <h2 id="unmet-constraints-heading" className="text-sm font-bold text-amber-950">
              Unmet Constraints Report ({version.hardScore ?? report?.hardScore ?? 0} hard)
            </h2>
            <p className="text-xs text-amber-900 mt-0.5">
              This schedule could not satisfy all hard school rules. Review the plain-language breakdown below.
            </p>
          </div>
        </div>
        <Badge variant="amber" size="sm">
          {brokenList.length} Rule{brokenList.length === 1 ? '' : 's'} Violated
        </Badge>
      </div>

      <div className="p-5 space-y-3">
        {brokenList.length === 0 ? (
          <div className="text-sm text-amber-950 font-medium">
            Hard score is {version.hardScore}. Adjust pins, rooms, or teacher limits and run the solver again.
          </div>
        ) : (
          brokenList.map((item, idx) => {
            const info = CONSTRAINT_EXPLANATIONS[item.constraintCode] || {
              title: item.constraintCode || 'Rule Violation',
              guidance: item.description || 'Check conflicting pins, rooms, or availability.',
              route: '/lessons',
              routeLabel: 'Review Lessons',
            };

            return (
              <div
                key={`${item.constraintCode}-${idx}`}
                className="rounded-xl border border-amber-200 bg-white p-4 space-y-3"
              >
                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-2">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-sm font-bold text-slate-900">{info.title}</h3>
                      <Badge variant="rose" size="sm">
                        {item.matchCount || 1} violation{(item.matchCount || 1) === 1 ? '' : 's'} (
                        {item.hardScoreImpact} hard)
                      </Badge>
                    </div>
                    <p className="text-xs text-slate-600 mt-1 leading-relaxed">{info.guidance}</p>
                  </div>

                  <Link
                    to={info.route}
                    className="inline-flex items-center gap-1 text-xs font-bold text-indigo-700 hover:text-indigo-900 shrink-0"
                  >
                    <span>{info.routeLabel}</span>
                    <ArrowUpRight className="w-3.5 h-3.5" aria-hidden="true" />
                  </Link>
                </div>

                {Array.isArray(item.lessons) && item.lessons.length > 0 && (
                  <div className="border-t border-slate-100 pt-2.5">
                    <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400 mb-1.5">
                      Affected Lessons
                    </div>
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                      {item.lessons.map((lesson) => (
                        <div
                          key={lesson.lessonId}
                          className="rounded-lg border border-slate-200 bg-slate-50/70 px-3 py-2 text-xs"
                        >
                          <div className="font-bold text-slate-900">
                            {lesson.subjectCode ? `${lesson.subjectCode} - ` : ''}
                            {lesson.subjectName || `Lesson #${lesson.lessonId}`}
                          </div>
                          <div className="text-slate-600 mt-0.5">
                            Teacher: <span className="font-medium">{lesson.teacherName || 'N/A'}</span>
                            {lesson.classNames?.length > 0 && (
                              <>
                                {' '}
                                • Classes:{' '}
                                <span className="font-medium">{lesson.classNames.join(', ')}</span>
                              </>
                            )}
                          </div>
                          {lesson.assignedSlots?.length > 0 && (
                            <div className="text-[11px] font-mono text-amber-800 mt-1">
                              Slots: {lesson.assignedSlots.join(', ')}
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            );
          })
        )}

        <div className="flex items-center gap-2 text-xs text-emerald-800 pt-1">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" aria-hidden="true" />
          <span>Tip: Unpin conflicting slots in the viewer or fix missing rooms/limits, then click Re-solve.</span>
        </div>
      </div>
    </motion.section>
  );
};

export default UnmetConstraintsPanel;
