import { createContext, useState, useEffect, useMemo, useCallback } from 'react';
import apiClient from '../api/client';
import { getSavedUserLanguage, setLanguageForUser } from '../i18n';

// eslint-disable-next-line react-refresh/only-export-components
export const AuthContext = createContext(null);

// eslint-disable-next-line react-refresh/only-export-components
export const getDefaultRouteForRole = (role) => {
  switch (role) {
    case 'PLATFORM_ADMIN':
      return '/platform/schools';
    case 'TEACHER':
      return '/me/today';
    case 'ZONAL_OFFICER':
      return '/zonal';
    default:
      return '/timetable';
  }
};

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
    const { token: jwtToken, refreshToken, user: userData } = response.data;
    localStorage.setItem('token', jwtToken);
    if (refreshToken) {
      localStorage.setItem('refreshToken', refreshToken);
    }
    localStorage.setItem('user', JSON.stringify(userData));
    setToken(jwtToken);
    setUser(userData);
    setLanguageForUser(getSavedUserLanguage(userData), userData);
    return userData;
  };

  const logout = () => {
    const refreshToken = localStorage.getItem('refreshToken');
    if (refreshToken) {
      apiClient.post('/auth/logout', { refreshToken }).catch(() => {});
    }
    localStorage.removeItem('token');
    localStorage.removeItem('refreshToken');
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

  const isPlatformAdmin = useCallback(() => user?.role === 'PLATFORM_ADMIN', [user]);
  const isZonalOfficer = useCallback(() => user?.role === 'ZONAL_OFFICER', [user]);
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
      isPlatformAdmin,
      isZonalOfficer,
      isSchoolAdmin,
      isCoordinator,
      isTeacher,
    }),
    [user, token, loading, hasRole, isPlatformAdmin, isZonalOfficer, isSchoolAdmin, isCoordinator, isTeacher]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};
