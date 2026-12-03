import { Routes, Route, Navigate } from 'react-router-dom';
import ProtectedRoute from './ProtectedRoute';
import AppLayout from '../components/layout/AppLayout';
import { useAuth } from '../hooks/useAuth';
import { getDefaultRouteForRole } from '../context/AuthContext';

import LoginPage from '../pages/auth/LoginPage';
import PasswordSetupPage from '../pages/auth/PasswordSetupPage';
import DashboardPage from '../pages/dashboard/DashboardPage';
import TimetablePage from '../pages/timetable/TimetablePage';
import TimeGridPage from '../pages/time-grid/TimeGridPage';
import TeacherListPage from '../pages/teachers/TeacherListPage';
import ClassListPage from '../pages/classes/ClassListPage';
import SubjectListPage from '../pages/subjects/SubjectListPage';
import RoomListPage from '../pages/rooms/RoomListPage';
import LessonListPage from '../pages/lessons/LessonListPage';
import AcademicYearsPage from '../pages/academic/AcademicYearsPage';
import GenerateTimetablePage from '../pages/generate/GenerateTimetablePage';
import VersionsPage from '../pages/versions/VersionsPage';
import PublicSharePage from '../pages/share/PublicSharePage';
import PlatformSchoolsPage from '../pages/platform/PlatformSchoolsPage';
import CreateSchoolWizardPage from '../pages/platform/CreateSchoolWizardPage';
import PlatformSchoolDetailPage from '../pages/platform/PlatformSchoolDetailPage';
import PlansAndInvoicesPage from '../pages/platform/PlansAndInvoicesPage';
import PlatformDataToolsPage from '../pages/platform/PlatformDataToolsPage';
import SubstitutionsPage from '../pages/substitutions/SubstitutionsPage';
import SubstitutionOverviewPage from '../pages/substitutions/SubstitutionOverviewPage';
import SubstitutionReportsPage from '../pages/substitutions/SubstitutionReportsPage';
import MySchedulePage from '../pages/me/MySchedulePage';
import ZonalDashboardPage from '../pages/zonal/ZonalDashboardPage';
import ZonalSchoolsPage from '../pages/zonal/ZonalSchoolsPage';
import ZonalAttentionPage from '../pages/zonal/ZonalAttentionPage';

const SCHOOL_ROLES = ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'];
const SCHOOL_EDIT_ROLES = ['SCHOOL_ADMIN', 'COORDINATOR'];

const RoleHomeRedirect = () => {
  const { user } = useAuth();
  return <Navigate to={getDefaultRouteForRole(user?.role)} replace />;
};

export const AppRoutes = () => {
  return (
    <Routes>
      {/* Public Routes */}
      <Route path="/login" element={<LoginPage />} />
      <Route path="/setup-password" element={<PasswordSetupPage />} />
      <Route path="/share/:token" element={<PublicSharePage />} />

      {/* Protected Routes */}
      <Route
        path="/"
        element={
          <ProtectedRoute>
            <AppLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<RoleHomeRedirect />} />

        {/* Platform Admin Routes */}
        <Route
          path="platform/schools"
          element={
            <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
              <PlatformSchoolsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="platform/schools/new"
          element={
            <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
              <CreateSchoolWizardPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="platform/schools/:schoolId"
          element={
            <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
              <PlatformSchoolDetailPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="platform/plans"
          element={
            <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
              <PlansAndInvoicesPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="platform/data-tools"
          element={
            <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
              <PlatformDataToolsPage />
            </ProtectedRoute>
          }
        />

        {/* Read-Only Zonal Officer Routes */}
        <Route
          path="zonal"
          element={
            <ProtectedRoute allowedRoles={['ZONAL_OFFICER']}>
              <ZonalDashboardPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="zonal/schools"
          element={
            <ProtectedRoute allowedRoles={['ZONAL_OFFICER']}>
              <ZonalSchoolsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="zonal/attention"
          element={
            <ProtectedRoute allowedRoles={['ZONAL_OFFICER']}>
              <ZonalAttentionPage />
            </ProtectedRoute>
          }
        />

        {/* School-Scoped Routes (blocked from PLATFORM_ADMIN) */}
        <Route
          path="timetable"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <TimetablePage />
            </ProtectedRoute>
          }
        />
        <Route
          path="dashboard"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <DashboardPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="versions"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <VersionsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="substitutions"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <SubstitutionsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="substitutions/overview"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <SubstitutionOverviewPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="substitutions/reports"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <SubstitutionReportsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="me/today"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <MySchedulePage />
            </ProtectedRoute>
          }
        />
        <Route
          path="generate"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <GenerateTimetablePage />
            </ProtectedRoute>
          }
        />
        <Route
          path="time-grid"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <TimeGridPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="teachers"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <TeacherListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="classes"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <ClassListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="subjects"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <SubjectListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="rooms"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_ROLES}>
              <RoomListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="lessons"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <LessonListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="academic-years"
          element={
            <ProtectedRoute allowedRoles={SCHOOL_EDIT_ROLES}>
              <AcademicYearsPage />
            </ProtectedRoute>
          }
        />
      </Route>

      {/* Fallback */}
      <Route path="*" element={<RoleHomeRedirect />} />
    </Routes>
  );
};

export default AppRoutes;
