import React, { lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom';
import { AuthProvider, homePathFor, useAuth } from './context/AuthContext';
import { ToastProvider } from './components/ui/Toast';
import { ConfirmProvider } from './components/ui/ConfirmDialog';
import { ErrorBoundary } from './components/ui/ErrorBoundary';
import { PageLoader } from './components/ui/Spinner';
import { Layout } from './components/Layout';
import { LoginPage } from './pages/LoginPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { Role } from './types';

// Route-level code splitting: each role downloads only the screens it can open
const ResetPasswordPage = lazy(() => import('./pages/ResetPasswordPage').then((m) => ({ default: m.ResetPasswordPage })));
const VerifyEmailPage = lazy(() => import('./pages/VerifyEmailPage').then((m) => ({ default: m.VerifyEmailPage })));
const FrontDeskCheckInPage = lazy(() =>
  import('./pages/frontdesk/FrontDeskCheckInPage').then((m) => ({ default: m.FrontDeskCheckInPage }))
);
const AdminDashboardPage = lazy(() => import('./pages/admin/AdminDashboardPage').then((m) => ({ default: m.AdminDashboardPage })));
const TrainerWorkoutsPage = lazy(() => import('./pages/trainer/TrainerWorkoutsPage').then((m) => ({ default: m.TrainerWorkoutsPage })));
const MemberProgressPage = lazy(() => import('./pages/member/MemberProgressPage').then((m) => ({ default: m.MemberProgressPage })));
const ClassSchedulePage = lazy(() => import('./pages/classes/ClassSchedulePage').then((m) => ({ default: m.ClassSchedulePage })));

const STAFF: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN', 'ROLE_TRAINER'];
const ADMINS: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN'];
const ALL_ROLES: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN', 'ROLE_TRAINER', 'ROLE_MEMBER'];

interface ProtectedRouteProps {
  children: React.ReactNode;
  allowedRoles?: Role[];
}

/**
 * UX guard only: the API enforces every permission server-side. This keeps users out of
 * screens they cannot use and remembers where they were heading before sign-in.
 */
const ProtectedRoute: React.FC<ProtectedRouteProps> = ({ children, allowedRoles }) => {
  const { user, isLoading, hasRole, logoutReason } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return (
      <div className="min-h-screen bg-slate-950">
        <PageLoader label="Restoring your session…" />
      </div>
    );
  }

  if (!user) {
    return (
      <Navigate to="/login" replace state={{ from: location.pathname + location.search, reason: logoutReason ?? undefined }} />
    );
  }

  if (allowedRoles && !hasRole(allowedRoles)) {
    return <Navigate to={homePathFor(user.role)} replace />;
  }

  return <>{children}</>;
};

const HomeRedirect: React.FC = () => {
  const { user, isLoading } = useAuth();
  if (isLoading) return <PageLoader label="Restoring your session…" />;
  return <Navigate to={user ? homePathFor(user.role) : '/login'} replace />;
};

export const App: React.FC = () => {
  return (
    <BrowserRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <ErrorBoundary>
        <ToastProvider>
          <ConfirmProvider>
            <AuthProvider>
              <Suspense fallback={<div className="min-h-screen bg-slate-950"><PageLoader /></div>}>
                <Routes>
                  <Route path="/" element={<HomeRedirect />} />
                  <Route path="/login" element={<LoginPage />} />
                  <Route path="/accept-invite" element={<Navigate to="/login" replace />} />
                  <Route path="/reset-password" element={<ResetPasswordPage />} />
                  <Route path="/verify-email" element={<VerifyEmailPage />} />

                  <Route
                    element={
                      <ProtectedRoute>
                        <Layout />
                      </ProtectedRoute>
                    }
                  >
                    <Route
                      path="/check-in"
                      element={
                        <ProtectedRoute allowedRoles={STAFF}>
                          <FrontDeskCheckInPage />
                        </ProtectedRoute>
                      }
                    />
                    <Route
                      path="/admin"
                      element={
                        <ProtectedRoute allowedRoles={ADMINS}>
                          <AdminDashboardPage />
                        </ProtectedRoute>
                      }
                    />
                    <Route
                      path="/classes"
                      element={
                        <ProtectedRoute allowedRoles={ALL_ROLES}>
                          <ClassSchedulePage />
                        </ProtectedRoute>
                      }
                    />
                    <Route
                      path="/trainer"
                      element={
                        <ProtectedRoute allowedRoles={['ROLE_TRAINER']}>
                          <TrainerWorkoutsPage />
                        </ProtectedRoute>
                      }
                    />
                    <Route
                      path="/member"
                      element={
                        <ProtectedRoute allowedRoles={['ROLE_MEMBER']}>
                          <MemberProgressPage />
                        </ProtectedRoute>
                      }
                    />
                  </Route>

                  <Route path="*" element={<NotFoundPage />} />
                </Routes>
              </Suspense>
            </AuthProvider>
          </ConfirmProvider>
        </ToastProvider>
      </ErrorBoundary>
    </BrowserRouter>
  );
};

export default App;
