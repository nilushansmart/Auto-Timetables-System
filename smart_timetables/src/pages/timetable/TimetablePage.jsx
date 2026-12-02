import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useNavigate, useSearchParams, Link } from 'react-router-dom';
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
import UnmetConstraintsPanel from '../../components/timetable/UnmetConstraintsPanel';
import ClassTimetableView from './ClassTimetableView';
import TeacherTimetableView from './TeacherTimetableView';
import RoomTimetableView from './RoomTimetableView';
import { useAuth } from '../../hooks/useAuth';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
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
} from 'lucide-react';
import timetableService, { buildLessonLookup } from '../../services/timetableService';
import timeSlotService from '../../services/timeSlotService';
import masterService from '../../services/masterService';
import lessonService from '../../services/lessonService';
import solverService from '../../services/solverService';

const STATUS_BADGE = {
  PUBLISHED: 'emerald',
  DRAFT: 'indigo',
  ARCHIVED: 'slate',
};

export const TimetablePage = () => {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { isTeacher } = useAuth();
  const canEdit = !isTeacher();
  const toast = useToast();

  const [activeTab, setActiveTab] = useState('class');
  const [versions, setVersions] = useState([]);
  const [selectedVersionId, setSelectedVersionId] = useState('');
  const [timeSlots, setTimeSlots] = useState([]);
  const [rooms, setRooms] = useState([]);
  const [lessonLookup, setLessonLookup] = useState(() => new Map());
  const [pinnedCount, setPinnedCount] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');

  // Clash & Move modals
  const [clashModalOpen, setClashModalOpen] = useState(false);
  const [clashMessage, setClashMessage] = useState('');
  const [moveModalOpen, setMoveModalOpen] = useState(false);
  const [movingEntry, setMovingEntry] = useState(null);
  const [isMoving, setIsMoving] = useState(false);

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

  // Entries refresh trigger
  const [refreshKey, setRefreshKey] = useState(0);

  const initialUrlVersionRef = useRef(searchParams.get('versionId'));

  const initialLoad = useCallback(async (withSpinner = true) => {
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
        const publishedFirst = versionList.find((v) => v.status === 'PUBLISHED') || versionList[0];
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
  }, [isTeacher]);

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

  // Track pinned count across active version entries
  useEffect(() => {
    if (!selectedVersionId) {
      return;
    }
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

  // Start drag -> fetch live backend clash highlights for all TEACHING slots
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
          roomId: overrideRoomId !== null ? overrideRoomId : (entry.room?.id ?? null),
          excludeEntryId: entry.id,
          timeSlotIds: teachingSlotIds,
        });
        const map = {};
        for (const item of results || []) {
          map[item.timeSlotId] = item;
        }
        setDragConflictsBySlotId(map);
      } catch {
        // Silent fallback: drop still validates via backend 409
      }
    },
    [selectedVersionId, canEdit, timeSlots]
  );

  const handleDragEndEntry = useCallback(() => {
    setDraggingEntry(null);
    setDragConflictsBySlotId({});
  }, []);

  // Move handler used by Drag-and-Drop and MoveEntryModal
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
      roomId: targetRoomId !== null ? targetRoomId : (entry.room?.id ?? null),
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
      toast.success('Lesson moved successfully');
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

  // Pin / Unpin toggle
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
      toast.success(afterPayload.isPinned ? 'Lesson pinned in place' : 'Lesson unpinned');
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
      toast.success('Lesson placement removed');
      setRefreshKey((k) => k + 1);
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to remove placement');
    }
  };

  // Undo & Redo handlers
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
      toast.error(getErrorMessage(err, 'Could not undo change (slot may now conflict)'));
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

  // Keyboard shortcuts Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y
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
      toast.success(`Re-solving Term #${activeVersion.termId} around ${pinnedCount} pinned entries`);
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
        title="Interactive Timetable Viewer"
        subtitle="Review weekly schedules by Class, Teacher, or Room, pin lessons, and inspect drag-and-drop conflict highlights."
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
                Undo ({undoStack.length})
              </Button>
              <Button
                variant="outline"
                size="sm"
                icon={Redo2}
                onClick={handleRedo}
                disabled={redoStack.length === 0 || historyBusy}
                title="Redo edit (Ctrl+Shift+Z)"
              >
                Redo ({redoStack.length})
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
              Re-solve around pinned lessons
            </Button>
          )}
        </div>
      </PageHeader>

      {/* Active Version Summary Bar */}
      {activeVersion && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 shadow-xs">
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
              {pinnedCount} pinned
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
                Publish
              </Button>
            )}
            <Link to="/versions">
              <Button variant="ghost" size="sm" icon={GitBranch}>
                All Versions
              </Button>
            </Link>
          </div>
        </div>
      )}

      {loadError && (
        <ErrorAlert
          title="Could not load timetable viewer"
          message={loadError}
          onRetry={initialLoad}
        />
      )}

      {/* Unmet hard constraint report when hardScore < 0 */}
      {activeVersion && <UnmetConstraintsPanel version={activeVersion} />}

      {/* View Perspective Tabs */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200">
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
            <span>Class Timetable</span>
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
            <span>Teacher Schedule</span>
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
            <span>Room Utilization</span>
          </button>
        </div>

        {activeVersion && (
          <div className="text-xs text-slate-500 pb-2 flex items-center gap-2">
            <span className="inline-block w-1.5 h-1.5 rounded-full bg-emerald-500" />
            <span>
              {draggingEntry
                ? `Highlighting valid (green) and clashing (red) slots for ${draggingEntry.lesson?.subject?.code}`
                : canEdit
                ? 'Drag cards to see live conflict checks, or lock lessons to pin them'
                : 'Read-only schedule view'}
            </span>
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
          title="No Timetable Versions Created"
          description="Generate a timetable automatically or create a draft version for a school term."
          actionLabel={canEdit ? 'Generate Timetable' : undefined}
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
            />
          )}
        </div>
      )}

      {/* Conflict Modal on 409 */}
      <ClashAlertModal
        isOpen={clashModalOpen}
        onClose={() => setClashModalOpen(false)}
        clashMessage={clashMessage}
      />

      {/* Alternative Accessible / Mobile Move Modal */}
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

      <ConfirmDialog
        isOpen={resolveConfirmOpen}
        onClose={() => setResolveConfirmOpen(false)}
        onConfirm={handleResolveAroundPinned}
        title="Re-solve Around Pinned Lessons?"
        message={`This starts a new asynchronous solver job for this term (30s limit) while keeping all ${pinnedCount} pinned entries locked in their current slots and rooms.`}
        confirmText="Start Re-solve"
        confirmVariant="primary"
        isLoading={resolving}
      />

      <ConfirmDialog
        isOpen={publishConfirmOpen}
        onClose={() => setPublishConfirmOpen(false)}
        onConfirm={handlePublishActiveVersion}
        title="Publish Timetable Version?"
        message={`Publishing "${activeVersion?.name}" sets it as the official timetable for this term and archives any previously published version for the same term.`}
        confirmText="Publish"
        confirmVariant="emerald"
        isLoading={publishing}
      />
    </div>
  );
};

export default TimetablePage;
