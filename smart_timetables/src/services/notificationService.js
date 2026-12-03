import apiClient from '../api/client';

export const notificationService = {
  listNotifications: async (unreadOnly = false, params = {}) => {
    const response = await apiClient.get('/notifications', {
      params: { unreadOnly, size: 20, ...params },
    });
    return response.data;
  },

  getUnreadCount: async () => {
    const response = await apiClient.get('/notifications/unread-count');
    return response.data?.unreadCount ?? 0;
  },

  markAsRead: async (id) => {
    const response = await apiClient.post(`/notifications/${id}/read`);
    return response.data;
  },

  markAllAsRead: async () => {
    const response = await apiClient.post('/notifications/read-all');
    return response.data;
  },
};

export default notificationService;
