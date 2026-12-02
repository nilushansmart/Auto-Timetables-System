import { useEffect, useState, useCallback, useRef } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  Sparkles,
  Play,
  RefreshCw,
  Clock,
  ExternalLink,
  CalendarRange,
} from 'lucide-react';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import PreSolveReport from '../../components/generate/PreSolveReport';
import JobProgressCard from '../../components/generate/JobProgressCard';
import UnmetConstraintsPanel from '../../components/timetable/UnmetConstraintsPanel';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import academicService from '../../services/academicService';
import solverService from '../../services/solverService';
import timetableService from '../../services/timetableService';

const TIME_LIMIT_PRESETS = [
  { value: '15', label: '15 sec (Quick)' },
  { value: '30', label: '30 sec (Standard)' },
  { value: '60', label: '60 sec (Balanced)' },
  { value: '120', label: '120 sec (Deep)' },
];

const STATUS_BADGE = {
  QUEUED: 'sky',
  RUNNING: 'indigo',
  DONE: 'emerald',
  FAILED: 'rose',
  CANCELLED: 'slate',
};

export const GenerateTimetablePage = () => {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const toast = useToast();

  const [terms, setTerms] = useState([]);
  const [yearsById, setYearsById] = useState({});
  const [selectedTermId, setSelectedTermId] = useState(searchParams.get('termId') || '');
  const [timeLimitMode, setTimeLimitMode] = useState('30');
  const [customSeconds, setCustomSeconds] = useState('45');
  const [customTouched, setCustomTouched] = useState(false);

  const [initLoading, setInitLoading] = useState(true);
  const [initError, setInitError] = useState('');

  // Pre-solve check state
  const [preSolveReport, setPreSolveReport] = useState(null);
  const [checkLoading, setCheckLoading] = useState(false);
  const [checkError, setCheckError] = useState('');

  // Active solve job + SSE state
  const [activeJob, setActiveJob] = useState(null);
  const [resultVersion, setResultVersion] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [sseState, setSseState] = useState('idle');
  const [reconnectInfo, setReconnectInfo] = useState(null);
  const [cancelConfirmOpen, setCancelConfirmOpen] = useState(false);
  const [cancelling, setCancelling] = useState(false);

  // Recent jobs
  const [recentJobs, setRecentJobs] = useState([]);
  const [jobsLoading, setJobsLoading] = useState(false);

  const unsubscribeRef = useRef(null);

  const cleanupSse = useCallback(() => {
    if (unsubscribeRef.current) {
      unsubscribeRef.current();
      unsubscribeRef.current = null;
    }
  }, []);

  const loadRecentJobs = useCallback(async (termId = null) => {
    setJobsLoading(true);
    try {
      const data = await solverService.listJobs(termId || null, { size: 10 });
      setRecentJobs(data?.content || []);
    } catch {
      // Non-fatal
    } finally {
      setJobsLoading(false);
    }
  }, []);

  const attachJobStream = useCallback(
    (job) => {
      cleanupSse();
      setActiveJob(job);
      setResultVersion(null);

      if (!job) return;

      if (job.status === 'DONE' && job.versionId) {
        timetableService
          .getVersionById(job.versionId)
          .then((ver) => setResultVersion(ver))
          .catch(() => {});
        return;
      }

      if (job.status !== 'QUEUED' && job.status !== 'RUNNING') {
        return;
      }

      setSseState('connected');
      unsubscribeRef.current = solverService.subscribeJobEvents(job.id, {
        onConnected: () => {
          setSseState('connected');
          setReconnectInfo(null);
        },
        onReconnecting: (attempt, delayMs) => {
          setSseState('reconnecting');
          setReconnectInfo({ attempt, delayMs });
        },
        onEvent: (_eventName, payload) => {
          if (payload && typeof payload === 'object' && payload.id) {
            setActiveJob(payload);
          }
        },
        onError: () => {
          // Handled via reconnect badge
        },
        onComplete: async (finalPayload) => {
          setSseState('closed');
          setReconnectInfo(null);
          try {
            const freshJob =
              finalPayload && typeof finalPayload === 'object' && finalPayload.id
                ? finalPayload
                : await solverService.getJob(job.id);
            setActiveJob(freshJob);
            loadRecentJobs(selectedTermId || freshJob.termId);

            if (freshJob.status === 'DONE' && freshJob.versionId) {
              const ver = await timetableService.getVersionById(freshJob.versionId);
              setResultVersion(ver);
              if (ver.hardScore === 0) {
                toast.success('Timetable generation completed cleanly with 0 hard conflicts!');
              } else {
                toast.warning(
                  `Generation finished with ${ver.hardScore} hard score. Inspect the unmet constraints report.`
                );
              }
            } else if (freshJob.status === 'FAILED') {
              toast.error(freshJob.errorMessage || 'Timetable generation failed');
            } else if (freshJob.status === 'CANCELLED') {
              toast.info('Solve job cancelled');
            }
          } catch (err) {
            toast.error(getErrorMessage(err, 'Failed to fetch final job result'));
          }
        },
      });
    },
    [cleanupSse, loadRecentJobs, selectedTermId, toast]
  );

  const initialParamsRef = useRef({
    termId: searchParams.get('termId'),
    jobId: searchParams.get('jobId'),
  });

  useEffect(() => {
    const init = async () => {
      setInitError('');
      try {
        const [ayRes, termRes] = await Promise.all([
          academicService.getAcademicYears({ size: 50 }),
          academicService.getTerms({ size: 100 }),
        ]);

        const ayMap = {};
        for (const ay of ayRes?.content || []) {
          ayMap[ay.id] = ay.year;
        }
        setYearsById(ayMap);

        const termList = termRes?.content || [];
        setTerms(termList);

        const { termId: urlTermId, jobId: urlJobId } = initialParamsRef.current;
        const initialTerm =
          (urlTermId && termList.find((t) => String(t.id) === urlTermId)?.id) ||
          termList[0]?.id ||
          '';

        if (initialTerm) {
          setSelectedTermId(String(initialTerm));
        }

        if (urlJobId) {
          try {
            const existingJob = await solverService.getJob(Number(urlJobId));
            attachJobStream(existingJob);
            if (!urlTermId && existingJob.termId) {
              setSelectedTermId(String(existingJob.termId));
            }
          } catch {
            // Ignore stale jobId in URL
          }
        }
      } catch (err) {
        setInitError(getErrorMessage(err, 'Failed to load academic terms'));
      } finally {
        setInitLoading(false);
      }
    };

    init();
    return () => cleanupSse();
  }, [attachJobStream, cleanupSse]);

  const runPreSolveCheck = useCallback(async (termId) => {
    if (!termId) return;
    setCheckLoading(true);
    setCheckError('');
    try {
      const result = await solverService.checkData(Number(termId));
      setPreSolveReport(result);
    } catch (err) {
      setCheckError(getErrorMessage(err, 'Failed to run pre-solve feasibility check'));
      setPreSolveReport(null);
    } finally {
      setCheckLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!selectedTermId) return undefined;
    let cancelled = false;
    Promise.resolve().then(() => {
      if (!cancelled) {
        runPreSolveCheck(selectedTermId);
        loadRecentJobs(selectedTermId);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [selectedTermId, runPreSolveCheck, loadRecentJobs]);

  const effectiveTimeLimit =
    timeLimitMode === 'custom' ? Number(customSeconds) : Number(timeLimitMode);
  const customValid =
    timeLimitMode !== 'custom' ||
    (Number.isInteger(effectiveTimeLimit) &&
      effectiveTimeLimit >= 5 &&
      effectiveTimeLimit <= 600);

  const isJobRunning =
    activeJob && (activeJob.status === 'QUEUED' || activeJob.status === 'RUNNING');

  const handleStartGenerate = async (e) => {
    e.preventDefault();
    setCustomTouched(true);
    if (!selectedTermId || !customValid) return;

    setSubmitting(true);
    try {
      const createdJob = await solverService.submitJob(
        Number(selectedTermId),
        effectiveTimeLimit
      );
      toast.success(`Solve job #${createdJob.id} queued`);
      setSearchParams({ termId: selectedTermId, jobId: String(createdJob.id) });
      attachJobStream(createdJob);
      loadRecentJobs(selectedTermId);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to enqueue solve job'));
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmCancel = async () => {
    if (!activeJob) return;
    setCancelling(true);
    try {
      const cancelled = await solverService.cancelJob(activeJob.id);
      cleanupSse();
      setSseState('closed');
      setActiveJob(cancelled);
      setCancelConfirmOpen(false);
      toast.info(`Job #${cancelled.id} cancelled`);
      loadRecentJobs(selectedTermId);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to cancel solve job'));
    } finally {
      setCancelling(false);
    }
  };

  const openVersionInViewer = (versionId) => {
    navigate(`/timetable?versionId=${versionId}`);
  };

  if (initLoading) {
    return (
      <div className="flex justify-center py-24">
        <Spinner size="lg" />
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title={t('generate.title')}
        subtitle={t('generate.subtitle')}
      >
        <Button
          variant="outline"
          size="md"
          icon={RefreshCw}
          onClick={() => runPreSolveCheck(selectedTermId)}
          disabled={!selectedTermId || checkLoading}
        >
          {t('generate.recheckBtn')}
        </Button>
      </PageHeader>

      {initError && (
        <ErrorAlert
          title="Could not initialize generator"
          message={initError}
          onRetry={() => window.location.reload()}
        />
      )}

      {terms.length === 0 ? (
        <EmptyState
          icon={CalendarRange}
          title="No School Terms Configured"
          description="Create an academic year and term before generating a master timetable."
          actionLabel="Go to Academic Years"
          onAction={() => navigate('/academic-years')}
        />
      ) : (
        <>
          {/* Configuration Form */}
          <motion.section
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.2 }}
            aria-labelledby="solver-config-heading"
            className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6 shadow-xs"
          >
            <h2 id="solver-config-heading" className="text-base font-bold text-slate-900 mb-4">
              {t('generate.settingsHeading')}
            </h2>

            <form onSubmit={handleStartGenerate} className="space-y-5" noValidate>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
                <div>
                  <Select
                    id="solver-term-select"
                    name="termId"
                    label={t('generate.schoolTerm')}
                    required
                    value={selectedTermId}
                    onChange={(e) => setSelectedTermId(e.target.value)}
                    options={terms.map((t) => ({
                      value: String(t.id),
                      label: `${yearsById[t.academicYearId] || 'Year'} — Term ${t.termNo} (${t.startDate} to ${t.endDate})`,
                    }))}
                    placeholder="Choose Term"
                  />
                </div>

                <div>
                  <fieldset className="space-y-2">
                    <legend className="text-sm font-medium text-slate-700">
                      {t('generate.timeLimit')}
                    </legend>
                    <div className="flex flex-wrap gap-2">
                      {TIME_LIMIT_PRESETS.map((preset) => (
                        <label
                          key={preset.value}
                          className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border text-xs font-semibold cursor-pointer transition-all ${
                            timeLimitMode === preset.value
                              ? 'border-indigo-500 bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200'
                              : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
                          }`}
                        >
                          <input
                            type="radio"
                            name="timeLimitPreset"
                            value={preset.value}
                            checked={timeLimitMode === preset.value}
                            onChange={(e) => setTimeLimitMode(e.target.value)}
                            className="accent-indigo-600"
                          />
                          <span>{preset.label}</span>
                        </label>
                      ))}
                      <label
                        className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border text-xs font-semibold cursor-pointer transition-all ${
                          timeLimitMode === 'custom'
                            ? 'border-indigo-500 bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200'
                            : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
                        }`}
                      >
                        <input
                          type="radio"
                          name="timeLimitPreset"
                          value="custom"
                          checked={timeLimitMode === 'custom'}
                          onChange={(e) => setTimeLimitMode(e.target.value)}
                          className="accent-indigo-600"
                        />
                        <span>Custom</span>
                      </label>
                    </div>

                    {timeLimitMode === 'custom' && (
                      <div className="pt-1">
                        <label
                          htmlFor="custom-seconds-input"
                          className="block text-xs font-semibold text-slate-600 mb-1"
                        >
                          Custom Duration (5 to 600 seconds)
                        </label>
                        <input
                          id="custom-seconds-input"
                          name="customSeconds"
                          type="text"
                          inputMode="numeric"
                          value={customSeconds}
                          onChange={(e) => {
                            setCustomSeconds(e.target.value);
                          }}
                          onBlur={() => setCustomTouched(true)}
                          aria-invalid={customTouched && !customValid ? 'true' : undefined}
                          aria-describedby="custom-seconds-hint"
                          className={`w-40 px-3 py-2 text-sm bg-white border rounded-xl focus:outline-none focus:ring-2 ${
                            customTouched && !customValid
                              ? 'border-rose-400 focus:ring-rose-200'
                              : 'border-slate-300 focus:ring-indigo-200'
                          }`}
                        />
                        <p
                          id="custom-seconds-hint"
                          className={`text-xs mt-1 ${
                            customTouched && !customValid ? 'text-rose-600 font-medium' : 'text-slate-500'
                          }`}
                        >
                          {customTouched && !customValid
                            ? 'Enter a whole number between 5 and 600 seconds.'
                            : 'Pinned entries from the latest version of this term will be locked automatically.'}
                        </p>
                      </div>
                    )}
                  </fieldset>
                </div>
              </div>

              <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-slate-100">
                <div className="flex items-center gap-2 text-xs text-slate-500">
                  <Clock className="w-4 h-4 text-slate-400" aria-hidden="true" />
                  <span>
                    Runs asynchronously in the background worker and keeps pinned entries locked.
                  </span>
                </div>
                <Button
                  type="submit"
                  variant="primary"
                  size="lg"
                  icon={Sparkles}
                  isLoading={submitting}
                  disabled={
                    !selectedTermId ||
                    isJobRunning ||
                    checkLoading ||
                    (preSolveReport && !preSolveReport.valid)
                  }
                >
                  {isJobRunning ? t('generate.runningBtn') : t('generate.startBtn')}
                </Button>
              </div>
            </form>
          </motion.section>

          {/* Pre-Solve Report */}
          <PreSolveReport
            report={preSolveReport}
            loading={checkLoading}
            error={checkError}
            onRecheck={() => runPreSolveCheck(selectedTermId)}
          />

          {/* Active Job Progress & SSE */}
          {activeJob && (
            <JobProgressCard
              job={activeJob}
              sseState={sseState}
              reconnectInfo={reconnectInfo}
              onCancel={() => setCancelConfirmOpen(true)}
              cancelling={cancelling}
              onOpenResult={openVersionInViewer}
            />
          )}

          {/* Unmet Constraint Report if finished with hard violations */}
          {activeJob?.status === 'DONE' && resultVersion && (
            <UnmetConstraintsPanel version={resultVersion} />
          )}

          {/* Recent Jobs Table */}
          <section
            aria-labelledby="recent-jobs-caption"
            className="rounded-2xl border border-slate-200 bg-white shadow-xs overflow-hidden"
          >
            <div className="flex items-center justify-between px-5 py-4 border-b border-slate-100">
              <h2 id="recent-jobs-caption" className="text-sm font-bold text-slate-900">
                Recent Solve Jobs
              </h2>
              <Button
                variant="ghost"
                size="sm"
                icon={RefreshCw}
                onClick={() => loadRecentJobs(selectedTermId)}
              >
                Refresh
              </Button>
            </div>

            {jobsLoading ? (
              <div className="flex justify-center py-10">
                <Spinner />
              </div>
            ) : recentJobs.length === 0 ? (
              <div className="p-8 text-center text-sm text-slate-500">
                No solve jobs recorded for this term yet.
              </div>
            ) : (
              <div tabIndex={0} role="region" aria-labelledby="recent-jobs-caption" className="overflow-x-auto">
                <table className="w-full text-left border-collapse">
                  <caption className="sr-only">Recent timetable generation jobs</caption>
                  <thead>
                    <tr className="bg-slate-50/80 border-b border-slate-200">
                      <th scope="col" className="px-4 py-3 text-xs font-semibold text-slate-500 uppercase">
                        Job
                      </th>
                      <th scope="col" className="px-4 py-3 text-xs font-semibold text-slate-500 uppercase">
                        Status
                      </th>
                      <th scope="col" className="px-4 py-3 text-xs font-semibold text-slate-500 uppercase">
                        Scores
                      </th>
                      <th scope="col" className="px-4 py-3 text-xs font-semibold text-slate-500 uppercase">
                        Duration
                      </th>
                      <th scope="col" className="px-4 py-3 text-xs font-semibold text-slate-500 uppercase text-right">
                        Actions
                      </th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-sm">
                    {recentJobs.map((job) => (
                      <tr key={job.id} className="hover:bg-slate-50/70">
                        <th scope="row" className="px-4 py-3 font-bold text-slate-900">
                          #{job.id}
                        </th>
                        <td className="px-4 py-3">
                          <Badge variant={STATUS_BADGE[job.status] || 'slate'} size="sm">
                            {job.status}
                          </Badge>
                        </td>
                        <td className="px-4 py-3 font-mono text-xs text-slate-700">
                          {job.bestHardScore != null
                            ? `${job.bestHardScore} hard / ${job.bestSoftScore ?? 0} soft`
                            : '—'}
                        </td>
                        <td className="px-4 py-3 text-xs text-slate-600">
                          {job.elapsedMs != null ? `${(job.elapsedMs / 1000).toFixed(1)}s` : `${job.timeLimitSec}s limit`}
                        </td>
                        <td className="px-4 py-3 text-right space-x-2">
                          {(job.status === 'QUEUED' || job.status === 'RUNNING') && (
                            <Button
                              variant="outline"
                              size="sm"
                              icon={Play}
                              onClick={() => attachJobStream(job)}
                            >
                              Watch Live
                            </Button>
                          )}
                          {job.status === 'DONE' && job.versionId && (
                            <Button
                              variant="secondary"
                              size="sm"
                              icon={ExternalLink}
                              onClick={() => openVersionInViewer(job.versionId)}
                            >
                              Open Version #{job.versionId}
                            </Button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}

      <ConfirmDialog
        isOpen={cancelConfirmOpen}
        onClose={() => setCancelConfirmOpen(false)}
        onConfirm={handleConfirmCancel}
        title="Cancel Running Generation?"
        message="Stopping this solver job discards the in-progress search and leaves existing timetable versions untouched."
        confirmText="Stop Solver"
        confirmVariant="danger"
        isLoading={cancelling}
      />
    </div>
  );
};

export default GenerateTimetablePage;
