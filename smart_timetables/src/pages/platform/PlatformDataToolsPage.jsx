import { useCallback, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  Download,
  Trash2,
  RotateCcw,
  AlertTriangle,
  DatabaseBackup,
  ShieldAlert,
} from 'lucide-react';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import { pageVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import { CardGridSkeleton } from '../../components/common/Skeleton';
import Table, {
  TableHeader,
  TableBody,
  TableRow,
  TableHead,
  TableCell,
} from '../../components/common/Table';
import { formatDateTime, triggerBlobDownload } from './platformUtils';

export const PlatformDataToolsPage = () => {
  const [searchParams] = useSearchParams();
  const { t } = useTranslation();
  const toast = useToast();

  const [schools, setSchools] = useState([]);
  const [selectedSchoolId, setSelectedSchoolId] = useState(searchParams.get('schoolId') || '');
  const [reason, setReason] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [exportingFmt, setExportingFmt] = useState('');
  const [confirmState, setConfirmState] = useState(null); // { type: 'delete' | 'restore' | 'purge', school? }
  const [actionLoading, setActionLoading] = useState(false);

  const loadSchools = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await platformService.listSchools({ page: 0, size: 200, includeDeleted: true });
      const list = res?.content || [];
      setSchools(list);
      setSelectedSchoolId((prev) => {
        if (prev && list.some((s) => String(s.id) === String(prev))) return prev;
        return list[0]?.id ? String(list[0].id) : '';
      });
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    platformService
      .listSchools({ page: 0, size: 200, includeDeleted: true })
      .then((res) => {
        if (!active) return;
        const list = res?.content || [];
        setSchools(list);
        setSelectedSchoolId((prev) => {
          if (prev && list.some((s) => String(s.id) === String(prev))) return prev;
          return list[0]?.id ? String(list[0].id) : '';
        });
        setError('');
      })
      .catch((err) => {
        if (active) setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const selectedSchool = useMemo(
    () => schools.find((s) => String(s.id) === String(selectedSchoolId)) || null,
    [schools, selectedSchoolId]
  );

  const pendingDeletions = useMemo(
    () => schools.filter((s) => Boolean(s.deletedAt)),
    [schools]
  );

  const handleExport = async (format) => {
    if (!selectedSchool) return;
    setExportingFmt(format);
    try {
      const blob = await platformService.exportSchoolDataZip(selectedSchool.id, format);
      triggerBlobDownload(blob, `school-${selectedSchool.id}-pdpa-${format}.zip`);
      toast.success(t('platform.exportStarted'));
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setExportingFmt('');
    }
  };

  const handleConfirmAction = async () => {
    if (!confirmState) return;
    setActionLoading(true);
    try {
      if (confirmState.type === 'delete' && confirmState.school) {
        await platformService.softDeleteSchool(confirmState.school.id, reason.trim() || undefined);
        toast.success(t('platform.statusPendingDeletion'));
        setReason('');
      } else if (confirmState.type === 'restore' && confirmState.school) {
        await platformService.restoreSchool(confirmState.school.id);
        toast.success(t('platform.schoolActivated'));
      } else if (confirmState.type === 'purge') {
        const res = await platformService.purgeExpiredSchools();
        toast.success(t('platform.purgeSuccess', { count: res?.purgedSchools ?? 0 }));
      }
      setConfirmState(null);
      await loadSchools();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setActionLoading(false);
    }
  };

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="space-y-6 sinhala-tamil-safe">
      <PageHeader title={t('platform.dataToolsTitle')} subtitle={t('platform.dataToolsSubtitle')}>
        <Button
          variant="danger"
          size="md"
          onClick={() => setConfirmState({ type: 'purge' })}
          disabled={loading}
        >
          <ShieldAlert className="w-4 h-4 mr-1.5" />
          {t('platform.purgeExpiredNow')}
        </Button>
      </PageHeader>

      {error && <ErrorAlert message={error} onRetry={loadSchools} />}

      {loading ? (
        <CardGridSkeleton cards={2} />
      ) : schools.length === 0 ? (
        <EmptyState
          icon={DatabaseBackup}
          title={t('platform.noSchoolsTitle')}
          description={t('platform.noSchoolsMessage')}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          {/* Export Card */}
          <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-xs space-y-5">
            <div>
              <h2 className="text-base font-bold text-slate-900">PDPA Data Export</h2>
              <p className="text-xs text-slate-500 mt-1">
                Download a complete, audit-logged ZIP package for portability compliance.
              </p>
            </div>

            <Select
              label={t('platform.selectSchool')}
              value={selectedSchoolId}
              onChange={(e) => setSelectedSchoolId(e.target.value)}
              options={schools.map((s) => ({
                value: String(s.id),
                label: `${s.name}${s.deletedAt ? ' (Pending Deletion)' : ''}`,
              }))}
            />

            <div className="flex flex-wrap gap-3">
              <Button
                variant="primary"
                onClick={() => handleExport('json')}
                isLoading={exportingFmt === 'json'}
                disabled={!selectedSchool || Boolean(exportingFmt)}
              >
                <Download className="w-4 h-4 mr-1.5" />
                {t('platform.exportJsonZip')}
              </Button>
              <Button
                variant="outline"
                onClick={() => handleExport('csv')}
                isLoading={exportingFmt === 'csv'}
                disabled={!selectedSchool || Boolean(exportingFmt)}
              >
                <Download className="w-4 h-4 mr-1.5" />
                {t('platform.exportCsvZip')}
              </Button>
            </div>
          </div>

          {/* Soft Delete / Cancel Flow Card */}
          <div className="bg-white rounded-2xl border border-rose-200/80 p-6 shadow-xs space-y-4">
            <div className="flex items-start gap-3">
              <div className="w-10 h-10 rounded-xl bg-rose-100 text-rose-600 flex items-center justify-center shrink-0">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div>
                <h2 className="text-base font-bold text-slate-900">{t('platform.deletionWarningTitle')}</h2>
                <p className="text-xs text-slate-600 mt-1">
                  {t('platform.deletionWarningDesc', { days: 30 })}
                </p>
              </div>
            </div>

            {selectedSchool?.deletedAt ? (
              <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 space-y-3 text-xs text-amber-900">
                <div className="font-bold">
                  {selectedSchool.name} — {t('platform.statusPendingDeletion')}
                </div>
                <div>Purge scheduled after: {formatDateTime(selectedSchool.purgeAfter)}</div>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => setConfirmState({ type: 'restore', school: selectedSchool })}
                >
                  <RotateCcw className="w-3.5 h-3.5 mr-1.5" />
                  {t('platform.cancelDeletion')}
                </Button>
              </div>
            ) : (
              <div className="space-y-3">
                <Input
                  label={t('platform.deletionReason')}
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                  placeholder="e.g. School offboarding PDPA request"
                />
                <Button
                  variant="danger"
                  onClick={() => selectedSchool && setConfirmState({ type: 'delete', school: selectedSchool })}
                  disabled={!selectedSchool}
                >
                  <Trash2 className="w-4 h-4 mr-1.5" />
                  {t('platform.startSoftDelete')}
                </Button>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Pending Deletions Table */}
      <div className="space-y-3">
        <h2 className="text-base font-bold text-slate-900">{t('platform.pendingDeletionsList')}</h2>
        {pendingDeletions.length === 0 ? (
          <EmptyState
            icon={DatabaseBackup}
            title={t('platform.noPendingDeletions')}
            description="Soft-deleted schools appear here during the retention period so you can cancel deletion if needed."
          />
        ) : (
          <Table>
            <TableHeader>
              <tr>
                <TableHead>{t('platform.schoolName')}</TableHead>
                <TableHead>Deleted At</TableHead>
                <TableHead>Purge After</TableHead>
                <TableHead className="text-right">{t('common.actions')}</TableHead>
              </tr>
            </TableHeader>
            <TableBody>
              {pendingDeletions.map((s) => (
                <TableRow key={s.id}>
                  <TableCell>
                    <div className="font-bold text-slate-900">{s.name}</div>
                    <Badge variant="rose" size="sm">{t('platform.statusPendingDeletion')}</Badge>
                  </TableCell>
                  <TableCell className="text-xs text-slate-600">{formatDateTime(s.deletedAt)}</TableCell>
                  <TableCell className="text-xs text-rose-700 font-semibold">{formatDateTime(s.purgeAfter)}</TableCell>
                  <TableCell className="text-right">
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => setConfirmState({ type: 'restore', school: s })}
                    >
                      <RotateCcw className="w-3.5 h-3.5 mr-1.5" />
                      {t('platform.cancelDeletion')}
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </div>

      <ConfirmDialog
        isOpen={Boolean(confirmState)}
        onClose={() => !actionLoading && setConfirmState(null)}
        onConfirm={handleConfirmAction}
        isLoading={actionLoading}
        title={
          confirmState?.type === 'delete'
            ? t('platform.confirmSoftDeleteTitle', { name: confirmState?.school?.name })
            : confirmState?.type === 'restore'
              ? t('platform.confirmRestoreTitle', { name: confirmState?.school?.name })
              : t('platform.confirmPurgeTitle')
        }
        message={
          confirmState?.type === 'delete'
            ? t('platform.confirmSoftDeleteMessage')
            : confirmState?.type === 'restore'
              ? t('platform.confirmRestoreMessage')
              : t('platform.confirmPurgeMessage')
        }
        confirmText={
          confirmState?.type === 'delete'
            ? t('platform.startSoftDelete')
            : confirmState?.type === 'restore'
              ? t('platform.cancelDeletion')
              : t('platform.purgeExpiredNow')
        }
        confirmVariant={confirmState?.type === 'restore' ? 'primary' : 'danger'}
      />
    </motion.div>
  );
};

export default PlatformDataToolsPage;
