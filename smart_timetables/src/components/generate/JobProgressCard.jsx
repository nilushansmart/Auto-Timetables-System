import { useEffect, useState } from 'react';
import { motion } from 'motion/react';
import {
  Activity,
  CheckCircle2,
  XCircle,
  Ban,
  Clock,
  Wifi,
  WifiOff,
  ExternalLink,
  AlertTriangle,
} from 'lucide-react';
import Badge from '../common/Badge';
import Button from '../common/Button';

const STATUS_META = {
  QUEUED: {
    label: 'Queued for Worker',
    variant: 'sky',
    description: 'Waiting in Redis queue for an available solver worker...',
  },
  RUNNING: {
    label: 'Solving in Progress',
    variant: 'indigo',
    description: 'Optimizing time slots and rooms while minimizing soft penalties...',
  },
  DONE: {
    label: 'Generation Complete',
    variant: 'emerald',
    description: 'A timetable version has been saved and is ready for review.',
  },
  FAILED: {
    label: 'Generation Failed',
    variant: 'rose',
    description: 'The solver encountered an error before completing.',
  },
  CANCELLED: {
    label: 'Cancelled',
    variant: 'slate',
    description: 'Solve job was cancelled; existing timetable data remains unchanged.',
  },
};

function formatDuration(ms) {
  const totalSec = Math.max(0, Math.floor((ms || 0) / 1000));
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return mins > 0 ? `${mins}m ${secs}s` : `${secs}s`;
}

