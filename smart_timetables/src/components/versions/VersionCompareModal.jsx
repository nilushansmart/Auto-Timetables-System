import { useEffect, useState, useMemo } from 'react';
import { ArrowRight, GitCompare, PlusCircle, MinusCircle, CheckCircle2 } from 'lucide-react';
import Modal from '../common/Modal';
import Badge from '../common/Badge';
import Spinner from '../common/Spinner';
import ErrorAlert from '../feedback/ErrorAlert';
import timetableService from '../../services/timetableService';
import { getErrorMessage } from '../../api/client';

const DAY_NAMES = {
  1: 'Mon',
  2: 'Tue',
  3: 'Wed',
  4: 'Thu',
  5: 'Fri',
  6: 'Sat',
  7: 'Sun',
};

function formatSlot(entry) {
  if (!entry) return '—';
  const day = DAY_NAMES[entry.dayOfWeek] || `D${entry.dayOfWeek ?? '?'}`;
  const period = entry.periodNo != null ? `P${entry.periodNo}` : 'P?';
  const room = entry.room?.name || entry.roomName;
  return room ? `${day} ${period} (${room})` : `${day} ${period}`;
}

function diffVersionEntries(entriesA = [], entriesB = []) {
  const byLessonA = new Map();
  const byLessonB = new Map();

  const sortEntries = (list) =>
    [...list].sort(
      (x, y) =>
        (x.dayOfWeek || 0) - (y.dayOfWeek || 0) ||
        (x.periodNo || 0) - (y.periodNo || 0) ||
        (x.roomId || 0) - (y.roomId || 0)
    );

  for (const e of sortEntries(entriesA)) {
    if (!byLessonA.has(e.lessonId)) byLessonA.set(e.lessonId, []);
    byLessonA.get(e.lessonId).push(e);
  }
  for (const e of sortEntries(entriesB)) {
    if (!byLessonB.has(e.lessonId)) byLessonB.set(e.lessonId, []);
    byLessonB.get(e.lessonId).push(e);
  }

  const allLessonIds = new Set([...byLessonA.keys(), ...byLessonB.keys()]);
  const diffs = [];
  let unchangedCount = 0;

  for (const lessonId of allLessonIds) {
    const listA = [...(byLessonA.get(lessonId) || [])];
    const listB = [...(byLessonB.get(lessonId) || [])];

    // First pass: remove exact slot+room matches as unchanged
    const remA = [];
    const matchedB = new Set();
    for (const a of listA) {
      const idxB = listB.findIndex(
        (b, idx) =>
          !matchedB.has(idx) &&
          b.timeSlotId === a.timeSlotId &&
          (b.roomId ?? null) === (a.roomId ?? null)
      );
      if (idxB !== -1) {
        matchedB.add(idxB);
        unchangedCount += 1;
      } else {
        remA.push(a);
      }
    }
    const remB = listB.filter((_, idx) => !matchedB.has(idx));

    const pairCount = Math.max(remA.length, remB.length);
    for (let i = 0; i < pairCount; i++) {
      const a = remA[i] || null;
      const b = remB[i] || null;
      const sample = b || a;
      const changeType = a && b ? 'MOVED' : b ? 'ADDED' : 'REMOVED';
      diffs.push({
        key: `${lessonId}-${i}-${changeType}`,
        lessonId,
        changeType,
        subject:
          sample?.lesson?.subject?.code ||
          sample?.subjectCode ||
          sample?.subjectNameEn ||
          `Lesson #${lessonId}`,
        subjectName: sample?.subjectNameEn || '',
        teacher: sample?.teacherFullName || sample?.lesson?.teacher?.fullName || '—',
        classes: sample?.classNames?.join(', ') || '—',
        fromText: formatSlot(a),
        toText: formatSlot(b),
        fromPinned: Boolean(a?.isPinned),
        toPinned: Boolean(b?.isPinned),
      });
    }
  }

  diffs.sort((x, y) => x.subject.localeCompare(y.subject) || x.classes.localeCompare(y.classes));
  return { diffs, unchangedCount };
}

