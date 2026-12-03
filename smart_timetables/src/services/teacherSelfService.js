import apiClient from '../api/client';

export const teacherSelfService = {
  getMyToday: async (date, teacherId) => {
    const params = {};
    if (date) params.date = date;
    if (teacherId) params.teacherId = teacherId;
    const response = await apiClient.get('/me/today', { params });
    return response.data;
  },

  getMyWeek: async (weekStart, teacherId) => {
    const params = {};
    if (weekStart) params.weekStart = weekStart;
    if (teacherId) params.teacherId = teacherId;
    const response = await apiClient.get('/me/week', { params });
    return response.data;
  },
};

export default teacherSelfService;
