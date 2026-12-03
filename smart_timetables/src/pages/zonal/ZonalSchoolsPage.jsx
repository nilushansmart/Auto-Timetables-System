import { useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import {
  Building2,
  Download,
  Eye,
  RefreshCw,
  Search,
  ShieldCheck,
  X,
} from 'lucide-react';
import zonalService, { downloadSchoolsCsvFromRows } from '../../services/zonalService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import { pageVariants, MOTION_DURATION, MOTION_EASE } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { TableSkeleton } from '../../components/common/Skeleton';
import ZonalSchoolDetailDrawer from './ZonalSchoolDetailDrawer';

const STATUS_BADGE = {
  PUBLISHED: 'success',
  DRAFT: 'warning',
  NONE: 'danger',
};

const ZonalSchoolsPage = () => {
  const { t } = useTranslation();
  const toast = useToast();

  const [schools, setSchools] = useState([]);
  const [allAssignedSchools, setAllAssignedSchools] = useState([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [zoneFilter, setZoneFilter] = useState('');
  const [districtFilter, setDistrictFilter] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');

  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);
  const [selectedSchool, setSelectedSchool] = useState(null);

  useEffect(() => {
    let active = true;
    zonalService
      .getSchools({
        zone: zoneFilter || undefined,
        district: districtFilter || undefined,
        schoolType: typeFilter || undefined,
        timetableStatus: statusFilter || undefined,
      })
      .then((res) => {
        if (!active) return;
        const rows = Array.isArray(res) ? res : [];
        setSchools(rows);
        if (!zoneFilter && !districtFilter && !typeFilter && !statusFilter) {
          setAllAssignedSchools(rows);
        }
        setError(null);
      })
      .catch((err) => {
        if (!active) return;
        setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [zoneFilter, districtFilter, typeFilter, statusFilter, refreshTick]);

  const filterOptionSources = allAssignedSchools.length > 0 ? allAssignedSchools : schools;

  const zoneOptions = useMemo(() => {
    const unique = Array.from(
      new Set(filterOptionSources.map((s) => s.zone).filter(Boolean))
    ).sort();
    return [{ value: '', label: t('platform.allZones') }, ...unique.map((z) => ({ value: z, label: z }))];
  }, [filterOptionSources, t]);

  const districtOptions = useMemo(() => {
    const unique = Array.from(
      new Set(filterOptionSources.map((s) => s.district).filter(Boolean))
    ).sort();
    return [{ value: '', label: t('zonal.allDistricts') }, ...unique.map((d) => ({ value: d, label: d }))];
  }, [filterOptionSources, t]);

  const typeOptions = useMemo(() => {
    const unique = Array.from(
      new Set(filterOptionSources.map((s) => s.schoolType).filter(Boolean))
    ).sort();
    return [{ value: '', label: t('zonal.allTypes') }, ...unique.map((st) => ({ value: st, label: st }))];
  }, [filterOptionSources, t]);

  const statusOptions = useMemo(
    () => [
      { value: '', label: t('zonal.allStatuses') },
      { value: 'PUBLISHED', label: t('zonal.statusPublished') },
      { value: 'DRAFT', label: t('zonal.statusDraft') },
      { value: 'NONE', label: t('zonal.statusNone') },
    ],
    [t]
  );

  const visibleSchools = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return schools;
    return schools.filter((s) =>
      `${s.schoolName || ''} ${s.censusNo || ''} ${s.zone || ''} ${s.district || ''}`
        .toLowerCase()
        .includes(q)
    );
  }, [schools, searchQuery]);

  const handleFilterChange = (setter) => (value) => {
    setLoading(true);
    setError(null);
    setter(value);
  };

  const hasActiveFilters = Boolean(
    searchQuery || zoneFilter || districtFilter || typeFilter || statusFilter
  );

  const handleClearFilters = () => {
    setSearchQuery('');
    if (zoneFilter || districtFilter || typeFilter || statusFilter) {
      setLoading(true);
      setError(null);
      setZoneFilter('');
      setDistrictFilter('');
      setTypeFilter('');
      setStatusFilter('');
    }
  };

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const handleExportCsv = async () => {
    setExporting(true);
    try {
      if (searchQuery.trim() || statusFilter) {
        downloadSchoolsCsvFromRows(visibleSchools, 'zonal-filtered-schools.csv');
      } else {
        await zonalService.exportCsv({
          zone: zoneFilter || undefined,
          district: districtFilter || undefined,
          schoolType: typeFilter || undefined,
        });
      }
      toast.success(t('zonal.exportSuccess'));
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setExporting(false);
    }
  };

  const getStatusLabel = (status) => {
    if (status === 'PUBLISHED') return t('zonal.statusPublished');
    if (status === 'DRAFT') return t('zonal.statusDraft');
    return t('zonal.statusNone');
  };

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="space-y-6"
    >
      <PageHeader
        title={t('zonal.schoolsTitle')}
        subtitle={t('zonal.schoolsSubtitle')}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-indigo-50 text-indigo-700 border border-indigo-200 text-xs font-semibold">
              <ShieldCheck className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{t('zonal.readOnlyBadge')}</span>
            </span>
            <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
              {t('common.refresh')}
            </Button>
            <Button
              variant="primary"
              icon={Download}
              onClick={handleExportCsv}
              isLoading={exporting}
            >
              {t('zonal.exportCsv')}
            </Button>
          </div>
        }
      />

      {/* Filter & Search Bar */}
      <div className="bg-white rounded-2xl border border-slate-200 p-4 space-y-3">
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-5 gap-3">
          <div className="relative xl:col-span-2">
            <Search
              className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <Input
              aria-label={t('zonal.searchPlaceholder')}
              placeholder={t('zonal.searchPlaceholder')}
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              className="pl-9"
            />
          </div>

          <Select
            aria-label={t('platform.filterZone')}
            value={zoneFilter}
            onChange={(e) => handleFilterChange(setZoneFilter)(e.target.value)}
            options={zoneOptions}
            placeholder={null}
          />

          <Select
            aria-label={t('platform.district')}
            value={districtFilter}
            onChange={(e) => handleFilterChange(setDistrictFilter)(e.target.value)}
            options={districtOptions}
            placeholder={null}
          />

          <div className="grid grid-cols-2 gap-2">
            <Select
              aria-label={t('platform.filterType')}
              value={typeFilter}
              onChange={(e) => handleFilterChange(setTypeFilter)(e.target.value)}
              options={typeOptions}
              placeholder={null}
            />
            <Select
              aria-label={t('platform.filterStatus')}
              value={statusFilter}
              onChange={(e) => handleFilterChange(setStatusFilter)(e.target.value)}
              options={statusOptions}
              placeholder={null}
            />
          </div>
        </div>

        {hasActiveFilters && (
          <div className="flex items-center justify-between text-xs text-slate-500 pt-1">
            <span>
              {visibleSchools.length} {t('zonal.totalSchools').toLowerCase()}
            </span>
            <button
              type="button"
              onClick={handleClearFilters}
              className="inline-flex items-center gap-1 text-indigo-600 hover:text-indigo-800 font-semibold cursor-pointer"
            >
              <X className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{t('zonal.clearFilters')}</span>
            </button>
          </div>
        )}
      </div>

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      {loading ? (
        <TableSkeleton rows={6} columns={7} />
      ) : visibleSchools.length === 0 ? (
        <EmptyState
          icon={Building2}
          title={t('zonal.noSchoolsTitle')}
          description={t('zonal.noSchoolsDesc')}
          actionLabel={hasActiveFilters ? t('zonal.clearFilters') : undefined}
          onAction={hasActiveFilters ? handleClearFilters : undefined}
        />
      ) : (
        <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-sm">
              <thead>
                <tr className="bg-slate-50 border-b border-slate-200 text-xs uppercase tracking-wider text-slate-500">
                  <th className="py-3 px-4 font-semibold">{t('zonal.colSchool')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colZoneDistrict')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colType')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colTeachersClasses')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colTimetable')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colLoad')}</th>
                  <th className="py-3 px-4 font-semibold">{t('zonal.colGapsSubs')}</th>
                  <th className="py-3 px-4 font-semibold text-right">{t('common.actions')}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                <AnimatePresence initial={false}>
                  {visibleSchools.map((school) => (
                    <motion.tr
                      key={school.schoolId}
                      layout
                      initial={{ opacity: 0, y: 6 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0 }}
                      transition={{ duration: MOTION_DURATION.fast, ease: MOTION_EASE }}
                      onClick={() => setSelectedSchool(school)}
                      className="hover:bg-indigo-50/40 transition-colors cursor-pointer"
                    >
                      <td className="py-3 px-4">
                        <div className="font-semibold text-slate-900">{school.schoolName}</div>
                        {school.censusNo && (
                          <div className="text-xs font-mono text-slate-500">#{school.censusNo}</div>
                        )}
                      </td>
                      <td className="py-3 px-4 text-slate-700">
                        <div>{school.zone || '—'}</div>
                        <div className="text-xs text-slate-500">{school.district || '—'}</div>
                      </td>
                      <td className="py-3 px-4">
                        <Badge variant="neutral">{school.schoolType || '—'}</Badge>
                      </td>
                      <td className="py-3 px-4 tabular-nums text-slate-800">
                        {school.teacherCount} / {school.classCount}
                      </td>
                      <td className="py-3 px-4 whitespace-nowrap">
                        <Badge variant={STATUS_BADGE[school.timetableStatus] || 'neutral'}>
                          {getStatusLabel(school.timetableStatus)}
                        </Badge>
                      </td>
                      <td className="py-3 px-4 tabular-nums text-slate-700">
                        {Number(school.averageTeacherLoad || 0).toFixed(1)} / {school.maxTeacherLoad}
                      </td>
                      <td className="py-3 px-4 tabular-nums">
                        <div className="flex items-center gap-1.5">
                          <Badge variant={school.subjectCoverageGapCount > 0 ? 'danger' : 'neutral'}>
                            {school.subjectCoverageGapCount}
                          </Badge>
                          <Badge variant={school.substitutionCount > 0 ? 'warning' : 'neutral'}>
                            {school.substitutionCount}
                          </Badge>
                        </div>
                      </td>
                      <td className="py-3 px-4 text-right whitespace-nowrap">
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            setSelectedSchool(school);
                          }}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold text-indigo-700 hover:bg-indigo-100 transition-colors cursor-pointer"
                        >
                          <Eye className="w-3.5 h-3.5" aria-hidden="true" />
                          <span>{t('zonal.inspectSchool')}</span>
                        </button>
                      </td>
                    </motion.tr>
                  ))}
                </AnimatePresence>
              </tbody>
            </table>
          </div>
        </div>
      )}

      <ZonalSchoolDetailDrawer
        isOpen={Boolean(selectedSchool)}
        schoolSummary={selectedSchool}
        onClose={() => setSelectedSchool(null)}
      />
    </motion.div>
  );
};

export default ZonalSchoolsPage;
