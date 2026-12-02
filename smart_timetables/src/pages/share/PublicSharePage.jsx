import { useState, useEffect, useMemo } from 'react';
import { useParams, Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  CalendarDays,
  School,
  Lock,
  AlertTriangle,
  Users,
  GraduationCap,
} from 'lucide-react';
import Badge from '../../components/common/Badge';
import Spinner from '../../components/common/Spinner';
import LanguageSwitcher from '../../components/common/LanguageSwitcher';
import exportService from '../../services/exportService';
import { getLocalizedSubjectName } from '../../i18n';

export const PublicSharePage = () => {
  const { token } = useParams();
  const { t, i18n } = useTranslation();

  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [notFound, setNotFound] = useState(false);

  const [filterMode, setFilterMode] = useState('class'); // 'class' | 'teacher'
  const [selectedName, setSelectedName] = useState('');
  const [selectedDay, setSelectedDay] = useState(1);

  useEffect(() => {
    let cancelled = false;
    exportService
      .getPublicTimetable(token)
      .then((res) => {
        if (cancelled) return;
        setData(res);
        setNotFound(false);
        const defaultCls = res.classNames?.[0] || '';
        const defaultTeacher = res.teacherNames?.[0] || '';
        setSelectedName(defaultCls || defaultTeacher);
      })
      .catch(() => {
        if (!cancelled) {
          setNotFound(true);
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  const filterChoices = useMemo(() => {
    if (!data) return [];
    return filterMode === 'teacher' ? data.teacherNames || [] : data.classNames || [];
  }, [data, filterMode]);

  const effectiveSelection = filterChoices.includes(selectedName)
    ? selectedName
    : filterChoices[0] || '';

  const filteredEntries = useMemo(() => {
    if (!data?.entries) return [];
    if (!effectiveSelection) return data.entries;
    if (filterMode === 'teacher') {
      return data.entries.filter((e) => e.teacherFullName === effectiveSelection);
    }
    return data.entries.filter((e) => (e.classNames || []).includes(effectiveSelection));
  }, [data, filterMode, effectiveSelection]);

  const days = useMemo(() => {
    const slotDays = Array.from(
      new Set((data?.timeSlots || []).map((s) => Number(s.dayOfWeek)))
    ).sort((a, b) => a - b);
    return slotDays.length > 0 ? slotDays : [1, 2, 3, 4, 5];
  }, [data]);

  const periods = useMemo(() => {
    return Array.from(
      new Set((data?.timeSlots || []).map((s) => Number(s.periodNo)))
    ).sort((a, b) => a - b);
  }, [data]);

  if (loading) {
    return (
      <div className="min-h-screen bg-slate-50 flex items-center justify-center p-6">
        <Spinner size="lg" />
      </div>
    );
  }

  if (notFound || !data) {
    return (
      <div className="min-h-screen bg-slate-50 flex items-center justify-center p-4">
        <div className="max-w-md w-full rounded-3xl bg-white border border-slate-200 p-8 text-center shadow-sm space-y-4">
          <div className="w-14 h-14 mx-auto rounded-2xl bg-amber-100 text-amber-700 flex items-center justify-center">
            <AlertTriangle className="w-7 h-7" aria-hidden="true" />
          </div>
          <h1 className="text-xl font-black text-slate-900">{t('share.notFoundTitle')}</h1>
          <p className="text-sm text-slate-600">{t('share.notFoundDesc')}</p>
          <Link
            to="/login"
            className="inline-flex items-center justify-center px-4 py-2.5 rounded-xl bg-indigo-600 text-white text-sm font-semibold hover:bg-indigo-700"
          >
            {t('share.backToLogin')}
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      {/* Sticky Mobile-Friendly Header */}
      <header className="sticky top-0 z-20 bg-white/90 backdrop-blur-md border-b border-slate-200 px-4 py-3">
        <div className="max-w-6xl mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-indigo-600 text-white flex items-center justify-center shrink-0">
              <CalendarDays className="w-5 h-5" aria-hidden="true" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h1 className="text-sm sm:text-base font-black text-slate-900 truncate flex items-center gap-1.5">
                  <School className="w-4 h-4 text-indigo-600 shrink-0" aria-hidden="true" />
                  <span className="truncate">{data.schoolName}</span>
                </h1>
                <Badge variant="emerald" size="sm">
                  {t('share.publicBadge')}
                </Badge>
              </div>
              <p className="text-xs text-slate-500 truncate">
                {data.versionName}
                {data.academicYear ? ` • ${data.academicYear}` : ''}
                {data.termNo ? ` • Term ${data.termNo}` : ''}
              </p>
            </div>
          </div>

          <LanguageSwitcher compact />
        </div>
      </header>

      <main className="max-w-6xl mx-auto px-3 sm:px-6 py-5 space-y-5">
        {/* Filter controls */}
        <section className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs flex flex-col sm:flex-row sm:items-end justify-between gap-3">
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setFilterMode('class')}
              className={`flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-bold border transition-all cursor-pointer ${
                filterMode === 'class'
                  ? 'bg-indigo-50 border-indigo-200 text-indigo-700'
                  : 'bg-white border-slate-200 text-slate-600'
              }`}
            >
              <GraduationCap className="w-4 h-4" aria-hidden="true" />
              <span>{t('share.filterByClass')}</span>
            </button>
            <button
              type="button"
              onClick={() => setFilterMode('teacher')}
              className={`flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-bold border transition-all cursor-pointer ${
                filterMode === 'teacher'
                  ? 'bg-indigo-50 border-indigo-200 text-indigo-700'
                  : 'bg-white border-slate-200 text-slate-600'
              }`}
            >
              <Users className="w-4 h-4" aria-hidden="true" />
              <span>{t('share.filterByTeacher')}</span>
            </button>
          </div>

          <div className="w-full sm:w-64">
            <label
              htmlFor="public-filter-select"
              className="block text-xs font-semibold text-slate-600 mb-1"
            >
              {filterMode === 'teacher' ? t('timetable.selectTeacher') : t('timetable.selectClass')}
            </label>
            <select
              id="public-filter-select"
              value={effectiveSelection}
              onChange={(e) => setSelectedName(e.target.value)}
              className="w-full px-3 py-2.5 text-sm bg-white border border-slate-300 rounded-xl focus:outline-none focus:ring-2 focus:ring-indigo-200"
            >
              {filterChoices.map((name) => (
                <option key={name} value={name}>
                  {name}
                </option>
              ))}
            </select>
          </div>
        </section>

        {/* Mobile Day-by-Day Cards (< md) */}
        <section className="md:hidden space-y-3" aria-label="Mobile daily schedule">
          <div className="flex items-center gap-1 p-1 bg-slate-200/70 rounded-2xl overflow-x-auto">
            {days.map((d) => (
              <button
                key={d}
                type="button"
                onClick={() => setSelectedDay(d)}
                className={`flex-1 py-2 px-2.5 text-xs font-bold rounded-xl whitespace-nowrap cursor-pointer transition-all ${
                  selectedDay === d
                    ? 'bg-white text-indigo-700 shadow-xs'
                    : 'text-slate-600'
                }`}
              >
                {t(`common.daysShort.${d}`)}
              </button>
            ))}
          </div>

          <div className="space-y-2.5">
            {periods.map((p) => {
              const slot = (data.timeSlots || []).find(
                (s) => Number(s.dayOfWeek) === selectedDay && Number(s.periodNo) === p
              );
              if (!slot) return null;

              const slotEntries = filteredEntries.filter(
                (e) => Number(e.timeSlotId) === Number(slot.id)
              );
              const isTeaching = slot.slotType === 'TEACHING';

              return (
                <div
                  key={slot.id}
                  className={`rounded-2xl border p-3.5 ${
                    !isTeaching
                      ? 'bg-slate-100 border-slate-200 text-slate-500'
                      : slotEntries.length > 0
                      ? 'bg-white border-indigo-200 shadow-xs'
                      : 'bg-white border-slate-200'
                  }`}
                >
                  <div className="flex items-center justify-between text-xs pb-2 mb-2 border-b border-slate-100">
                    <span className="font-bold text-slate-800">
                      {t('common.period')} {slot.periodNo}
                    </span>
                    <span className="font-mono text-slate-400">
                      {String(slot.startTime || '').substring(0, 5)} -{' '}
                      {String(slot.endTime || '').substring(0, 5)}
                    </span>
                  </div>

                  {!isTeaching ? (
                    <div className="text-xs font-bold uppercase tracking-wider text-slate-500">
                      {slot.slotType}
                    </div>
                  ) : slotEntries.length === 0 ? (
                    <div className="text-xs italic text-slate-400">{t('common.freePeriod')}</div>
                  ) : (
                    <div className="space-y-2">
                      {slotEntries.map((entry) => (
                        <div
                          key={entry.id}
                          className="rounded-xl bg-indigo-50/70 border border-indigo-100 p-2.5 space-y-1 sinhala-tamil-safe"
                        >
                          <div className="flex items-start justify-between gap-2">
                            <div className="font-bold text-sm text-indigo-950">
                              {getLocalizedSubjectName(entry, i18n.language)}
                              {entry.subjectCode ? (
                                <span className="ml-1.5 text-[11px] font-mono text-indigo-600">
                                  ({entry.subjectCode})
                                </span>
                              ) : null}
                            </div>
                            {entry.isPinned && (
                              <Lock className="w-3.5 h-3.5 text-amber-600 shrink-0" aria-hidden="true" />
                            )}
                          </div>
                          <div className="text-xs text-slate-700 flex flex-wrap items-center gap-x-3 gap-y-0.5">
                            {filterMode !== 'teacher' && entry.teacherFullName && (
                              <span>{entry.teacherFullName}</span>
                            )}
                            {filterMode !== 'class' && entry.classNames?.length > 0 && (
                              <span className="font-semibold">{entry.classNames.join(', ')}</span>
                            )}
                            {entry.roomName && (
                              <Badge variant="emerald" size="sm">
                                {entry.roomName}
                              </Badge>
                            )}
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>

        {/* Desktop Matrix Grid (>= md) */}
        <section className="hidden md:block overflow-x-auto rounded-2xl border border-slate-200 bg-white shadow-xs p-4">
          <div style={{ minWidth: `${120 + periods.length * 140}px` }}>
            <div
              style={{
                gridTemplateColumns: `115px repeat(${Math.max(1, periods.length)}, minmax(135px, 1fr))`,
              }}
              className="grid gap-2 pb-3 mb-2 border-b border-slate-100 text-center"
            >
              <div className="font-bold text-xs uppercase text-slate-400 p-2">
                {t('common.day')}
              </div>
              {periods.map((p) => {
                const sample = (data.timeSlots || []).find((s) => Number(s.periodNo) === p);
                return (
                  <div key={p} className="p-2 rounded-xl bg-slate-50 font-bold text-xs text-slate-700">
                    <div>
                      {t('common.period')} {p}
                    </div>
                    {sample && (
                      <div className="text-[10px] font-normal text-slate-400">
                        {String(sample.startTime || '').substring(0, 5)} -{' '}
                        {String(sample.endTime || '').substring(0, 5)}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            <div className="space-y-2">
              {days.map((d) => (
                <div
                  key={d}
                  style={{
                    gridTemplateColumns: `115px repeat(${Math.max(1, periods.length)}, minmax(135px, 1fr))`,
                  }}
                  className="grid gap-2 items-stretch"
                >
                  <div className="flex items-center justify-center p-2 rounded-xl bg-slate-50 border border-slate-100 font-bold text-xs text-slate-800">
                    {t(`common.days.${d}`)}
                  </div>

                  {periods.map((p) => {
                    const slot = (data.timeSlots || []).find(
                      (s) => Number(s.dayOfWeek) === d && Number(s.periodNo) === p
                    );
                    if (!slot) {
                      return (
                        <div
                          key={`${d}-${p}`}
                          className="min-h-[84px] rounded-xl bg-slate-50/40 border border-slate-100"
                        />
                      );
                    }
                    if (slot.slotType !== 'TEACHING') {
                      return (
                        <div
                          key={slot.id}
                          className="min-h-[84px] rounded-xl bg-slate-100 border border-slate-200 flex items-center justify-center text-[11px] font-bold uppercase text-slate-500"
                        >
                          {slot.slotType}
                        </div>
                      );
                    }

                    const slotEntries = filteredEntries.filter(
                      (e) => Number(e.timeSlotId) === Number(slot.id)
                    );

                    return (
                      <div
                        key={slot.id}
                        className="min-h-[84px] rounded-xl border border-slate-200 bg-white p-1.5 flex flex-col gap-1.5"
                      >
                        {slotEntries.length === 0 ? (
                          <div className="flex-1 flex items-center justify-center text-xs text-slate-300 italic">
                            —
                          </div>
                        ) : (
                          slotEntries.map((entry) => (
                            <div
                              key={entry.id}
                              className="rounded-lg border border-indigo-200 bg-indigo-50/70 p-2 text-xs text-indigo-950 sinhala-tamil-safe"
                            >
                              <div className="font-bold">
                                {getLocalizedSubjectName(entry, i18n.language)}
                              </div>
                              <div className="text-[11px] text-slate-700 mt-0.5">
                                {filterMode !== 'teacher' ? entry.teacherFullName : entry.classNames?.join(', ')}
                              </div>
                              {entry.roomName && (
                                <div className="text-[10px] text-slate-500">{entry.roomName}</div>
                              )}
                            </div>
                          ))
                        )}
                      </div>
                    );
                  })}
                </div>
              ))}
            </div>
          </div>
        </section>
      </main>
    </div>
  );
};

export default PublicSharePage;
