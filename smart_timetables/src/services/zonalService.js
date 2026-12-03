import apiClient from '../api/client';

const cleanParams = (filters = {}) => {
  const params = {};
  for (const key of ['zone', 'district', 'province', 'schoolType', 'timetableStatus']) {
    if (filters[key]) params[key] = filters[key];
  }
  return params;
};

export const downloadSchoolsCsvFromRows = (rows = [], filename = 'zonal-school-aggregates.csv') => {
  const headers = [
    'schoolId',
    'censusNo',
    'schoolName',
    'schoolType',
    'province',
    'zone',
    'district',
    'active',
    'teacherCount',
    'classCount',
    'timetableStatus',
    'averageTeacherLoad',
    'maxTeacherLoad',
    'teachersWithNoLessonsCount',
    'subjectCoverageGapCount',
    'substitutionCount',
    'lastActivityAt',
  ];

  const escapeCsv = (val) => {
    if (val === null || val === undefined) return '';
    const str = String(val);
    if (str.includes(',') || str.includes('"') || str.includes('\n')) {
      return `"${str.replace(/"/g, '""')}"`;
    }
    return str;
  };

  const lines = [
    headers.join(','),
    ...rows.map((row) => headers.map((h) => escapeCsv(row[h])).join(',')),
  ];

  const blob = new Blob([`\uFEFF${lines.join('\n')}`], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
};

export const zonalService = {
  getDashboard: async () => {
    const response = await apiClient.get('/zonal/dashboard');
    return response.data;
  },

  getSchools: async (filters = {}) => {
    const response = await apiClient.get('/zonal/schools', {
      params: cleanParams(filters),
    });
    return response.data;
  },

  getSchoolDetail: async (schoolId) => {
    const response = await apiClient.get(`/zonal/schools/${schoolId}`);
    return response.data;
  },

  compareSchools: async (groupBy = 'zone', filters = {}) => {
    const response = await apiClient.get('/zonal/compare', {
      params: { groupBy, ...cleanParams(filters) },
    });
    return response.data;
  },

  exportCsv: async (filters = {}, filename = 'zonal-school-aggregates.csv') => {
    const params = cleanParams({
      zone: filters.zone,
      district: filters.district,
      province: filters.province,
      schoolType: filters.schoolType,
    });
    const response = await apiClient.get('/zonal/export.csv', {
      params,
      responseType: 'blob',
    });
    const blob = new Blob([response.data], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  },
};

export default zonalService;
