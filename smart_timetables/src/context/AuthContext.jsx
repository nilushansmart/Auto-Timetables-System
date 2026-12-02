import { createContext, useState, useEffect, useMemo, useCallback } from 'react';
import apiClient from '../api/client';
import { getSavedUserLanguage, setLanguageForUser } from '../i18n';

// eslint-disable-next-line react-refresh/only-export-components
export const AuthContext = createContext(null);

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(() => {
    const savedUser = localStorage.getItem('user');
    return savedUser ? JSON.parse(savedUser) : null;
  });
  const [token, setToken] = useState(() => localStorage.getItem('token') || null);
  const loading = false;

  useEffect(() => {
    if (user) {
      setLanguageForUser(getSavedUserLanguage(user), user);
    }
  }, [user]);

  const login = async (email, password) => {
    const response = await apiClient.post('/auth/login', { email, password });
    const { token: jwtToken, user: userData } = response.data;
    localStorage.setItem('token', jwtToken);
    localStorage.setItem('user', JSON.stringify(userData));
    setToken(jwtToken);
    setUser(userData);
    setLanguageForUser(getSavedUserLanguage(userData), userData);
    return userData;
  };

  const logout = () => {
    localStorage.removeItem('token');
    localStorage.removeItem('user');
    setToken(null);
    setUser(null);
  };

  const hasRole = useCallback((roles) => {
    if (!user || !user.role) return false;
    if (Array.isArray(roles)) {
      return roles.includes(user.role);
    }
    return user.role === roles;
  }, [user]);

  const isSchoolAdmin = useCallback(() => user?.role === 'SCHOOL_ADMIN', [user]);
  const isCoordinator = useCallback(() => user?.role === 'COORDINATOR', [user]);
  const isTeacher = useCallback(() => user?.role === 'TEACHER', [user]);

  const value = useMemo(
    () => ({
      user,
      token,
      isAuthenticated: !!token && !!user,
      loading,
      login,
      logout,
      hasRole,
      isSchoolAdmin,
      isCoordinator,
      isTeacher,
    }),
    [user, token, loading, hasRole, isSchoolAdmin, isCoordinator, isTeacher]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};
