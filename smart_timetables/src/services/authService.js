import apiClient from '../api/client';

export const authService = {
  login: async (email, password) => {
    const response = await apiClient.post('/auth/login', { email, password });
    return response.data;
  },

  validateSetupToken: async (token) => {
    const response = await apiClient.get('/auth/setup-password/validate', {
      params: { token },
    });
    return response.data;
  },

  completePasswordSetup: async (token, newPassword) => {
    const response = await apiClient.post('/auth/setup-password', {
      token,
      newPassword,
    });
    return response.data;
  },
};

export default authService;
