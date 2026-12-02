import { Link } from 'react-router-dom';
import { motion } from 'motion/react';
import {
  CheckCircle2,
  AlertOctagon,
  AlertTriangle,
  ArrowUpRight,
  RefreshCw,
} from 'lucide-react';
import Button from '../common/Button';
import Badge from '../common/Badge';
import Spinner from '../common/Spinner';
import { getPreSolveIssueMeta } from '../../services/solverService';

export const PreSolveReport = ({ report, loading, error, onRecheck }) => {
  if (loading) {
    return (
      <div className="rounded-2xl border border-slate-200 bg-white p-6 flex items-center gap-3 text-sm text-slate-600">
        <Spinner size="sm" />
        <span>Checking school timetable data feasibility...</span>
      </div>
    );
  }

  if (error) {
    return (
      <div
        role="alert"
        className="rounded-2xl border border-rose-200 bg-rose-50 p-5 flex items-start justify-between gap-4"
      >
        <div className="flex items-start gap-3">
          <AlertOctagon className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" />
          <div>
            <h2 className="text-sm font-bold text-rose-950">Pre-solve check failed</h2>
            <p className="text-xs text-rose-800 mt-1">{error}</p>
          </div>
        </div>
        {onRecheck && (
          <Button variant="outline" size="sm" icon={RefreshCw} onClick={onRecheck}>
            Retry
          </Button>
        )}
      </div>
    );
  }

  if (!report) {
    return null;
  }

  const errors = report.errors || [];
  const warnings = report.warnings || [];
  const isReady = report.valid && errors.length === 0;

  return (
    <motion.section
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.2 }}
      aria-labelledby="presolve-heading"
      className="rounded-2xl border border-slate-200 bg-white shadow-xs overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-4 border-b border-slate-100 bg-slate-50/70">
        <div className="flex items-center gap-2.5">
          {isReady ? (
            <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" aria-hidden="true" />
          ) : (
            <AlertOctagon className="w-5 h-5 text-rose-600 shrink-0" aria-hidden="true" />
          )}
          <div>
            <h2 id="presolve-heading" className="text-sm font-bold text-slate-900">
              Pre-Solve Feasibility Check
            </h2>
            <p className="text-xs text-slate-500">
              {isReady
                ? 'All structural checks passed. Ready to generate a timetable.'
                : 'Fix the blocking errors below before starting the solver.'}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <Badge variant={errors.length > 0 ? 'rose' : 'emerald'} size="sm">
            {errors.length} {errors.length === 1 ? 'Error' : 'Errors'}
          </Badge>
          <Badge variant={warnings.length > 0 ? 'amber' : 'slate'} size="sm">
            {warnings.length} {warnings.length === 1 ? 'Warning' : 'Warnings'}
          </Badge>
          {onRecheck && (
            <Button variant="ghost" size="sm" icon={RefreshCw} onClick={onRecheck}>
              Re-check
            </Button>
          )}
        </div>
      </div>

      <div className="p-5 space-y-4">
        {isReady && warnings.length === 0 && (
          <div className="flex items-center gap-3 rounded-xl border border-emerald-200 bg-emerald-50/70 px-4 py-3 text-sm font-medium text-emerald-900">
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" aria-hidden="true" />
            <span>
              Teaching slots, teachers, rooms, classes, and parallel lesson groups look healthy.
            </span>
          </div>
        )}

        {errors.length > 0 && (
          <div className="space-y-2">
            <h3 className="text-xs font-bold uppercase tracking-wider text-rose-700">
              Blocking Errors
            </h3>
            <ul className="space-y-2">
              {errors.map((issue, idx) => {
                const meta = getPreSolveIssueMeta(issue.code);
                return (
                  <li
                    key={`${issue.code}-${idx}`}
                    className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 rounded-xl border border-rose-200 bg-rose-50/80 px-4 py-3 text-sm text-rose-950"
                  >
                    <div className="space-y-0.5">
                      <div className="flex items-center gap-2">
                        <Badge variant="rose" size="sm">
                          {meta.category}
                        </Badge>
                        <span className="font-mono text-[11px] text-rose-700">{issue.code}</span>
                      </div>
                      <p className="font-medium text-rose-950">{issue.message}</p>
                    </div>
                    <Link
                      to={meta.route}
                      className="inline-flex items-center gap-1 text-xs font-bold text-rose-700 hover:text-rose-900 underline underline-offset-2 shrink-0"
                    >
                      <span>{meta.actionLabel}</span>
                      <ArrowUpRight className="w-3.5 h-3.5" aria-hidden="true" />
                    </Link>
                  </li>
                );
              })}
            </ul>
          </div>
        )}

        {warnings.length > 0 && (
          <div className="space-y-2">
            <h3 className="text-xs font-bold uppercase tracking-wider text-amber-700">
              Warnings
            </h3>
            <ul className="space-y-2">
              {warnings.map((issue, idx) => {
                const meta = getPreSolveIssueMeta(issue.code);
                return (
                  <li
                    key={`${issue.code}-warn-${idx}`}
                    className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50/80 px-4 py-3 text-sm text-amber-950"
                  >
                    <div className="space-y-0.5">
                      <div className="flex items-center gap-2">
                        <AlertTriangle className="w-3.5 h-3.5 text-amber-600 shrink-0" aria-hidden="true" />
                        <Badge variant="amber" size="sm">
                          {meta.category}
                        </Badge>
                        <span className="font-mono text-[11px] text-amber-800">{issue.code}</span>
                      </div>
                      <p className="font-medium text-amber-950">{issue.message}</p>
                    </div>
                    <Link
                      to={meta.route}
                      className="inline-flex items-center gap-1 text-xs font-bold text-amber-800 hover:text-amber-950 underline underline-offset-2 shrink-0"
                    >
                      <span>{meta.actionLabel}</span>
                      <ArrowUpRight className="w-3.5 h-3.5" aria-hidden="true" />
                    </Link>
                  </li>
                );
              })}
            </ul>
          </div>
        )}
      </div>
    </motion.section>
  );
};

export default PreSolveReport;
