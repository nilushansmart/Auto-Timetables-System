import apiClient from '../api/client';

export const platformService = {
  listSchools: async (params = {}) => {
    const response = await apiClient.get('/platform/schools', { params });
    return response.data;
  },

  getSchool: async (schoolId) => {
    const response = await apiClient.get(`/platform/schools/${schoolId}`);
    return response.data;
  },

  listSchoolUsers: async (schoolId) => {
    const response = await apiClient.get(`/platform/schools/${schoolId}/users`);
    return response.data;
  },

  createSchool: async (payload) => {
    const response = await apiClient.post('/platform/schools', payload);
    return response.data;
  },

  updateSchool: async (schoolId, payload) => {
    const response = await apiClient.put(`/platform/schools/${schoolId}`, payload);
    return response.data;
  },

  activateSchool: async (schoolId) => {
    const response = await apiClient.post(`/platform/schools/${schoolId}/activate`);
    return response.data;
  },

  deactivateSchool: async (schoolId) => {
    const response = await apiClient.post(`/platform/schools/${schoolId}/deactivate`);
    return response.data;
  },

  softDeleteSchool: async (schoolId, reason) => {
    const response = await apiClient.delete(`/platform/schools/${schoolId}`, {
      params: reason ? { reason } : undefined,
    });
    return response.data;
  },

  restoreSchool: async (schoolId) => {
    const response = await apiClient.post(`/platform/schools/${schoolId}/restore`);
    return response.data;
  },

  purgeExpiredSchools: async () => {
    const response = await apiClient.post('/platform/maintenance/purge-expired');
    return response.data;
  },

  exportSchoolDataZip: async (schoolId, format = 'json') => {
    const response = await apiClient.get(`/platform/schools/${schoolId}/data-export`, {
      params: { format },
      responseType: 'blob',
    });
    return response.data;
  },

  listTemplates: async () => {
    const response = await apiClient.get('/platform/templates');
    return response.data;
  },

  listPlans: async () => {
    const response = await apiClient.get('/platform/plans');
    return response.data;
  },

  getSchoolSubscription: async (schoolId) => {
    const response = await apiClient.get(`/platform/schools/${schoolId}/subscription`);
    return response.data;
  },

  assignSubscription: async (schoolId, payload) => {
    const response = await apiClient.put(`/platform/schools/${schoolId}/subscription`, payload);
    return response.data;
  },

  listAllInvoices: async (params = {}) => {
    const response = await apiClient.get('/platform/invoices', { params });
    return response.data;
  },

  listSchoolInvoices: async (schoolId, params = {}) => {
    const response = await apiClient.get(`/platform/schools/${schoolId}/invoices`, { params });
    return response.data;
  },

  generateInvoice: async (schoolId, payload) => {
    const response = await apiClient.post(`/platform/schools/${schoolId}/invoices`, payload);
    return response.data;
  },

  markInvoicePaid: async (invoiceId, payload = {}) => {
    const response = await apiClient.post(`/platform/invoices/${invoiceId}/mark-paid`, payload);
    return response.data;
  },

  listAuditLogs: async (params = {}) => {
    const response = await apiClient.get('/platform/audit-logs', { params });
    return response.data;
  },
};

export default platformService;
