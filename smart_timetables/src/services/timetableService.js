import apiClient from '../api/client';

export function buildLessonLookup(lessons = []) {
  const map = new Map();
  for (const lesson of lessons) {
    if (lesson && lesson.id != null) {
      map.set(lesson.id, lesson);
    }
  }
  return map;
}

export function normalizeTimetableEntry(raw, lessonById = null) {
  if (!raw) return null;

  const lessonMeta =
    lessonById instanceof Map
      ? lessonById.get(raw.lessonId)
      : lessonById?.[raw.lessonId];

  const resolvedTimeSlotId = raw.timeSlot?.id ?? raw.timeSlotId ?? null;
  const resolvedRoomId = raw.room?.id ?? raw.roomId ?? null;
  const resolvedRoomName = raw.room?.name ?? raw.roomName ?? null;
  const resolvedClassNames = raw.classNames || [];
  const lessonGroupId = raw.lessonGroupId ?? lessonMeta?.lessonGroupId ?? null;
  const lessonGroupName = raw.lessonGroupName ?? lessonMeta?.lessonGroupName ?? null;

  return {
    ...raw,
    id: raw.id,
    versionId: raw.versionId,
    lessonId: raw.lessonId,
    timeSlotId: resolvedTimeSlotId,
    roomId: resolvedRoomId,
    isPinned: Boolean(raw.isPinned),
    lessonGroupId,
    lessonGroupName,
    blockSize: raw.blockSize ?? lessonMeta?.blockSize ?? 1,
    requiredRoomType: raw.requiredRoomType ?? lessonMeta?.requiredRoomType ?? null,
    timeSlot: raw.timeSlot ?? {
      id: resolvedTimeSlotId,
      dayOfWeek: raw.dayOfWeek,
      periodNo: raw.periodNo,
    },
    room:
      raw.room ??
      (resolvedRoomId != null
        ? {
            id: resolvedRoomId,
            name: resolvedRoomName || `Room #${resolvedRoomId}`,
          }
        : null),
    lesson: raw.lesson ?? {
      id: raw.lessonId,
      lessonGroupId,
      lessonGroupName,
      blockSize: raw.blockSize ?? lessonMeta?.blockSize ?? 1,
      requiredRoomType: raw.requiredRoomType ?? lessonMeta?.requiredRoomType ?? null,
      subject: {
        id: lessonMeta?.subjectId ?? null,
        code: raw.subjectCode,
        nameEn: raw.subjectNameEn,
        nameSi: raw.subjectNameSi ?? lessonMeta?.subjectNameSi ?? null,
        nameTa: raw.subjectNameTa ?? lessonMeta?.subjectNameTa ?? null,
      },
      teacher: {
        id: lessonMeta?.teacherId ?? null,
        fullName: raw.teacherFullName,
        shortCode: raw.teacherShortCode,
        callingName: raw.teacherFullName,
      },
      classGroups: resolvedClassNames.map((name, idx) => ({
        id: lessonMeta?.classGroupIds?.[idx] ?? idx + 1,
        name,
      })),
    },
  };
}

export function normalizeTimetableEntries(entries = [], lessonById = null) {
  return (Array.isArray(entries) ? entries : []).map((entry) =>
    normalizeTimetableEntry(entry, lessonById)
  );
}

export const timetableService = {
  // Versions
  getVersions: async (termId = null, params = {}) => {
    const queryParams = { sort: 'createdAt,desc', size: 100, ...params };
    if (termId) {
      queryParams.termId = termId;
    }
    const response = await apiClient.get('/timetable-versions', { params: queryParams });
    return response.data;
  },
  getVersionById: async (id) => {
    const response = await apiClient.get(`/timetable-versions/${id}`);
    return response.data;
  },
  createVersion: async (data) => {
    const response = await apiClient.post('/timetable-versions', data);
    return response.data;
  },
  publishVersion: async (id) => {
    const response = await apiClient.post(`/timetable-versions/${id}/publish`);
    return response.data;
  },
  archiveVersion: async (id) => {
    const response = await apiClient.post(`/timetable-versions/${id}/archive`);
    return response.data;
  },
  rollbackVersion: async (id) => {
    const response = await apiClient.post(`/timetable-versions/${id}/rollback`);
    return response.data;
  },

  // View Entries
  getAllEntries: async (versionId, lessonById = null) => {
    const response = await apiClient.get(`/timetable-versions/${versionId}/entries`);
    return normalizeTimetableEntries(response.data, lessonById);
  },
  getEntriesByClass: async (versionId, classGroupId, lessonById = null) => {
    const response = await apiClient.get(
      `/timetable-versions/${versionId}/entries/by-class/${classGroupId}`
    );
    return normalizeTimetableEntries(response.data, lessonById);
  },
  getEntriesByTeacher: async (versionId, teacherId, lessonById = null) => {
    const response = await apiClient.get(
      `/timetable-versions/${versionId}/entries/by-teacher/${teacherId}`
    );
    return normalizeTimetableEntries(response.data, lessonById);
  },
  getEntriesByRoom: async (versionId, roomId, lessonById = null) => {
    const response = await apiClient.get(
      `/timetable-versions/${versionId}/entries/by-room/${roomId}`
    );
    return normalizeTimetableEntries(response.data, lessonById);
  },

  // Clash Preview
  checkClashes: async (versionId, payload) => {
    const response = await apiClient.post(
      `/timetable-versions/${versionId}/entries/check-clash`,
      payload
    );
    return response.data;
  },

  // Entry CRUD & Move
  createEntry: async (versionId, data, lessonById = null) => {
    const response = await apiClient.post(
      `/timetable-versions/${versionId}/entries`,
      data
    );
    return normalizeTimetableEntry(response.data, lessonById);
  },
  updateEntry: async (versionId, entryId, data, lessonById = null) => {
    const response = await apiClient.put(
      `/timetable-versions/${versionId}/entries/${entryId}`,
      data
    );
    return normalizeTimetableEntry(response.data, lessonById);
  },
  deleteEntry: async (versionId, entryId) => {
    await apiClient.delete(`/timetable-versions/${versionId}/entries/${entryId}`);
  },
};

export default timetableService;