export const JobProgressCard = ({
  job,
  sseState = 'idle', // 'idle' | 'connected' | 'reconnecting' | 'closed'
  reconnectInfo = null,
  onCancel,
  cancelling = false,
  onOpenResult,
}) => {
  const [extraMs, setExtraMs] = useState(0);
  const jobId = job?.id;
  const jobStatus = job?.status;
  const baseElapsedMs = job?.elapsedMs || 0;

  useEffect(() => {
    if (!jobId || (jobStatus !== 'QUEUED' && jobStatus !== 'RUNNING')) {
      return undefined;
    }

    const startedTick = Date.now();
    const timer = setInterval(() => {
      setExtraMs(Date.now() - startedTick);
    }, 500);

    return () => {
      clearInterval(timer);
      setExtraMs(0);
    };
  }, [jobId, jobStatus, baseElapsedMs]);

  if (!job) return null;

  const isActive = job.status === 'QUEUED' || job.status === 'RUNNING';
  const liveElapsedMs = isActive ? baseElapsedMs + extraMs : baseElapsedMs;
  const meta = STATUS_META[job.status] || STATUS_META.QUEUED;
  const timeLimitMs = (job.timeLimitSec || 30) * 1000;
  const progressPct =
    job.status === 'DONE'
      ? 100
      : isActive
      ? Math.min(95, Math.max(8, Math.round((liveElapsedMs / timeLimitMs) * 100)))
      : 0;

  const hasHardViolations = job.bestHardScore != null && job.bestHardScore < 0;

  return (
    <motion.section
      initial={{ opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.25 }}
      aria-labelledby="job-progress-title"
      className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-4 border-b border-slate-100 bg-slate-50/70">
        <div className="flex items-center gap-3">
          <div
            className={`w-10 h-10 rounded-xl flex items-center justify-center shrink-0 ${
              job.status === 'DONE'
                ? 'bg-emerald-100 text-emerald-700'
                : job.status === 'FAILED'
                ? 'bg-rose-100 text-rose-700'
                : job.status === 'CANCELLED'
                ? 'bg-slate-200 text-slate-600'
                : 'bg-indigo-100 text-indigo-700'
            }`}
          >
            {job.status === 'DONE' ? (
              <CheckCircle2 className="w-5 h-5" aria-hidden="true" />
            ) : job.status === 'FAILED' ? (
              <XCircle className="w-5 h-5" aria-hidden="true" />
            ) : job.status === 'CANCELLED' ? (
              <Ban className="w-5 h-5" aria-hidden="true" />
            ) : (
              <Activity className="w-5 h-5 animate-pulse" aria-hidden="true" />
            )}
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h2 id="job-progress-title" className="text-base font-bold text-slate-900">
                Solve Job #{job.id}
              </h2>
              <Badge variant={meta.variant} size="sm">
                {meta.label}
              </Badge>
            </div>
            <p className="text-xs text-slate-500 mt-0.5" aria-live="polite">
              {meta.description}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {isActive && (
            <span
              className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-semibold border ${
                sseState === 'reconnecting'
                  ? 'bg-amber-50 border-amber-200 text-amber-800'
                  : 'bg-emerald-50 border-emerald-200 text-emerald-800'
              }`}
            >
              {sseState === 'reconnecting' ? (
                <>
                  <WifiOff className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>
                    Reconnecting{reconnectInfo?.attempt ? ` (#${reconnectInfo.attempt})` : '...'}
                  </span>
                </>
              ) : (
                <>
                  <Wifi className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>Live SSE</span>
                </>
              )}
            </span>
          )}

          {isActive && onCancel && (
            <Button
              variant="danger"
              size="sm"
              onClick={() => onCancel(job)}
              isLoading={cancelling}
            >
              Cancel Job
            </Button>
          )}

          {job.status === 'DONE' && job.versionId && onOpenResult && (
            <Button
              variant="primary"
              size="sm"
              icon={ExternalLink}
              onClick={() => onOpenResult(job.versionId)}
            >
              Open Timetable Version
            </Button>
          )}
        </div>
      </div>

      <div className="p-5 space-y-4">
        {/* Progress bar */}
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-xs font-semibold text-slate-600">
            <span>Progress</span>
            <span>
              {formatDuration(liveElapsedMs)} / {job.timeLimitSec || 30}s limit
            </span>
          </div>
          <div className="h-2.5 w-full rounded-full bg-slate-100 overflow-hidden">
            <motion.div
              className={`h-full rounded-full ${
                job.status === 'FAILED'
                  ? 'bg-rose-500'
                  : job.status === 'CANCELLED'
                  ? 'bg-slate-400'
                  : hasHardViolations
                  ? 'bg-amber-500'
                  : 'bg-indigo-600'
              }`}
              initial={{ width: '5%' }}
              animate={{ width: `${progressPct}%` }}
              transition={{ duration: 0.35 }}
            />
          </div>
        </div>

        {/* Live telemetry metrics */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
            <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
              <Clock className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Elapsed Time</span>
            </div>
            <div className="text-lg font-black text-slate-900 mt-1">
              {formatDuration(liveElapsedMs)}
            </div>
          </div>

          <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
            <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
              Best Hard Score
            </div>
            <div
              className={`text-lg font-black mt-1 ${
                job.bestHardScore == null
                  ? 'text-slate-400'
                  : job.bestHardScore === 0
                  ? 'text-emerald-700'
                  : 'text-rose-700'
              }`}
            >
              {job.bestHardScore != null ? `${job.bestHardScore} hard` : 'Waiting...'}
            </div>
          </div>

          <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
            <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
              Best Soft Score
            </div>
            <div className="text-lg font-black text-indigo-700 mt-1">
              {job.bestSoftScore != null ? `${job.bestSoftScore} soft` : 'Waiting...'}
            </div>
          </div>
        </div>

        {job.status === 'DONE' && hasHardViolations && (
          <div className="flex items-start gap-2.5 rounded-xl border border-amber-200 bg-amber-50 p-3.5 text-xs text-amber-950">
            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" aria-hidden="true" />
            <div>
              <span className="font-bold">Completed with unmet hard constraints:</span> Open the
              saved timetable version to review the plain-language constraint report and adjust
              teachers, rooms, or pinned entries.
            </div>
          </div>
        )}

        {job.errorMessage && (
          <div
            role="alert"
            className="rounded-xl border border-rose-200 bg-rose-50 p-3.5 text-xs text-rose-900 font-medium"
          >
            {job.errorMessage}
          </div>
        )}
      </div>
    </motion.section>
  );
};

export default JobProgressCard;
