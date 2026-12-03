import { useEffect, useState, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  GitBranch,
  GitCompare,
  CheckCircle,
  Archive,
  RotateCcw,
  ExternalLink,
  AlertTriangle,
  Sparkles,
  RefreshCw,
  Share2,
} from 'lucide-react';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import VersionCompareModal from '../../components/versions/VersionCompareModal';
import ShareLinkModal from '../../components/timetable/ShareLinkModal';
import { useAuth } from '../../hooks/useAuth';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import academicService from '../../services/academicService';
import timetableService from '../../services/timetableService';

const VERSION_BADGE = {
  PUBLISHED: 'emerald',
  DRAFT: 'indigo',
  ARCHIVED: 'slate',
};

function formatDateTime(isoString) {
  if (!isoString) return '—';
  try {
    return new Date(isoString).toLocaleString();
  } catch {
    return isoString;
  }
}

export const VersionsPage = () => {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { isTeacher } = useAuth();
  const toast = useToast();
  const canManage = !isTeacher();

  const [terms, setTerms] = useState([]);
  const [yearsById, setYearsById] = useState({});
  const [selectedTermId, setSelectedTermId] = useState('');
  const [versions, setVersions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Compare selection (max 2)
  const [compareIds, setCompareIds] = useState([]);
  const [compareOpen, setCompareOpen] = useState(false);

  // Confirm lifecycle action
  const [pendingAction, setPendingAction] = useState(null); // { type: 'publish'|'archive'|'rollback', version }
  const [actionLoading, setActionLoading] = useState(false);
  const [shareVersion, setShareVersion] = useState(null);

  const loadTerms = useCallback(async () => {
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
      setTerms(termRes?.content || []);
    } catch {
      // Non-fatal fallback
    }
  }, []);

  const loadVersions = useCallback(async (termId = '', withSpinner = true) => {
    if (withSpinner) {
      setLoading(true);
    }
    setError('');
    try {
      const data = await timetableService.getVersions(termId ? Number(termId) : null);
      const list = Array.isArray(data) ? data : data?.content || [];
      list.sort((a, b) => new Date(b.createdAt || 0) - new Date(a.createdAt || 0));
      setVersions(list);
      setCompareIds([]);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load timetable versions'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    Promise.resolve().then(() => {
      if (!cancelled) {
        loadTerms();
        loadVersions('', false);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [loadTerms, loadVersions]);

  const handleTermChange = (val) => {
    setSelectedTermId(val);
    loadVersions(val);
  };

  const toggleCompare = (versionId) => {
    setCompareIds((prev) => {
      if (prev.includes(versionId)) {
        return prev.filter((id) => id !== versionId);
      }
      if (prev.length >= 2) {
        return [prev[1], versionId];
      }
      return [...prev, versionId];
    });
  };

  const handleExecuteAction = async () => {
    if (!pendingAction) return;
    const { type, version } = pendingAction;
    setActionLoading(true);
    try {
      if (type === 'publish') {
        await timetableService.publishVersion(version.id);
        toast.success(`Published "${version.name}" for its term`);
      } else if (type === 'archive') {
        await timetableService.archiveVersion(version.id);
        toast.success(`Archived "${version.name}"`);
      } else if (type === 'rollback') {
        const cloned = await timetableService.rollbackVersion(version.id);
        toast.success(`Restored "${version.name}" as new draft "${cloned.name}"`);
      }
      setPendingAction(null);
      await loadVersions(selectedTermId);
    } catch (err) {
      toast.error(getErrorMessage(err, `Failed to ${type} version`));
    } finally {
      setActionLoading(false);
    }
  };

  const compareVersionA = versions.find((v) => v.id === compareIds[0]);
  const compareVersionB = versions.find((v) => v.id === compareIds[1]);
  const termsById = Object.fromEntries(terms.map((t) => [t.id, t]));

  return (
    <div className="space-y-6">
      <PageHeader
        title={t('versions.title')}
        subtitle={t('versions.subtitle')}
      >
        <div className="flex items-center gap-2.5 flex-wrap">
          {compareIds.length === 2 && (
            <Button
              variant="primary"
              size="md"
              icon={GitCompare}
              onClick={() => setCompareOpen(true)}
            >
              {t('versions.compareSelected')}
            </Button>
          )}
          <Button
            variant="outline"
            size="md"
            icon={RefreshCw}
            onClick={() => loadVersions(selectedTermId)}
          >
            {t('common.refresh')}
          </Button>
          {canManage && (
            <Button
              variant="primary"
              size="md"
              icon={Sparkles}
              onClick={() => navigate('/generate')}
            >
              {t('versions.generateNew')}
            </Button>
          )}
        </div>
      </PageHeader>

      {/* Filters & Compare Bar */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
        <div className="w-full sm:w-72">
          <Select
            id="versions-term-filter"
            label="Filter by Term"
            value={selectedTermId}
            onChange={(e) => handleTermChange(e.target.value)}
            options={[
              { value: '', label: 'All Terms' },
              ...terms.map((t) => ({
                value: String(t.id),
                label: `${yearsById[t.academicYearId] || 'Year'} — Term ${t.termNo}`,
              })),
            ]}
          />
        </div>

        <div className="text-xs text-slate-600 flex items-center gap-2">
          <GitCompare className="w-4 h-4 text-indigo-500 shrink-0" aria-hidden="true" />
          <span>
            {compareIds.length === 0 && 'Select any 2 versions below to compare moved lessons.'}
            {compareIds.length === 1 && 'Select 1 more version to compare side by side.'}
            {compareIds.length === 2 && '2 versions selected. Click "Compare Selected (2)" above.'}
          </span>
        </div>
      </div>

      {error && (
        <ErrorAlert
          title="Could not load versions"
          message={error}
          onRetry={() => loadVersions(selectedTermId)}
        />
      )}

      {loading ? (
        <div className="flex justify-center py-20">
          <Spinner size="lg" />
        </div>
      ) : versions.length === 0 ? (
        <EmptyState
          icon={GitBranch}
          title="No Timetable Versions Yet"
          description="Generate a timetable automatically or create a manual draft version to get started."
          actionLabel={canManage ? 'Generate Timetable' : undefined}
          onAction={canManage ? () => navigate('/generate') : undefined}
        />
      ) : (
        <div className="rounded-2xl border border-slate-200 bg-white shadow-xs overflow-hidden">
          <div tabIndex={0} role="region" aria-label="Timetable versions list" className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <caption className="sr-only">School timetable versions</caption>
              <thead>
                <tr className="bg-slate-50/80 border-b border-slate-200 text-xs font-semibold text-slate-500 uppercase tracking-wider">
                  <th scope="col" className="px-4 py-3.5 w-12">Compare</th>
                  <th scope="col" className="px-4 py-3.5">Version</th>
                  <th scope="col" className="px-4 py-3.5">Status</th>
                  <th scope="col" className="px-4 py-3.5">Scores</th>
                  <th scope="col" className="px-4 py-3.5">Creator & Created</th>
                  <th scope="col" className="px-4 py-3.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 text-sm">
                {versions.map((v) => {
                  const termInfo = termsById[v.termId];
                  const yearVal = termInfo ? yearsById[termInfo.academicYearId] : '';
                  const isSelected = compareIds.includes(v.id);
                  const hasBrokenHard = v.hardScore != null && v.hardScore < 0;

                  return (
                    <tr
                      key={v.id}
                      className={`transition-colors ${
                        isSelected ? 'bg-indigo-50/40' : 'hover:bg-slate-50/70'
                      }`}
                    >
                      <td className="px-4 py-3.5">
                        <input
                          type="checkbox"
                          aria-label={`Select ${v.name} for comparison`}
                          checked={isSelected}
                          onChange={() => toggleCompare(v.id)}
                          className="w-4 h-4 accent-indigo-600 rounded cursor-pointer"
                        />
                      </td>
                      <th scope="row" className="px-4 py-3.5 font-normal">
                        <div className="font-bold text-slate-900">
                          {v.name || `Version #${v.id}`}
                        </div>
                        <div className="text-xs text-slate-500 mt-0.5">
                          ID #{v.id}
                          {termInfo ? ` • ${yearVal} Term ${termInfo.termNo}` : ` • Term #${v.termId}`}
                          {v.solveJobId ? ` • Solver Job #${v.solveJobId}` : ' • Manual Draft'}
                        </div>
                      </th>
                      <td className="px-4 py-3.5">
                        <div className="flex flex-col items-start gap-1">
                          <Badge variant={VERSION_BADGE[v.status] || 'slate'} size="sm">
                            {v.status}
                          </Badge>
                          {v.publishedAt && v.status === 'PUBLISHED' && (
                            <span className="text-[11px] text-emerald-700">
                              Published {formatDateTime(v.publishedAt)}
                            </span>
                          )}
                        </div>
                      </td>
                      <td className="px-4 py-3.5">
                        {v.hardScore == null ? (
                          <span className="text-xs text-slate-400">Manual / Unscored</span>
                        ) : (
                          <div className="flex flex-col gap-1 items-start">
                            <span
                              className={`font-mono text-xs font-bold ${
                                hasBrokenHard ? 'text-rose-700' : 'text-emerald-700'
                              }`}
                            >
                              {v.hardScore} hard / {v.softScore ?? 0} soft
                            </span>
                            {hasBrokenHard && (
                              <Badge variant="amber" size="sm">
                                <AlertTriangle className="w-3 h-3 mr-1" aria-hidden="true" />
                                Unmet constraints
                              </Badge>
                            )}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3.5 text-xs text-slate-600">
                        <div className="font-semibold text-slate-800">
                          {v.createdByName || (v.createdBy ? `User #${v.createdBy}` : 'Automated Solver')}
                        </div>
                        <div className="text-slate-400 mt-0.5">{formatDateTime(v.createdAt)}</div>
                      </td>
                      <td className="px-4 py-3.5 text-right">
                        <div className="inline-flex items-center justify-end gap-1.5 flex-wrap">
                          <Button
                            variant="outline"
                            size="sm"
                            icon={ExternalLink}
                            onClick={() => navigate(`/timetable?versionId=${v.id}`)}
                          >
                            {t('versions.open')}
                          </Button>

                          {canManage && v.status === 'PUBLISHED' && (
                            <Button
                              variant="outline"
                              size="sm"
                              icon={Share2}
                              onClick={() => setShareVersion(v)}
                            >
                              {t('timetable.shareLink')}
                            </Button>
                          )}

                          {canManage && v.status !== 'PUBLISHED' && (
                            <Button
                              variant="emerald"
                              size="sm"
                              icon={CheckCircle}
                              onClick={() => setPendingAction({ type: 'publish', version: v })}
                            >
                              {t('versions.publish')}
                            </Button>
                          )}

                          {canManage && v.status !== 'ARCHIVED' && (
                            <Button
                              variant="secondary"
                              size="sm"
                              icon={Archive}
                              onClick={() => setPendingAction({ type: 'archive', version: v })}
                            >
                              {t('versions.archive')}
                            </Button>
                          )}

                          {canManage && (
                            <Button
                              variant="ghost"
                              size="sm"
                              icon={RotateCcw}
                              onClick={() => setPendingAction({ type: 'rollback', version: v })}
                            >
                              {t('versions.rollback')}
                            </Button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <VersionCompareModal
        isOpen={compareOpen}
        onClose={() => setCompareOpen(false)}
        versionA={compareVersionA}
        versionB={compareVersionB}
      />

      <ShareLinkModal
        isOpen={Boolean(shareVersion)}
        onClose={() => setShareVersion(null)}
        version={shareVersion}
      />

      <ConfirmDialog
        isOpen={Boolean(pendingAction)}
        onClose={() => setPendingAction(null)}
        onConfirm={handleExecuteAction}
        title={
          pendingAction?.type === 'publish'
            ? 'Publish Timetable Version?'
            : pendingAction?.type === 'archive'
            ? 'Archive Timetable Version?'
            : 'Roll Back to This Version?'
        }
        message={
          pendingAction?.type === 'publish'
            ? `Publishing "${pendingAction?.version?.name}" will make it the active published timetable for this term and automatically archive any previously published version for the same term.`
            : pendingAction?.type === 'archive'
            ? `Archiving "${pendingAction?.version?.name}" moves it out of active use while preserving all entries for future comparison or rollback.`
            : `Rolling back clones all entries and pins from "${pendingAction?.version?.name}" into a new active draft version without deleting existing history.`
        }
        confirmText={
          pendingAction?.type === 'publish'
            ? 'Publish Version'
            : pendingAction?.type === 'archive'
            ? 'Archive'
            : 'Restore as New Draft'
        }
        confirmVariant={pendingAction?.type === 'publish' ? 'emerald' : 'primary'}
        isLoading={actionLoading}
      />
    </div>
  );
};

export default VersionsPage;
