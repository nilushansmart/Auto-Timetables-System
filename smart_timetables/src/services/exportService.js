import axios from 'axios';
import apiClient from '../api/client';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1';

function triggerBlobDownload(blobData, fallbackFilename, headers = {}) {
  const disposition = headers['content-disposition'] || headers['Content-Disposition'] || '';
  const match = disposition.match(/filename\*?=(?:UTF-8'')?"?([^";\n]+)"?/i);
  const filename = match?.[1] ? decodeURIComponent(match[1]) : fallbackFilename;

  const blob = new Blob([blobData]);
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', filename);
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
  return filename;
}

export const exportService = {
  downloadTimetable: async ({ versionId, scope, targetId, format, lang = 'en' }) => {
    const ext = format === 'xlsx' ? 'xlsx' : 'pdf';
    let path;
    let fallbackName;

    switch (scope) {
      case 'currentClass':
        path = `/export/timetables/${versionId}/classes/${targetId}.${ext}`;
        fallbackName = `class-${targetId}-${lang}.${ext}`;
        break;
      case 'allClasses':
        path = `/export/timetables/${versionId}/classes.${ext}`;
        fallbackName = `classes-all-${lang}.${ext}`;
        break;
      case 'currentTeacher':
        path = `/export/timetables/${versionId}/teachers/${targetId}.${ext}`;
        fallbackName = `teacher-${targetId}-${lang}.${ext}`;
        break;
      case 'allTeachers':
        path = `/export/timetables/${versionId}/teachers.${ext}`;
        fallbackName = `teachers-all-${lang}.${ext}`;
        break;
      case 'currentRoom':
        path = `/export/timetables/${versionId}/rooms/${targetId}.${ext}`;
        fallbackName = `room-${targetId}-${lang}.${ext}`;
        break;
      case 'allRooms':
        path = `/export/timetables/${versionId}/rooms.${ext}`;
        fallbackName = `rooms-all-${lang}.${ext}`;
        break;
      case 'master':
      default:
        path = `/export/timetables/${versionId}/master.${ext}`;
        fallbackName = `master-timetable-${lang}.${ext}`;
        break;
    }

    const response = await apiClient.get(path, {
      params: { lang },
      responseType: 'blob',
      timeout: 60000,
    });
    return triggerBlobDownload(response.data, fallbackName, response.headers);
  },

  downloadExcelTemplate: async () => {
    const response = await apiClient.get('/excel/template', {
      responseType: 'blob',
      timeout: 30000,
    });
    return triggerBlobDownload(response.data, 'timetable-master-template.xlsx', response.headers);
  },

  exportMasterExcel: async () => {
    const response = await apiClient.get('/excel/export', {
      responseType: 'blob',
      timeout: 30000,
    });
    return triggerBlobDownload(response.data, 'school-master-data.xlsx', response.headers);
  },

  importMasterExcel: async (file) => {
    const formData = new FormData();
    formData.append('file', file);
    try {
      const response = await apiClient.post('/excel/import', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        timeout: 60000,
      });
      return response.data;
    } catch (err) {
      if (err.response?.status === 422 && err.response?.data) {
        return err.response.data;
      }
      throw err;
    }
  },

  // Share link endpoints
  createOrGetShareLink: async (versionId) => {
    const response = await apiClient.post(`/timetable-versions/${versionId}/share`);
    return response.data;
  },

  getActiveShareLink: async (versionId) => {
    const response = await apiClient.get(`/timetable-versions/${versionId}/share`);
    return response.status === 204 ? null : response.data;
  },

  revokeShareLink: async (versionId) => {
    await apiClient.delete(`/timetable-versions/${versionId}/share`);
  },

  getPublicTimetable: async (token) => {
    const response = await axios.get(`${API_BASE_URL}/public/timetables/${encodeURIComponent(token)}`, {
      timeout: 15000,
    });
    return response.data;
  },
};

export default exportService;
