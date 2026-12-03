import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useNavigate, useSearchParams, Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Select from '../../components/common/Select';
import Badge from '../../components/common/Badge';
import Spinner from '../../components/common/Spinner';
import EmptyState from '../../components/common/EmptyState';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import ClashAlertModal from '../../components/timetable/ClashAlertModal';
import MoveEntryModal from '../../components/timetable/MoveEntryModal';
import ExportTimetableModal from '../../components/timetable/ExportTimetableModal';
import ShareLinkModal from '../../components/timetable/ShareLinkModal';
import UnmetConstraintsPanel from '../../components/timetable/UnmetConstraintsPanel';
import ClassTimetableView from './ClassTimetableView';
import TeacherTimetableView from './TeacherTimetableView';
import RoomTimetableView from './RoomTimetableView';
import { useAuth } from '../../hooks/useAuth';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import { getLocalizedSubjectName } from '../../i18n';
import {
  CalendarDays,
  Users,
  GraduationCap,
  DoorOpen,
  Sparkles,
  Undo2,
  Redo2,
  Lock,
  CheckCircle,
  GitBranch,
  Printer,
  Share2,
} from 'lucide-react';
import timetableService, { buildLessonLookup } from '../../services/timetableService';
import timeSlotService from '../../services/timeSlotService';
import masterService from '../../services/masterService';
import lessonService from '../../services/lessonService';
import solverService from '../../services/solverService';
import substitutionService from '../../services/substitutionService';
import teacherSelfService from '../../services/teacherSelfService';

const getWeekdayNumber = (isoDate) => {
  if (!isoDate) return null;
  const [y, m, d] = isoDate.split('-').map(Number);
  const day = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  return day >= 1 && day <= 5 ? day : null;
};

const STATUS_BADGE = {
  PUBLISHED: 'emerald',
  DRAFT: 'indigo',
  ARCHIVED: 'slate',
};

