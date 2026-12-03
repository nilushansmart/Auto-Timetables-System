import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, useReducedMotion } from 'motion/react';
import { BarChart3, LineChart, Repeat } from 'lucide-react';
import { MOTION_DURATION, MOTION_EASE } from '../../motion';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';

const CHART_W = 560;
const CHART_H = 190;
const PAD_L = 36;
const PAD_R = 16;
const PAD_T = 18;
const PAD_B = 34;

export const ZonalChartsPanel = ({
  groups = [],
  schools = [],
  groupBy = 'zone',
  onGroupByChange,
  loadingComparison = false,
}) => {
  const { t } = useTranslation();
  const prefersReduced = useReducedMotion();
  const [hoveredIdx, setHoveredIdx] = useState(null);

  const visibleGroups = useMemo(() => groups.slice(0, 10), [groups]);

  const maxLoadDomain = useMemo(() => {
    const maxVal = visibleGroups.reduce(
      (acc, g) => Math.max(acc, Number(g.maxTeacherLoad || 0), Number(g.averageTeacherLoad || 0)),
      10
    );
    return Math.ceil(maxVal / 5) * 5;
  }, [visibleGroups]);

  const loadPoints = useMemo(() => {
    if (visibleGroups.length === 0) return [];
    const plotW = CHART_W - PAD_L - PAD_R;
    const plotH = CHART_H - PAD_T - PAD_B;
    const step = plotW / Math.max(1, visibleGroups.length);

    return visibleGroups.map((g, idx) => {
      const cx = PAD_L + step * idx + step / 2;
      const barWidth = Math.min(34, Math.max(14, step * 0.45));
      const avgRatio = Math.min(1, Number(g.averageTeacherLoad || 0) / maxLoadDomain);
      const maxRatio = Math.min(1, Number(g.maxTeacherLoad || 0) / maxLoadDomain);
      const barH = avgRatio * plotH;
      const barY = PAD_T + plotH - barH;
      const lineY = PAD_T + plotH - maxRatio * plotH;
      return {
        group: g,
        cx,
        barX: cx - barWidth / 2,
        barWidth,
        barY,
        barH,
        lineY,
        baseY: PAD_T + plotH,
      };
    });
  }, [visibleGroups, maxLoadDomain]);

  const linePath = useMemo(() => {
    if (loadPoints.length === 0) return '';
    return loadPoints
      .map((pt, i) => `${i === 0 ? 'M' : 'L'} ${pt.cx.toFixed(1)} ${pt.lineY.toFixed(1)}`)
      .join(' ');
  }, [loadPoints]);

  const maxGapCount = useMemo(
    () => Math.max(1, ...visibleGroups.map((g) => Number(g.subjectCoverageGapCount || 0))),
    [visibleGroups]
  );

  const topSubSchools = useMemo(
    () =>
      [...schools]
        .sort((a, b) => Number(b.substitutionCount || 0) - Number(a.substitutionCount || 0))
        .slice(0, 8),
    [schools]
  );

  const maxSubCount = useMemo(
    () => Math.max(1, ...topSubSchools.map((s) => Number(s.substitutionCount || 0))),
    [topSubSchools]
  );

  const groupByOptions = [
    { value: 'zone', label: t('zonal.groupByZone') },
    { value: 'district', label: t('zonal.groupByDistrict') },
    { value: 'province', label: t('zonal.groupByProvince') },
    { value: 'schoolType', label: t('zonal.groupByType') },
  ];

  const activeHover = hoveredIdx !== null ? loadPoints[hoveredIdx]?.group : null;

  return (
    <section aria-label={t('zonal.chartsSectionTitle')} className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-bold text-slate-900">{t('zonal.chartsSectionTitle')}</h2>
        {onGroupByChange && (
          <div className="flex items-center gap-2">
            <span className="text-xs font-medium text-slate-500">{t('zonal.groupByLabel')}:</span>
            <Select
              aria-label={t('zonal.groupByLabel')}
              value={groupBy}
              onChange={(e) => onGroupByChange(e.target.value)}
              options={groupByOptions}
              placeholder={null}
              className="w-40"
            />
          </div>
        )}
      </div>

      <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
        {/* Chart 1: Teacher Load Distribution (Growing Bars + Draw-In Peak Line) */}
        <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3">
          <div className="flex items-start justify-between gap-2">
            <div>
              <h3 className="text-sm font-bold text-slate-900 flex items-center gap-1.5">
                <LineChart className="w-4 h-4 text-indigo-600" aria-hidden="true" />
                <span>{t('zonal.loadChartTitle')}</span>
              </h3>
              <p className="text-xs text-slate-500 mt-0.5">{t('zonal.loadChartDesc')}</p>
            </div>
            <div className="flex items-center gap-3 text-[11px] font-medium shrink-0">
              <span className="inline-flex items-center gap-1 text-indigo-700">
                <span className="w-2.5 h-2.5 rounded-xs bg-indigo-500 inline-block" />
                {t('zonal.avgLoadLabel')}
              </span>
              <span className="inline-flex items-center gap-1 text-amber-700">
                <span className="w-2.5 h-0.5 bg-amber-500 inline-block" />
                {t('zonal.maxLoadLabel')}
              </span>
            </div>
          </div>

          {loadingComparison ? (
            <div className="h-48 rounded-xl bg-slate-100 animate-pulse" />
          ) : loadPoints.length === 0 ? (
            <EmptyState icon={LineChart} title={t('common.noData')} description="" />
          ) : (
            <div className="space-y-1.5">
              <svg
                viewBox={`0 0 ${CHART_W} ${CHART_H}`}
                className="w-full h-48 overflow-visible"
                role="img"
                aria-label={t('zonal.loadChartTitle')}
              >
                {[0, 0.5, 1].map((tick) => {
                  const y = PAD_T + (CHART_H - PAD_T - PAD_B) * (1 - tick);
                  const val = Math.round(maxLoadDomain * tick);
                  return (
                    <g key={tick}>
                      <line
                        x1={PAD_L}
                        x2={CHART_W - PAD_R}
                        y1={y}
                        y2={y}
                        stroke="#e2e8f0"
                        strokeDasharray="3 3"
                      />
                      <text
                        x={PAD_L - 6}
                        y={y + 3}
                        textAnchor="end"
                        fontSize="10"
                        fill="#64748b"
                      >
                        {val}
                      </text>
                    </g>
                  );
                })}

                {loadPoints.map((pt, idx) => (
                  <g
                    key={pt.group.groupKey}
                    onMouseEnter={() => setHoveredIdx(idx)}
                    onMouseLeave={() => setHoveredIdx(null)}
                    className="cursor-pointer"
                  >
                    <motion.rect
                      x={pt.barX}
                      y={pt.barY}
                      width={pt.barWidth}
                      height={Math.max(2, pt.barH)}
                      rx={4}
                      fill={hoveredIdx === idx ? '#4338ca' : '#6366f1'}
                      initial={prefersReduced ? false : { scaleY: 0, opacity: 0.4 }}
                      animate={{ scaleY: 1, opacity: 1 }}
                      transition={{
                        duration: MOTION_DURATION.page,
                        ease: MOTION_EASE,
                        delay: Math.min(idx * 0.03, 0.25),
                      }}
                      style={{
                        transformOrigin: `${pt.cx}px ${pt.baseY}px`,
                      }}
                    />
                    <text
                      x={pt.cx}
                      y={CHART_H - 12}
                      textAnchor="middle"
                      fontSize="10"
                      fill="#475569"
                    >
                      {String(pt.group.groupKey).slice(0, 11)}
                    </text>
                  </g>
                ))}

                {linePath && (
                  <motion.path
                    d={linePath}
                    fill="none"
                    stroke="#f59e0b"
                    strokeWidth={2.5}
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    initial={prefersReduced ? false : { pathLength: 0, opacity: 0 }}
                    animate={{ pathLength: 1, opacity: 1 }}
                    transition={{ duration: 0.45, ease: MOTION_EASE }}
                  />
                )}

                {loadPoints.map((pt, idx) => (
                  <motion.circle
                    key={`dot-${pt.group.groupKey}`}
                    cx={pt.cx}
                    cy={pt.lineY}
                    r={hoveredIdx === idx ? 5 : 3.5}
                    fill="#f59e0b"
                    stroke="#ffffff"
                    strokeWidth={1.5}
                    initial={prefersReduced ? false : { scale: 0, opacity: 0 }}
                    animate={{ scale: 1, opacity: 1 }}
                    transition={{
                      duration: MOTION_DURATION.fast,
                      delay: Math.min(0.15 + idx * 0.03, 0.4),
                    }}
                  />
                ))}
              </svg>

              <div className="min-h-5 text-xs text-slate-600 flex items-center justify-between px-1">
                {activeHover ? (
                  <span>
                    <strong className="text-slate-900">{activeHover.groupKey}</strong>:{' '}
                    {t('zonal.avgLoadLabel')} {Number(activeHover.averageTeacherLoad || 0).toFixed(1)} ·{' '}
                    {t('zonal.maxLoadLabel')} {activeHover.maxTeacherLoad} ({activeHover.schoolCount}{' '}
                    {t('zonal.totalSchools').toLowerCase()})
                  </span>
                ) : (
                  <span className="text-slate-400">{visibleGroups.length} group(s)</span>
                )}
              </div>
            </div>
          )}
        </div>

        {/* Chart 2: Subject Coverage Gaps */}
        <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3">
          <div>
            <h3 className="text-sm font-bold text-slate-900 flex items-center gap-1.5">
              <BarChart3 className="w-4 h-4 text-rose-600" aria-hidden="true" />
              <span>{t('zonal.gapsChartTitle')}</span>
            </h3>
            <p className="text-xs text-slate-500 mt-0.5">{t('zonal.gapsChartDesc')}</p>
          </div>

          {loadingComparison ? (
            <div className="h-48 rounded-xl bg-slate-100 animate-pulse" />
          ) : visibleGroups.length === 0 ? (
            <EmptyState icon={BarChart3} title={t('common.noData')} description="" />
          ) : (
            <div className="space-y-2.5 pt-1">
              {visibleGroups.map((g, idx) => {
                const count = Number(g.subjectCoverageGapCount || 0);
                const pct = count > 0 ? Math.max(6, Math.round((count / maxGapCount) * 100)) : 2;
                return (
                  <div key={g.groupKey} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <span className="font-medium text-slate-800 truncate">{g.groupKey}</span>
                      <span className="font-bold text-slate-900 tabular-nums">{count}</span>
                    </div>
                    <div className="h-2.5 w-full rounded-full bg-slate-100 overflow-hidden">
                      <motion.div
                        initial={prefersReduced ? false : { scaleX: 0 }}
                        animate={{ scaleX: 1 }}
                        transition={{
                          duration: MOTION_DURATION.page,
                          ease: MOTION_EASE,
                          delay: Math.min(idx * 0.03, 0.25),
                        }}
                        style={{ originX: 0, width: `${pct}%` }}
                        className={`h-full rounded-full ${
                          count > 0 ? 'bg-rose-500' : 'bg-emerald-400'
                        }`}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>

      {/* Chart 3: Substitution Counts by School */}
      <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3">
        <div>
          <h3 className="text-sm font-bold text-slate-900 flex items-center gap-1.5">
            <Repeat className="w-4 h-4 text-amber-600" aria-hidden="true" />
            <span>{t('zonal.subsChartTitle')}</span>
          </h3>
          <p className="text-xs text-slate-500 mt-0.5">{t('zonal.subsChartDesc')}</p>
        </div>

        {topSubSchools.length === 0 ? (
          <EmptyState icon={Repeat} title={t('common.noData')} description="" />
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-x-6 gap-y-2.5">
            {topSubSchools.map((s, idx) => {
              const count = Number(s.substitutionCount || 0);
              const pct = count > 0 ? Math.max(6, Math.round((count / maxSubCount) * 100)) : 2;
              return (
                <div key={s.schoolId} className="space-y-1">
                  <div className="flex items-center justify-between gap-2 text-xs">
                    <span className="font-medium text-slate-800 truncate">{s.schoolName}</span>
                    <span className="font-bold text-slate-900 tabular-nums shrink-0">{count}</span>
                  </div>
                  <div className="h-2.5 w-full rounded-full bg-slate-100 overflow-hidden">
                    <motion.div
                      initial={prefersReduced ? false : { scaleX: 0 }}
                      animate={{ scaleX: 1 }}
                      transition={{
                        duration: MOTION_DURATION.page,
                        ease: MOTION_EASE,
                        delay: Math.min(idx * 0.03, 0.24),
                      }}
                      style={{ originX: 0, width: `${pct}%` }}
                      className={`h-full rounded-full ${
                        count > 0 ? 'bg-amber-500' : 'bg-slate-300'
                      }`}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
};

export default ZonalChartsPanel;