export const VersionCompareModal = ({ isOpen, onClose, versionA, versionB }) => {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [entriesA, setEntriesA] = useState([]);
  const [entriesB, setEntriesB] = useState([]);

  useEffect(() => {
    if (!isOpen || !versionA || !versionB) return;

    const loadEntries = async () => {
      setLoading(true);
      setError('');
      try {
        const [aList, bList] = await Promise.all([
          timetableService.getAllEntries(versionA.id),
          timetableService.getAllEntries(versionB.id),
        ]);
        setEntriesA(aList);
        setEntriesB(bList);
      } catch (err) {
        setError(getErrorMessage(err, 'Failed to load entries for comparison'));
      } finally {
        setLoading(false);
      }
    };

    loadEntries();
  }, [isOpen, versionA, versionB]);

  const { diffs, unchangedCount } = useMemo(
    () => diffVersionEntries(entriesA, entriesB),
    [entriesA, entriesB]
  );

  const movedCount = diffs.filter((d) => d.changeType === 'MOVED').length;
  const addedCount = diffs.filter((d) => d.changeType === 'ADDED').length;
  const removedCount = diffs.filter((d) => d.changeType === 'REMOVED').length;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Compare Timetable Versions"
      description={
        versionA && versionB
          ? `${versionA.name} (#${versionA.id}) vs ${versionB.name} (#${versionB.id})`
          : ''
      }
      maxWidth="max-w-4xl"
    >
      {loading ? (
        <div className="flex flex-col items-center justify-center py-12 gap-3 text-sm text-slate-500">
          <Spinner size="lg" />
          <span>Comparing placements across both versions...</span>
        </div>
      ) : error ? (
        <ErrorAlert title="Comparison Failed" message={error} />
      ) : (
        <div className="space-y-4">
          {/* Header comparison summary */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <div className="rounded-xl border border-indigo-200 bg-indigo-50/70 p-3">
              <div className="text-[11px] font-bold uppercase text-indigo-700">Moved</div>
              <div className="text-xl font-black text-indigo-950">{movedCount}</div>
            </div>
            <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-3">
              <div className="text-[11px] font-bold uppercase text-emerald-700">Unchanged</div>
              <div className="text-xl font-black text-emerald-950">{unchangedCount}</div>
            </div>
            <div className="rounded-xl border border-sky-200 bg-sky-50/70 p-3">
              <div className="text-[11px] font-bold uppercase text-sky-700">Added</div>
              <div className="text-xl font-black text-sky-950">{addedCount}</div>
            </div>
            <div className="rounded-xl border border-rose-200 bg-rose-50/70 p-3">
              <div className="text-[11px] font-bold uppercase text-rose-700">Removed</div>
              <div className="text-xl font-black text-rose-950">{removedCount}</div>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 px-4 py-2.5 text-xs text-slate-700">
            <div>
              <span className="font-bold">Baseline:</span> {versionA?.name} (
              {versionA?.hardScore ?? '—'} hard / {versionA?.softScore ?? '—'} soft)
            </div>
            <ArrowRight className="w-4 h-4 text-slate-400" aria-hidden="true" />
            <div>
              <span className="font-bold">Target:</span> {versionB?.name} (
              {versionB?.hardScore ?? '—'} hard / {versionB?.softScore ?? '—'} soft)
            </div>
          </div>

          {diffs.length === 0 ? (
            <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-6 text-center text-sm text-emerald-900 flex flex-col items-center gap-2">
              <CheckCircle2 className="w-6 h-6 text-emerald-600" aria-hidden="true" />
              <span className="font-semibold">
                These two versions have identical lesson slots and room assignments ({unchangedCount}{' '}
                entries).
              </span>
            </div>
          ) : (
            <div tabIndex={0} role="region" aria-label="Version differences table" className="overflow-x-auto rounded-xl border border-slate-200">
              <table className="w-full text-left border-collapse">
                <caption className="sr-only">Lesson placement differences between versions</caption>
                <thead>
                  <tr className="bg-slate-50 border-b border-slate-200 text-xs font-semibold text-slate-500 uppercase">
                    <th scope="col" className="px-3.5 py-2.5">Change</th>
                    <th scope="col" className="px-3.5 py-2.5">Subject</th>
                    <th scope="col" className="px-3.5 py-2.5">Classes</th>
                    <th scope="col" className="px-3.5 py-2.5">Teacher</th>
                    <th scope="col" className="px-3.5 py-2.5">{versionA?.name || 'Version A'}</th>
                    <th scope="col" className="px-3.5 py-2.5">{versionB?.name || 'Version B'}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-xs">
                  {diffs.map((d) => (
                    <tr key={d.key} className="hover:bg-slate-50/70">
                      <td className="px-3.5 py-2.5">
                        {d.changeType === 'MOVED' && (
                          <Badge variant="indigo" size="sm">
                            <GitCompare className="w-3 h-3 mr-1" aria-hidden="true" />
                            Moved
                          </Badge>
                        )}
                        {d.changeType === 'ADDED' && (
                          <Badge variant="emerald" size="sm">
                            <PlusCircle className="w-3 h-3 mr-1" aria-hidden="true" />
                            Added
                          </Badge>
                        )}
                        {d.changeType === 'REMOVED' && (
                          <Badge variant="rose" size="sm">
                            <MinusCircle className="w-3 h-3 mr-1" aria-hidden="true" />
                            Removed
                          </Badge>
                        )}
                      </td>
                      <th scope="row" className="px-3.5 py-2.5 font-bold text-slate-900">
                        {d.subject}
                      </th>
                      <td className="px-3.5 py-2.5 text-slate-700">{d.classes}</td>
                      <td className="px-3.5 py-2.5 text-slate-600">{d.teacher}</td>
                      <td className="px-3.5 py-2.5 font-mono text-slate-600">{d.fromText}</td>
                      <td className="px-3.5 py-2.5 font-mono font-semibold text-indigo-800">
                        {d.toText}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </Modal>
  );
};

export default VersionCompareModal;