export const TimetablePage = () => {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { isTeacher } = useAuth();
  const canEdit = !isTeacher();
  const toast = useToast();

  const [activeTab, setActiveTab] = useState('class');
  const [versions, setVersions] = useState([]);
  const [selectedVersionId, setSelectedVersionId] = useState('');
  const [selectedClassId, setSelectedClassId] = useState('');
  const [selectedTeacherId, setSelectedTeacherId] = useState('');
  const [selectedRoomId, setSelectedRoomId] = useState('');

  const [timeSlots, setTimeSlots] = useState([]);
  const [rooms, setRooms] = useState([]);
  const [lessonLookup, setLessonLookup] = useState(() => new Map());
  const [pinnedCount, setPinnedCount] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');

  // Modals
  const [clashModalOpen, setClashModalOpen] = useState(false);
  const [clashMessage, setClashMessage] = useState('');
  const [moveModalOpen, setMoveModalOpen] = useState(false);
  const [movingEntry, setMovingEntry] = useState(null);
  const [isMoving, setIsMoving] = useState(false);
  const [exportModalOpen, setExportModalOpen] = useState(false);
  const [shareModalOpen, setShareModalOpen] = useState(false);

  // Drag-and-drop live conflict state
  const [draggingEntry, setDraggingEntry] = useState(null);
  const [dragConflictsBySlotId, setDragConflictsBySlotId] = useState({});

  // Undo / Redo editing session stacks
  const [undoStack, setUndoStack] = useState([]);
  const [redoStack, setRedoStack] = useState([]);
  const [historyBusy, setHistoryBusy] = useState(false);

  // Re-solve & publish dialogs
  const [resolveConfirmOpen, setResolveConfirmOpen] = useState(false);
  const [resolving, setResolving] = useState(false);
  const [publishConfirmOpen, setPublishConfirmOpen] = useState(false);
  const [publishing, setPublishing] = useState(false);

  const [refreshKey, setRefreshKey] = useState(0);
  const [viewHorizon, setViewHorizon] = useState('week');
  const [overlayDate, setOverlayDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [substitutionByEntryId, setSubstitutionByEntryId] = useState({});
  const initialUrlVersionRef = useRef(searchParams.get('versionId'));

  useEffect(() => {
    if (viewHorizon !== 'day' || !overlayDate) return;
    let active = true;
    const req = canEdit
      ? substitutionService.listAbsences({ from: overlayDate, to: overlayDate })
      : teacherSelfService.getMyToday(overlayDate);

    req
      .then((res) => {
        if (!active) return;
        const map = {};
        if (canEdit) {
          const list = Array.isArray(res) ? res : [];
          for (const absence of list) {
            for (const item of absence.affectedEntries || []) {
              if (item.timetableEntryId) {
                map[item.timetableEntryId] = {
                  absence,
                  substitution: item.substitution || null,
                };
              }
            }
          }
        } else if (res?.slots) {
          for (const slot of res.slots) {
            if (
              slot.timetableEntryId &&
              (slot.entryType === 'SUBSTITUTION' || slot.teacherAbsentOnSlot)
            ) {
              map[slot.timetableEntryId] = {
                absence: slot.teacherAbsentOnSlot
                  ? { teacherFullName: res.teacherFullName }
                  : null,
                substitution:
                  slot.entryType === 'SUBSTITUTION'
                    ? {
                        outcome: 'ASSIGNED',
                        substituteTeacherName: res.teacherFullName,
                      }
                    : null,
              };
            }
          }
        }
        setSubstitutionByEntryId(map);
      })
      .catch(() => {
        if (active) setSubstitutionByEntryId({});
      });

    return () => {
      active = false;
    };
  }, [viewHorizon, overlayDate, canEdit, refreshKey]);

  const activeDayOfWeek = useMemo(() => {
    if (viewHorizon !== 'day') return null;
    return getWeekdayNumber(overlayDate) ?? 1;
  }, [viewHorizon, overlayDate]);

  const initialLoad = useCallback(
    async (withSpinner = true) => {
      if (withSpinner) {
        setLoading(true);
      }
      setLoadError('');
      try {
        const [vData, slotData, roomData, lessonData] = await Promise.all([
          timetableService.getVersions(),
          timeSlotService.getTimeSlots(),
          masterService.getRooms({ size: 100 }),
          lessonService.getLessons(null, { size: 250 }),
        ]);

        const versionList = Array.isArray(vData) ? vData : vData.content || [];
        versionList.sort((a, b) => new Date(b.createdAt || 0) - new Date(a.createdAt || 0));
        setVersions(versionList);

        const urlVersionId = initialUrlVersionRef.current;
        const matched =
          urlVersionId && versionList.find((v) => String(v.id) === String(urlVersionId));

        if (matched) {
          setSelectedVersionId(String(matched.id));
        } else if (versionList.length > 0) {
          const publishedFirst =
            versionList.find((v) => v.status === 'PUBLISHED') || versionList[0];
          setSelectedVersionId(String(publishedFirst.id));
        }

        setTimeSlots(slotData.content || []);
        setRooms(roomData.content || []);
        setLessonLookup(buildLessonLookup(lessonData?.content || []));

        if (isTeacher()) {
          setActiveTab('teacher');
        }
      } catch (err) {
        setLoadError(getErrorMessage(err, 'Failed to initialize timetable viewer'));
      } finally {
        setLoading(false);
      }
    },
    [isTeacher]
  );

  useEffect(() => {
    let cancelled = false;
    Promise.resolve().then(() => {
      if (!cancelled) {
        initialLoad(false);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [initialLoad]);

  useEffect(() => {
    if (!selectedVersionId) return undefined;
    let cancelled = false;
    timetableService
      .getAllEntries(Number(selectedVersionId), lessonLookup)
      .then((all) => {
        if (!cancelled) {
          setPinnedCount(all.filter((e) => e.isPinned).length);
        }
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [selectedVersionId, refreshKey, lessonLookup]);

  const handleVersionChange = (nextId) => {
    setSelectedVersionId(nextId);
    setUndoStack([]);
    setRedoStack([]);
    if (nextId) {
      setSearchParams({ versionId: nextId }, { replace: true });
    }
  };

  const handleDragStartEntry = useCallback(
    async (entry, overrideRoomId = null) => {
      if (!selectedVersionId || !canEdit) return;
      setDraggingEntry(entry);

      const teachingSlotIds = timeSlots
        .filter((s) => s.slotType === 'TEACHING')
        .map((s) => s.id);
      if (teachingSlotIds.length === 0) return;

      try {
        const results = await timetableService.checkClashes(Number(selectedVersionId), {
          lessonId: entry.lesson.id,
          roomId: overrideRoomId !== null ? overrideRoomId : entry.room?.id ?? null,
          excludeEntryId: entry.id,
          timeSlotIds: teachingSlotIds,
        });
        const map = {};
        for (const item of results || []) {
          map[item.timeSlotId] = item;
        }
        setDragConflictsBySlotId(map);
      } catch {
        // Fallback: drop validates via backend 409
      }
    },
    [selectedVersionId, canEdit, timeSlots]
  );

  const handleDragEndEntry = useCallback(() => {
    setDraggingEntry(null);
    setDragConflictsBySlotId({});
  }, []);

  const handleMoveEntry = async (entry, targetSlotId, targetRoomId = null) => {
    if (!selectedVersionId) return;
    handleDragEndEntry();
    setIsMoving(true);

    const beforePayload = {
      lessonId: entry.lesson.id,
      timeSlotId: entry.timeSlot?.id ?? entry.timeSlotId,
      roomId: entry.room?.id ?? entry.roomId ?? null,
      isPinned: Boolean(entry.isPinned),
    };

    const afterPayload = {
      lessonId: entry.lesson.id,
      timeSlotId: targetSlotId,
      roomId: targetRoomId !== null ? targetRoomId : entry.room?.id ?? null,
      isPinned: Boolean(entry.isPinned),
    };

    try {
      await timetableService.updateEntry(
        Number(selectedVersionId),
        entry.id,
        afterPayload,
        lessonLookup
      );
      setUndoStack((prev) => [
        ...prev,
        {
          kind: 'UPDATE',
          versionId: Number(selectedVersionId),
          entryId: entry.id,
          before: beforePayload,
          after: afterPayload,
          label: `Move ${entry.lesson?.subject?.code || 'lesson'}`,
        },
      ]);
      setRedoStack([]);
      toast.success(t('timetable.moveSuccess'));
      setMoveModalOpen(false);
      setRefreshKey((k) => k + 1);
    } catch (err) {
      if (err.response?.status === 409) {
        const errorMsg =
          err.response.data?.message ||
          'Clash detected: Double-booking in this time slot.';
        setClashMessage(errorMsg);
        setClashModalOpen(true);
      } else {
        toast.error(err.response?.data?.message || 'Failed to move lesson');
      }
      setRefreshKey((k) => k + 1);
    } finally {
      setIsMoving(false);
    }
  };

  const handleTogglePin = async (entry) => {
    if (!selectedVersionId || !canEdit) return;

    const beforePayload = {
      lessonId: entry.lesson.id,
      timeSlotId: entry.timeSlot?.id ?? entry.timeSlotId,
      roomId: entry.room?.id ?? entry.roomId ?? null,
      isPinned: Boolean(entry.isPinned),
    };
    const afterPayload = {
      ...beforePayload,
      isPinned: !beforePayload.isPinned,
    };

    try {
      await timetableService.updateEntry(
        Number(selectedVersionId),
        entry.id,
        afterPayload,
        lessonLookup
      );
      setUndoStack((prev) => [
        ...prev,
        {
          kind: 'UPDATE',
          versionId: Number(selectedVersionId),
          entryId: entry.id,
          before: beforePayload,
          after: afterPayload,
          label: `${afterPayload.isPinned ? 'Pin' : 'Unpin'} ${entry.lesson?.subject?.code || 'lesson'}`,
        },
      ]);
      setRedoStack([]);
      toast.success(
        afterPayload.isPinned ? t('timetable.pinLesson') : t('timetable.unpinLesson')
      );
      setRefreshKey((k) => k + 1);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to toggle pin state'));
    }
  };

  const handleDeleteEntry = async (entry) => {
    if (!selectedVersionId) return;
    const payload = {
      lessonId: entry.lesson.id,
      timeSlotId: entry.timeSlot?.id ?? entry.timeSlotId,
      roomId: entry.room?.id ?? entry.roomId ?? null,
      isPinned: Boolean(entry.isPinned),
    };
    try {
      await timetableService.deleteEntry(Number(selectedVersionId), entry.id);
      setUndoStack((prev) => [
        ...prev,
        {
          kind: 'DELETE',
          versionId: Number(selectedVersionId),
          entryId: entry.id,
          payload,
          label: `Remove ${entry.lesson?.subject?.code || 'lesson'}`,
        },
      ]);
      setRedoStack([]);
      toast.success(t('timetable.removeEntry'));
      setRefreshKey((k) => k + 1);
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to remove placement');
    }
  };

  const handleUndo = useCallback(async () => {
    if (historyBusy || undoStack.length === 0) return;
    const action = undoStack[undoStack.length - 1];
    setHistoryBusy(true);
    try {
      let updatedAction = action;
      if (action.kind === 'UPDATE') {
        await timetableService.updateEntry(
          action.versionId,
          action.entryId,
          action.before,
          lessonLookup
        );
      } else if (action.kind === 'DELETE') {
        const recreated = await timetableService.createEntry(
          action.versionId,
          action.payload,
          lessonLookup
        );
        updatedAction = { ...action, entryId: recreated.id };
      }
      setUndoStack((prev) => prev.slice(0, -1));
      setRedoStack((prev) => [...prev, updatedAction]);
      toast.info(`Undid: ${action.label}`);
      setRefreshKey((k) => k + 1);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Could not undo change'));
    } finally {
      setHistoryBusy(false);
    }
  }, [historyBusy, undoStack, lessonLookup, toast]);

  const handleRedo = useCallback(async () => {
    if (historyBusy || redoStack.length === 0) return;
    const action = redoStack[redoStack.length - 1];
    setHistoryBusy(true);
    try {
      if (action.kind === 'UPDATE') {
        await timetableService.updateEntry(
          action.versionId,
          action.entryId,
          action.after,
          lessonLookup
        );
      } else if (action.kind === 'DELETE') {
        await timetableService.deleteEntry(action.versionId, action.entryId);
      }
      setRedoStack((prev) => prev.slice(0, -1));
      setUndoStack((prev) => [...prev, action]);
      toast.info(`Redid: ${action.label}`);
      setRefreshKey((k) => k + 1);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Could not redo change'));
    } finally {
      setHistoryBusy(false);
    }
  }, [historyBusy, redoStack, lessonLookup, toast]);

  useEffect(() => {
    if (!canEdit) return undefined;
    const onKeyDown = (e) => {
      const tag = e.target?.tagName?.toLowerCase();
      if (tag === 'input' || tag === 'textarea' || tag === 'select' || clashModalOpen || moveModalOpen) {
        return;
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') {
        e.preventDefault();
        if (e.shiftKey) {
          handleRedo();
        } else {
          handleUndo();
        }
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') {
        e.preventDefault();
        handleRedo();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [canEdit, clashModalOpen, moveModalOpen, handleUndo, handleRedo]);

  const handleOpenMoveModal = (entry) => {
    setMovingEntry(entry);
    setMoveModalOpen(true);
  };

  const activeVersion = useMemo(
    () => versions.find((v) => String(v.id) === String(selectedVersionId)),
    [versions, selectedVersionId]
  );

  const handleResolveAroundPinned = async () => {
    if (!activeVersion) return;
    setResolving(true);
    try {
      const job = await solverService.submitJob(activeVersion.termId, 30);
      setResolveConfirmOpen(false);
      toast.success(`Re-solving Term #${activeVersion.termId}`);
      navigate(`/generate?termId=${activeVersion.termId}&jobId=${job.id}`);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to launch re-solve job'));
    } finally {
      setResolving(false);
    }
  };

  const handlePublishActiveVersion = async () => {
    if (!activeVersion) return;
    setPublishing(true);
    try {
      const updated = await timetableService.publishVersion(activeVersion.id);
      setVersions((prev) =>
        prev.map((v) => {
          if (v.id === updated.id) return updated;
          if (v.termId === updated.termId && v.status === 'PUBLISHED') {
            return { ...v, status: 'ARCHIVED' };
          }
          return v;
        })
      );
      setPublishConfirmOpen(false);
      toast.success(`Published "${updated.name}"`);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to publish timetable version'));
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title={t('timetable.title')}
        subtitle={t('timetable.subtitle')}
        className="no-print"
      >
        <div className="flex items-center gap-2.5 flex-wrap">
          {versions.length > 0 && (
            <div className="w-60">
              <Select
                id="viewer-version-select"
                aria-label="Select Timetable Version"
                value={selectedVersionId}
                onChange={(e) => handleVersionChange(e.target.value)}
                options={versions.map((v) => ({
                  value: String(v.id),
                  label: `${v.name || `Version #${v.id}`} (${v.status})`,
                }))}
              />
            </div>
          )}

          {activeVersion && (
            <>
              <Button
                variant="outline"
                size="sm"
                icon={Printer}
                onClick={() => setExportModalOpen(true)}
              >
                {t('timetable.printExport')}
              </Button>
              {canEdit && (
                <Button
                  variant="outline"
                  size="sm"
                  icon={Share2}
                  onClick={() => setShareModalOpen(true)}
                >
                  {t('timetable.shareLink')}
                </Button>
              )}
            </>
          )}

          {canEdit && (
            <>
              <Button
                variant="outline"
                size="sm"
                icon={Undo2}
                onClick={handleUndo}
                disabled={undoStack.length === 0 || historyBusy}
                title="Undo last edit (Ctrl+Z)"
              >
                {t('timetable.undo', { count: undoStack.length })}
              </Button>
              <Button
                variant="outline"
                size="sm"
                icon={Redo2}
                onClick={handleRedo}
                disabled={redoStack.length === 0 || historyBusy}
                title="Redo edit (Ctrl+Shift+Z)"
              >
                {t('timetable.redo', { count: redoStack.length })}
              </Button>
            </>
          )}

          {canEdit && activeVersion && (
            <Button
              variant="primary"
              size="sm"
              icon={Sparkles}
              onClick={() => setResolveConfirmOpen(true)}
            >
              {t('timetable.resolveAroundPinned')}
            </Button>
          )}
        </div>
      </PageHeader>

      {/* Print-only header visible in print layout */}
      {activeVersion && (
        <div className="hidden print-only-header pb-3 mb-4 border-b border-slate-300">
          <div className="flex items-center justify-between">
            <div>
              <h1 className="text-lg font-black text-slate-900">
                {t('app.schoolName')} — {activeVersion.name}
              </h1>
              <p className="text-xs text-slate-600">
                {t(`timetable.${activeTab}Tab`)} ({activeVersion.status})
              </p>
            </div>
            <div className="text-xs text-slate-500">
              {new Date().toLocaleDateString()}
            </div>
          </div>
        </div>
      )}

      {/* Active Version Summary Bar */}
      {activeVersion && (
        <div className="no-print flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 shadow-xs">
          <div className="flex flex-wrap items-center gap-2.5 text-xs">
            <span className="font-bold text-slate-900 text-sm">{activeVersion.name}</span>
            <Badge variant={STATUS_BADGE[activeVersion.status] || 'slate'} size="sm">
              {activeVersion.status}
            </Badge>
            {activeVersion.hardScore != null && (
              <span
                className={`font-mono font-semibold ${
                  activeVersion.hardScore < 0 ? 'text-rose-700' : 'text-emerald-700'
                }`}
              >
                {activeVersion.hardScore} hard / {activeVersion.softScore ?? 0} soft
              </span>
            )}
            <Badge variant={pinnedCount > 0 ? 'amber' : 'slate'} size="sm">
              <Lock className="w-3 h-3 mr-1" aria-hidden="true" />
              {t('timetable.pinnedCount', { count: pinnedCount })}
            </Badge>
          </div>

          <div className="flex items-center gap-2">
            {canEdit && activeVersion.status !== 'PUBLISHED' && (
              <Button
                variant="emerald"
                size="sm"
                icon={CheckCircle}
                onClick={() => setPublishConfirmOpen(true)}
              >
                {t('timetable.publish')}
              </Button>
            )}
            <Link to="/versions">
              <Button variant="ghost" size="sm" icon={GitBranch}>
                {t('timetable.allVersions')}
              </Button>
            </Link>
          </div>
        </div>
      )}

      {loadError && (
        <ErrorAlert
          title="Could not load timetable viewer"
          message={loadError}
          onRetry={() => initialLoad(true)}
        />
      )}

      {activeVersion && <UnmetConstraintsPanel version={activeVersion} />}

      {/* View Perspective Tabs */}
      <div className="no-print flex flex-wrap items-center justify-between gap-4 border-b border-slate-200">
        <div className="flex items-center gap-1 sm:gap-2">
          <button
            type="button"
            onClick={() => setActiveTab('class')}
            className={`flex items-center gap-2 px-4 py-3 text-sm font-bold border-b-2 transition-all cursor-pointer ${
              activeTab === 'class'
                ? 'border-indigo-600 text-indigo-600'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <GraduationCap className="w-4 h-4" />
            <span>{t('timetable.classTab')}</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('teacher')}
            className={`flex items-center gap-2 px-4 py-3 text-sm font-bold border-b-2 transition-all cursor-pointer ${
              activeTab === 'teacher'
                ? 'border-indigo-600 text-indigo-600'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <Users className="w-4 h-4" />
            <span>{t('timetable.teacherTab')}</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('room')}
            className={`flex items-center gap-2 px-4 py-3 text-sm font-bold border-b-2 transition-all cursor-pointer ${
              activeTab === 'room'
                ? 'border-indigo-600 text-indigo-600'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <DoorOpen className="w-4 h-4" />
            <span>{t('timetable.roomTab')}</span>
          </button>
        </div>

        {activeVersion && (
          <div className="flex flex-wrap items-center gap-3 pb-2">
            <div className="inline-flex items-center bg-slate-100 p-0.5 rounded-xl border border-slate-200 text-xs font-semibold">
              <button
                type="button"
                onClick={() => setViewHorizon('week')}
                className={`px-2.5 py-1 rounded-lg transition-colors cursor-pointer ${
                  viewHorizon === 'week'
                    ? 'bg-white text-indigo-700 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {t('substitutions.weekView')}
              </button>
              <button
                type="button"
                onClick={() => setViewHorizon('day')}
                className={`px-2.5 py-1 rounded-lg transition-colors cursor-pointer ${
                  viewHorizon === 'day'
                    ? 'bg-white text-indigo-700 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {t('substitutions.dayView')}
              </button>
            </div>

            {viewHorizon === 'day' && (
              <label className="inline-flex items-center gap-1.5 text-xs text-slate-600">
                <span className="font-medium">{t('substitutions.overlayDate')}:</span>
                <input
                  type="date"
                  value={overlayDate}
                  onChange={(e) => e.target.value && setOverlayDate(e.target.value)}
                  className="px-2 py-1 rounded-lg border border-slate-200 bg-white text-xs text-slate-800 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                />
              </label>
            )}

            <div className="text-xs text-slate-500 flex items-center gap-2">
              <span className="inline-block w-1.5 h-1.5 rounded-full bg-emerald-500" />
              <span>
                {draggingEntry
                  ? t('timetable.highlightingHint', {
                      subject: getLocalizedSubjectName(draggingEntry, i18n.language),
                    })
                  : canEdit
                  ? t('timetable.dragHint')
                  : t('timetable.readOnlyHint')}
              </span>
            </div>
          </div>
        )}
      </div>

      {loading ? (
        <div className="flex justify-center py-20">
          <Spinner size="lg" />
        </div>
      ) : versions.length === 0 ? (
        <EmptyState
          icon={CalendarDays}
          title={t('timetable.noVersionsTitle')}
          description={t('timetable.noVersionsDesc')}
          actionLabel={canEdit ? t('dashboard.generateBtn') : undefined}
          onAction={canEdit ? () => navigate('/generate') : undefined}
        />
      ) : (
        <div>
          {activeTab === 'class' && (
            <ClassTimetableView
              versionId={selectedVersionId}
              timeSlots={timeSlots}
              lessonLookup={lessonLookup}
              refreshKey={refreshKey}
              onMoveEntry={handleMoveEntry}
              onMoveClick={handleOpenMoveModal}
              onDeleteClick={handleDeleteEntry}
              onTogglePin={handleTogglePin}
              onDragStartEntry={handleDragStartEntry}
              onDragEndEntry={handleDragEndEntry}
              draggingEntry={draggingEntry}
              dragConflictsBySlotId={dragConflictsBySlotId}
              onSelectedClassChange={setSelectedClassId}
              viewDayOfWeek={activeDayOfWeek}
              substitutionByEntryId={substitutionByEntryId}
            />
          )}

          {activeTab === 'teacher' && (
            <TeacherTimetableView
              versionId={selectedVersionId}
              timeSlots={timeSlots}
              lessonLookup={lessonLookup}
              refreshKey={refreshKey}
              onMoveEntry={handleMoveEntry}
              onMoveClick={handleOpenMoveModal}
              onDeleteClick={handleDeleteEntry}
              onTogglePin={handleTogglePin}
              onDragStartEntry={handleDragStartEntry}
              onDragEndEntry={handleDragEndEntry}
              draggingEntry={draggingEntry}
              dragConflictsBySlotId={dragConflictsBySlotId}
              onSelectedTeacherChange={setSelectedTeacherId}
              viewDayOfWeek={activeDayOfWeek}
              substitutionByEntryId={substitutionByEntryId}
            />
          )}

          {activeTab === 'room' && (
            <RoomTimetableView
              versionId={selectedVersionId}
              timeSlots={timeSlots}
              rooms={rooms}
              lessonLookup={lessonLookup}
              refreshKey={refreshKey}
              onMoveEntry={handleMoveEntry}
              onMoveClick={handleOpenMoveModal}
              onDeleteClick={handleDeleteEntry}
              onTogglePin={handleTogglePin}
              onDragStartEntry={handleDragStartEntry}
              onDragEndEntry={handleDragEndEntry}
              draggingEntry={draggingEntry}
              dragConflictsBySlotId={dragConflictsBySlotId}
              onSelectedRoomChange={setSelectedRoomId}
              viewDayOfWeek={activeDayOfWeek}
              substitutionByEntryId={substitutionByEntryId}
            />
          )}
        </div>
      )}

      <ClashAlertModal
        isOpen={clashModalOpen}
        onClose={() => setClashModalOpen(false)}
        clashMessage={clashMessage}
      />

      <MoveEntryModal
        key={movingEntry?.id || 'none'}
        isOpen={moveModalOpen}
        onClose={() => setMoveModalOpen(false)}
        entry={movingEntry}
        timeSlots={timeSlots}
        rooms={rooms}
        onConfirmMove={(entry, targetSlotId, targetRoomId) =>
          handleMoveEntry(entry, targetSlotId, targetRoomId)
        }
        isLoading={isMoving}
      />

      <ExportTimetableModal
        key={`${activeTab}-${selectedClassId}-${selectedTeacherId}-${selectedRoomId}-${i18n.language}-${exportModalOpen}`}
        isOpen={exportModalOpen}
        onClose={() => setExportModalOpen(false)}
        versionId={selectedVersionId}
        activeTab={activeTab}
        selectedClassId={selectedClassId}
        selectedTeacherId={selectedTeacherId}
        selectedRoomId={selectedRoomId}
      />

      <ShareLinkModal
        isOpen={shareModalOpen}
        onClose={() => setShareModalOpen(false)}
        version={activeVersion}
      />

      <ConfirmDialog
        isOpen={resolveConfirmOpen}
        onClose={() => setResolveConfirmOpen(false)}
        onConfirm={handleResolveAroundPinned}
        title={t('timetable.resolveConfirmTitle')}
        message={t('timetable.resolveConfirmMsg', { count: pinnedCount })}
        confirmText={t('timetable.resolveConfirmBtn')}
        confirmVariant="primary"
        isLoading={resolving}
      />

      <ConfirmDialog
        isOpen={publishConfirmOpen}
        onClose={() => setPublishConfirmOpen(false)}
        onConfirm={handlePublishActiveVersion}
        title={t('timetable.publishConfirmTitle')}
        message={t('timetable.publishConfirmMsg', { name: activeVersion?.name })}
        confirmText={t('timetable.publish')}
        confirmVariant="emerald"
        isLoading={publishing}
      />
    </div>
  );
};

export default TimetablePage;
