import apiClient from '../api/client';

export const substitutionService = {
  recordAbsence: async (payload) => {
    const response = await apiClient.post('/absences', payload);
    return response.data;
  },

  recordMultipleAbsences: async (teacherIds, sharedPayload) => {
    const results = await Promise.all(
      teacherIds.map((teacherId) =>
        apiClient.post('/absences', { ...sharedPayload, teacherId }).then((r) => r.data)
      )
    );
    return results.flat();
  },

  listAbsences: async (params = {}) => {
    const response = await apiClient.get('/absences', { params });
    return response.data;
  },

  getAbsence: async (absenceId) => {
    const response = await apiClient.get(`/absences/${absenceId}`);
    return response.data;
  },

  updateAbsence: async (absenceId, payload) => {
    const response = await apiClient.put(`/absences/${absenceId}`, payload);
    return response.data;
  },

  deleteAbsence: async (absenceId) => {
    await apiClient.delete(`/absences/${absenceId}`);
  },

  getSuggestionsForAbsence: async (absenceId) => {
    const response = await apiClient.get(`/absences/${absenceId}/suggestions`);
    return response.data;
  },

  getSuggestionsForEntry: async (absenceId, entryId) => {
    const response = await apiClient.get(`/absences/${absenceId}/entries/${entryId}/suggestions`);
    return response.data;
  },

  assignSubstitution: async (absenceId, entryId, payload) => {
    const response = await apiClient.put(
      `/absences/${absenceId}/entries/${entryId}/substitution`,
      payload
    );
    return response.data;
  },

  removeSubstitution: async (absenceId, entryId) => {
    await apiClient.delete(`/absences/${absenceId}/entries/${entryId}/substitution`);
  },

  getMonthlyReport: async (year, month) => {
    const response = await apiClient.get('/substitutions/reports/monthly', {
      params: { year, month },
    });
    return response.data;
  },

  getFairnessReport: async (from, to) => {
    const response = await apiClient.get('/substitutions/reports/fairness', {
      params: { from, to },
    });
    return response.data;
  },

  getAbsenceFrequencyReport: async (from, to) => {
    const response = await apiClient.get('/substitutions/reports/absences', {
      params: { from, to },
    });
    return response.data;
  },
};

export default substitutionService;
