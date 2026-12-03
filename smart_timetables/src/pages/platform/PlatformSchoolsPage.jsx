import React, { useEffect, useMemo, useState, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  Building2,
  Plus,
  Search,
  ChevronDown,
  ChevronRight,
  Users,
  GraduationCap,
  Clock,
  CalendarCheck,
  Power,
  PowerOff,
  ExternalLink,
  RefreshCw,
} from 'lucide-react';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { useDebounce } from '../../hooks/useDebounce';
import { useToast } from '../../hooks/useToast';
import { pageVariants, expandPanelVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import Table, {
  TableHeader,
  TableBody,
  TableRow,
  TableHead,
  TableCell,
} from '../../components/common/Table';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import { TableSkeleton } from '../../components/common/Skeleton';
import {
  SCHOOL_TYPES,
  SCHOOL_TYPE_LABELS,
  formatDate,
  formatDateTime,
  getSchoolLifecycleStatus,
  getSchoolStatusBadgeVariant,
  getSubscriptionBadgeVariant,
} from './platformUtils';

export const PlatformSchoolsPage = () => {
  const { t } = useTranslation();
  const toast = useToast();
  const navigate = useNavigate();

  const [schools, setSchools] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [searchTerm, setSearchTerm] = useState('');
  const debouncedSearch = useDebounce(searchTerm, 200);
  const [typeFilter, setTypeFilter] = useState('');
  const [zoneFilter, setZoneFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [includeDeleted, setIncludeDeleted] = useState(true);

  const [expandedIds, setExpandedIds] = useState({});
  const [confirmTarget, setConfirmTarget] = useState(null);
  const [actionLoading, setActionLoading] = useState(false);

  const fetchSchools = useCallback(async (showSpinner = true) => {
    if (showSpinner) {
      setLoading(true);
    }
    setError('');
    try {
      const data = await platformService.listSchools({
        page: 0,
        size: 200,
        includeDeleted,
      });
      setSchools(Array.isArray(data?.content) ? data.content : []);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [includeDeleted]);

  useEffect(() => {
    let active = true;
    platformService
      .listSchools({ page: 0, size: 200, includeDeleted })
      .then((data) => {
        if (!active) return;
        setSchools(Array.isArray(data?.content) ? data.content : []);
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
  }, [includeDeleted]);

  const zoneOptions = useMemo(() => {
    const zones = Array.from(
      new Set(schools.map((s) => s.zone?.trim()).filter(Boolean))
    ).sort((a, b) => a.localeCompare(b));
    return [
      { value: '', label: t('platform.allZones') },
      ...zones.map((z) => ({ value: z, label: z })),
    ];
  }, [schools, t]);

  const typeOptions = useMemo(
    () => [
      { value: '', label: t('common.all') },
      ...SCHOOL_TYPES.map((st) => ({
        value: st,
        label: SCHOOL_TYPE_LABELS[st] || st,
      })),
    ],
    [t]
  );

  const statusOptions = useMemo(
    () => [
      { value: '', label: t('common.all') },
      { value: 'ACTIVE', label: t('platform.statusActive') },
      { value: 'INACTIVE', label: t('platform.statusInactive') },
      { value: 'PENDING_DELETION', label: t('platform.statusPendingDeletion') },
    ],
    [t]
  );

  const filteredSchools = useMemo(() => {
    const q = debouncedSearch.trim().toLowerCase();
    return schools.filter((school) => {
      if (q) {
        const hay = `${school.name || ''} ${school.censusNo || ''} ${school.district || ''}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      if (typeFilter && school.type !== typeFilter) return false;
      if (zoneFilter && (school.zone || '').toLowerCase() !== zoneFilter.toLowerCase()) return false;
      const lifecycle = getSchoolLifecycleStatus(school);
      if (statusFilter && lifecycle !== statusFilter) return false;
      return true;
    });
  }, [schools, debouncedSearch, typeFilter, zoneFilter, statusFilter]);

  const toggleExpand = (schoolId) => {
    setExpandedIds((prev) => ({ ...prev, [schoolId]: !prev[schoolId] }));
  };

  const handleConfirmToggle = async () => {
    if (!confirmTarget) return;
    setActionLoading(true);
    try {
      const nextActive = !confirmTarget.active;
      if (nextActive) {
        await platformService.activateSchool(confirmTarget.id);
        toast.success(t('platform.schoolActivated'));
      } else {
        await platformService.deactivateSchool(confirmTarget.id);
        toast.success(t('platform.schoolDeactivated'));
      }
      setConfirmTarget(null);
      await fetchSchools();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setActionLoading(false);
    }
  };

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="sinhala-tamil-safe">
      <PageHeader
        title={t('platform.schoolsTitle')}
        subtitle={t('platform.schoolsSubtitle')}
      >
        <Button variant="outline" size="md" onClick={fetchSchools} disabled={loading}>
          <RefreshCw className="w-4 h-4 mr-1.5" />
          {t('common.refresh')}
        </Button>
        <Button variant="primary" size="md" onClick={() => navigate('/platform/schools/new')}>
          <Plus className="w-4 h-4 mr-1.5" />
          {t('platform.onboardSchool')}
        </Button>
      </PageHeader>

      {/* Filters Bar */}
      <div className="bg-white rounded-2xl border border-slate-200 p-4 mb-6 shadow-xs space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 items-end">
          <div className="relative">
            <Input
              label={t('common.search')}
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder={t('platform.searchSchoolsPlaceholder')}
              className="pl-9"
            />
            <Search className="w-4 h-4 text-slate-400 absolute left-3 bottom-2.5 pointer-events-none" />
          </div>
          <Select
            label={t('platform.filterType')}
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            options={typeOptions}
            placeholder={null}
          />
          <Select
            label={t('platform.filterZone')}
            value={zoneFilter}
            onChange={(e) => setZoneFilter(e.target.value)}
            options={zoneOptions}
            placeholder={null}
          />
          <Select
            label={t('platform.filterStatus')}
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            options={statusOptions}
            placeholder={null}
          />
        </div>

        <label className="inline-flex items-center gap-2 text-xs font-medium text-slate-600 cursor-pointer select-none">
          <input
            type="checkbox"
            checked={includeDeleted}
            onChange={(e) => setIncludeDeleted(e.target.checked)}
            className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
          />
          <span>{t('platform.includeDeleted')}</span>
        </label>
      </div>

      {error && (
        <div className="mb-6">
          <ErrorAlert message={error} onRetry={fetchSchools} />
        </div>
      )}

      {loading ? (
        <TableSkeleton rows={6} columns={6} />
      ) : filteredSchools.length === 0 ? (
        <EmptyState
          icon={Building2}
          title={t('platform.noSchoolsTitle')}
          description={t('platform.noSchoolsMessage')}
          actionLabel={t('platform.onboardSchool')}
          onAction={() => navigate('/platform/schools/new')}
        />
      ) : (
        <Table>
          <TableHeader>
            <tr>
              <TableHead className="w-10" />
              <TableHead>{t('platform.schoolName')}</TableHead>
              <TableHead>{t('platform.schoolType')}</TableHead>
              <TableHead>{t('platform.zone')}</TableHead>
              <TableHead>{t('common.status')}</TableHead>
              <TableHead>{t('platform.plan')}</TableHead>
              <TableHead className="text-right">{t('common.actions')}</TableHead>
            </tr>
          </TableHeader>
          <TableBody>
            {filteredSchools.map((school) => {
              const expanded = Boolean(expandedIds[school.id]);
              const lifecycle = getSchoolLifecycleStatus(school);
              const subStatus = school.subscription?.expired
                ? 'EXPIRED'
                : school.subscription?.status;

              return (
                <React.Fragment key={school.id}>
                  <TableRow>
                    <TableCell>
                      <button
                        type="button"
                        onClick={() => toggleExpand(school.id)}
                        aria-expanded={expanded}
                        aria-controls={`school-stats-${school.id}`}
                        aria-label={`${t('platform.expandUsageStats')}: ${school.name}`}
                        className="p-1.5 rounded-lg text-slate-500 hover:text-indigo-600 hover:bg-indigo-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
                      >
                        {expanded ? (
                          <ChevronDown className="w-4 h-4" />
                        ) : (
                          <ChevronRight className="w-4 h-4" />
                        )}
                      </button>
                    </TableCell>
                    <TableCell>
                      <Link
                        to={`/platform/schools/${school.id}`}
                        className="font-bold text-slate-900 hover:text-indigo-600 transition-colors block"
                      >
                        {school.name}
                      </Link>
                      <span className="text-xs text-slate-500">
                        {school.censusNo || `#${school.id}`}
                        {school.district ? ` • ${school.district}` : ''}
                      </span>
                    </TableCell>
                    <TableCell>
                      <Badge variant="slate" size="sm">
                        {SCHOOL_TYPE_LABELS[school.type] || school.type}
                      </Badge>
                    </TableCell>
                    <TableCell className="text-xs text-slate-700">
                      <div>{school.zone || '—'}</div>
                      {school.province && (
                        <div className="text-slate-400">{school.province}</div>
                      )}
                    </TableCell>
                    <TableCell>
                      <Badge variant={getSchoolStatusBadgeVariant(lifecycle)} size="sm">
                        {lifecycle === 'ACTIVE'
                          ? t('platform.statusActive')
                          : lifecycle === 'PENDING_DELETION'
                            ? t('platform.statusPendingDeletion')
                            : t('platform.statusInactive')}
                      </Badge>
                    </TableCell>
                    <TableCell>
                      {school.subscription ? (
                        <div className="space-y-0.5">
                          <Badge variant={getSubscriptionBadgeVariant(subStatus)} size="sm">
                            {school.subscription.planCode} ({subStatus})
                          </Badge>
                          <div className="text-[11px] text-slate-500">
                            {t('platform.expires')}: {formatDate(school.subscription.expiresAt)}
                          </div>
                        </div>
                      ) : (
                        <span className="text-xs text-slate-400">—</span>
                      )}
                    </TableCell>
                    <TableCell className="text-right whitespace-nowrap">
                      <div className="inline-flex items-center gap-2">
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => navigate(`/platform/schools/${school.id}`)}
                        >
                          <ExternalLink className="w-3.5 h-3.5 mr-1" />
                          {t('platform.viewDetails')}
                        </Button>
                        {!school.deletedAt && (
                          <Button
                            variant={school.active ? 'outline' : 'secondary'}
                            size="sm"
                            onClick={() => setConfirmTarget(school)}
                          >
                            {school.active ? (
                              <>
                                <PowerOff className="w-3.5 h-3.5 mr-1 text-rose-600" />
                                {t('platform.deactivate')}
                              </>
                            ) : (
                              <>
                                <Power className="w-3.5 h-3.5 mr-1 text-emerald-600" />
                                {t('platform.activate')}
                              </>
                            )}
                          </Button>
                        )}
                      </div>
                    </TableCell>
                  </TableRow>

                  <AnimatePresence initial={false}>
                    {expanded && (
                      <tr id={`school-stats-${school.id}`} className="bg-slate-50/70">
                        <td colSpan={7} className="p-0 border-t border-slate-100">
                          <motion.div
                            variants={expandPanelVariants}
                            initial="initial"
                            animate="animate"
                            exit="exit"
                            style={{ transformOrigin: 'top' }}
                            className="px-6 py-4 grid grid-cols-2 sm:grid-cols-4 gap-4"
                          >
                            <div className="bg-white rounded-xl border border-slate-200/80 p-3 flex items-center gap-3">
                              <div className="w-9 h-9 rounded-lg bg-indigo-50 text-indigo-600 flex items-center justify-center shrink-0">
                                <Users className="w-4 h-4" />
                              </div>
                              <div>
                                <div className="text-[11px] uppercase tracking-wide text-slate-400 font-semibold">
                                  {t('platform.teachers')}
                                </div>
                                <div className="text-base font-bold text-slate-900">
                                  {school.teacherCount ?? 0}
                                </div>
                              </div>
                            </div>

                            <div className="bg-white rounded-xl border border-slate-200/80 p-3 flex items-center gap-3">
                              <div className="w-9 h-9 rounded-lg bg-emerald-50 text-emerald-600 flex items-center justify-center shrink-0">
                                <GraduationCap className="w-4 h-4" />
                              </div>
                              <div>
                                <div className="text-[11px] uppercase tracking-wide text-slate-400 font-semibold">
                                  {t('platform.classes')}
                                </div>
                                <div className="text-base font-bold text-slate-900">
                                  {school.classCount ?? 0}
                                </div>
                              </div>
                            </div>

                            <div className="bg-white rounded-xl border border-slate-200/80 p-3 flex items-center gap-3">
                              <div className="w-9 h-9 rounded-lg bg-sky-50 text-sky-600 flex items-center justify-center shrink-0">
                                <Clock className="w-4 h-4" />
                              </div>
                              <div className="min-w-0">
                                <div className="text-[11px] uppercase tracking-wide text-slate-400 font-semibold">
                                  {t('platform.lastLogin')}
                                </div>
                                <div className="text-xs font-semibold text-slate-800 truncate">
                                  {formatDateTime(school.lastLoginAt, t('platform.never'))}
                                </div>
                              </div>
                            </div>

                            <div className="bg-white rounded-xl border border-slate-200/80 p-3 flex items-center gap-3">
                              <div className="w-9 h-9 rounded-lg bg-purple-50 text-purple-600 flex items-center justify-center shrink-0">
                                <CalendarCheck className="w-4 h-4" />
                              </div>
                              <div className="min-w-0">
                                <div className="text-[11px] uppercase tracking-wide text-slate-400 font-semibold">
                                  {t('platform.lastGenerated')}
                                </div>
                                <div className="text-xs font-semibold text-slate-800 truncate">
                                  {formatDateTime(school.lastTimetableGeneratedAt, t('platform.never'))}
                                </div>
                              </div>
                            </div>
                          </motion.div>
                        </td>
                      </tr>
                    )}
                  </AnimatePresence>
                </React.Fragment>
              );
            })}
          </TableBody>
        </Table>
      )}

      <ConfirmDialog
        isOpen={Boolean(confirmTarget)}
        onClose={() => !actionLoading && setConfirmTarget(null)}
        onConfirm={handleConfirmToggle}
        isLoading={actionLoading}
        title={
          confirmTarget?.active
            ? t('platform.confirmDeactivateTitle', { name: confirmTarget?.name })
            : t('platform.confirmActivateTitle', { name: confirmTarget?.name })
        }
        message={
          confirmTarget?.active
            ? t('platform.confirmDeactivateMessage')
            : t('platform.confirmActivateMessage')
        }
        confirmText={confirmTarget?.active ? t('platform.deactivate') : t('platform.activate')}
        confirmVariant={confirmTarget?.active ? 'danger' : 'primary'}
      />
    </motion.div>
  );
};

export default PlatformSchoolsPage;
