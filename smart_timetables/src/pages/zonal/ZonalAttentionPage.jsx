import { useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  AlertTriangle,
  BookX,
  CalendarX2,
  CheckCircle2,
  Download,
  Eye,
  Gauge,
  RefreshCw,
  ShieldCheck,
} from 'lucide-react';
import zonalService, { downloadSchoolsCsvFromRows } from '../../services/zonalService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import { pageVariants, cardItemVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton } from '../../components/common/Skeleton';
import ZonalSchoolDetailDrawer from './ZonalSchoolDetailDrawer';

const PEAK_LOAD_THRESHOLD = 30;
const AVG_LOAD_THRESHOLD = 26;

const ZonalAttentionPage = () => {
  const { t } = useTranslation();
  const toast = useToast();

  const [schools, setSchools] = useState([]);
  const [activeCategory, setActiveCategory] = useState('all');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0);
  const [selectedSchool, setSelectedSchool] = useState(null);

  useEffect(() => {
    let active = true;
    zonalService
      .getDashboard()
      .then((res) => {
        if (!active) return;
        setSchools(res?.schools || []);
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
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((prev) => prev + 1);
  };

  const unpublishedSchools = useMemo(
    () =>
      schools
        .filter((s) => s.timetableStatus !== 'PUBLISHED')
        .sort((a, b) => (a.timetableStatus === 'NONE' ? -1 : b.timetableStatus === 'NONE' ? 1 : 0)),
    [schools]
  );

  const overloadSchools = useMemo(
    () =>
      schools.filter(
        (s) =>
          Number(s.maxTeacherLoad || 0) >= PEAK_LOAD_THRESHOLD ||
          Number(s.averageTeacherLoad || 0) >= AVG_LOAD_THRESHOLD ||
          Number(s.teachersWithNoLessonsCount || 0) > 0
      ),
    [schools]
  );

  const gapSchools = useMemo(
    () =>
      schools
        .filter((s) => Number(s.subjectCoverageGapCount || 0) > 0)
        .sort((a, b) => Number(b.subjectCoverageGapCount) - Number(a.subjectCoverageGapCount)),
    [schools]
  );

  const currentExportRows = useMemo(() => {
    if (activeCategory === 'unpublished') return unpublishedSchools;
    if (activeCategory === 'overload') return overloadSchools;
    if (activeCategory === 'gaps') return gapSchools;
    const ids = new Set();
    const merged = [];
    for (const row of [...unpublishedSchools, ...overloadSchools, ...gapSchools]) {
      if (!ids.has(row.schoolId)) {
        ids.add(row.schoolId);
        merged.push(row);
      }
    }
    return merged;
  }, [activeCategory, unpublishedSchools, overloadSchools, gapSchools]);

  const handleExportCsv = () => {
    downloadSchoolsCsvFromRows(currentExportRows, 'zonal-attention-list.csv');
    toast.success(t('zonal.exportSuccess'));
  };

  const tabs = [
    { id: 'all', label: t('zonal.tabAllIssues'), count: currentExportRows.length },
    { id: 'unpublished', label: t('zonal.tabUnpublished'), count: unpublishedSchools.length },
    { id: 'overload', label: t('zonal.tabOverload'), count: overloadSchools.length },
    { id: 'gaps', label: t('zonal.tabGaps'), count: gapSchools.length },
  ];

  const renderSection = ({ show, title, description, icon: Icon, iconColor, rows, renderMetrics }) => {
    if (!show) return null;
    return (
      <motion.section
        variants={cardItemVariants}
        initial="initial"
        animate="animate"
        className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <div className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 ${iconColor}`}>
              <Icon className="w-4 h-4" aria-hidden="true" />
            </div>
            <div>
              <h2 className="text-sm font-bold text-slate-900">{title}</h2>
              <p className="text-xs text-slate-500 mt-0.5">{description}</p>
            </div>
          </div>
          <Badge variant={rows.length > 0 ? 'warning' : 'success'}>{rows.length}</Badge>
        </div>

        {rows.length === 0 ? (
          <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 px-4 py-3 flex items-center gap-2 text-xs font-medium text-emerald-800">
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" aria-hidden="true" />
            <span>{t('zonal.noIssuesInCategory')}</span>
          </div>
        ) : (
          <div className="divide-y divide-slate-100 border border-slate-100 rounded-xl overflow-hidden">
            {rows.map((school) => (
              <div
                key={school.schoolId}
                className="px-4 py-3 flex flex-wrap items-center justify-between gap-3 hover:bg-slate-50 transition-colors"
              >
                <div className="min-w-0">
                  <div className="text-sm font-semibold text-slate-900">
                    {school.schoolName}
                    {school.censusNo ? (
                      <span className="ml-2 text-xs font-mono text-slate-500">
                        #{school.censusNo}
                      </span>
                    ) : null}
                  </div>
                  <div className="text-xs text-slate-500">
                    {[school.zone, school.district, school.schoolType].filter(Boolean).join(' · ') || '—'}
                  </div>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {renderMetrics(school)}
                  <button
                    type="button"
                    onClick={() => setSelectedSchool(school)}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold text-indigo-700 hover:bg-indigo-100 transition-colors cursor-pointer"
                  >
                    <Eye className="w-3.5 h-3.5" aria-hidden="true" />
                    <span>{t('zonal.inspectSchool')}</span>
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </motion.section>
    );
  };

  return (
    <motion.div
      variants={pageVariants}
      initial="initial"
      animate="animate"
      className="space-y-6"
    >
      <PageHeader
        title={t('zonal.attentionTitle')}
        subtitle={t('zonal.attentionSubtitle')}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-indigo-50 text-indigo-700 border border-indigo-200 text-xs font-semibold">
              <ShieldCheck className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{t('zonal.readOnlyBadge')}</span>
            </span>
            <Button variant="secondary" icon={RefreshCw} onClick={handleRefresh}>
              {t('common.refresh')}
            </Button>
            <Button variant="primary" icon={Download} onClick={handleExportCsv}>
              {t('zonal.exportCsv')}
            </Button>
          </div>
        }
      />

      {/* Category Filter Tabs */}
      <div className="bg-white rounded-2xl border border-slate-200 p-3">
        <div
          role="tablist"
          aria-label={t('zonal.attentionTitle')}
          className="flex flex-wrap items-center gap-1.5"
        >
          {tabs.map((tab) => {
            const active = activeCategory === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => setActiveCategory(tab.id)}
                className={`inline-flex items-center gap-2 px-3.5 py-2 rounded-xl text-xs font-semibold transition-colors cursor-pointer ${
                  active
                    ? 'bg-indigo-600 text-white'
                    : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                }`}
              >
                <span>{tab.label}</span>
                <span
                  className={`px-1.5 py-0.5 rounded-md text-[11px] font-bold ${
                    active ? 'bg-indigo-500 text-white' : 'bg-white text-slate-700'
                  }`}
                >
                  {tab.count}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {error && <ErrorAlert message={error} onRetry={handleRefresh} />}

      {loading ? (
        <CardGridSkeleton count={3} columns={1} />
      ) : (
        <div className="space-y-4">
          {renderSection({
            show: activeCategory === 'all' || activeCategory === 'unpublished',
            title: t('zonal.sectionUnpublishedTitle'),
            description: t('zonal.sectionUnpublishedDesc'),
            icon: CalendarX2,
            iconColor: 'bg-rose-50 text-rose-600',
            rows: unpublishedSchools,
            renderMetrics: (school) => (
              <Badge variant={school.timetableStatus === 'DRAFT' ? 'warning' : 'danger'}>
                {school.timetableStatus === 'DRAFT'
                  ? t('zonal.statusDraft')
                  : t('zonal.statusNone')}
              </Badge>
            ),
          })}

          {renderSection({
            show: activeCategory === 'all' || activeCategory === 'overload',
            title: t('zonal.sectionOverloadTitle'),
            description: t('zonal.sectionOverloadDesc', {
              peak: PEAK_LOAD_THRESHOLD,
              avg: AVG_LOAD_THRESHOLD,
            }),
            icon: Gauge,
            iconColor: 'bg-amber-50 text-amber-600',
            rows: overloadSchools,
            renderMetrics: (school) => (
              <>
                <Badge variant={school.maxTeacherLoad >= PEAK_LOAD_THRESHOLD ? 'danger' : 'neutral'}>
                  {t('zonal.maxLoadLabel')}: {school.maxTeacherLoad}
                </Badge>
                <Badge variant={school.averageTeacherLoad >= AVG_LOAD_THRESHOLD ? 'warning' : 'neutral'}>
                  {t('zonal.avgLoadLabel')}: {Number(school.averageTeacherLoad || 0).toFixed(1)}
                </Badge>
                {school.teachersWithNoLessonsCount > 0 && (
                  <Badge variant="warning">
                    {t('zonal.noLessonTeachers')}: {school.teachersWithNoLessonsCount}
                  </Badge>
                )}
              </>
            ),
          })}

          {renderSection({
            show: activeCategory === 'all' || activeCategory === 'gaps',
            title: t('zonal.sectionGapsTitle'),
            description: t('zonal.sectionGapsDesc'),
            icon: BookX,
            iconColor: 'bg-rose-50 text-rose-600',
            rows: gapSchools,
            renderMetrics: (school) => (
              <Badge variant="danger">
                <AlertTriangle className="w-3 h-3 mr-1 inline" aria-hidden="true" />
                {school.subjectCoverageGapCount}
              </Badge>
            ),
          })}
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

export default ZonalAttentionPage;
