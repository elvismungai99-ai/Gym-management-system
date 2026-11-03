import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { Location, NavigateFunction, useInRouterContext, useLocation, useNavigate } from 'react-router-dom';
import { User, Role, AuthResponse } from '../types';
import { authApi, getAccessToken, refreshSession, setAccessToken, SESSION_EXPIRED_EVENT } from '../api/client';

interface RegisterPayload {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  phone?: string;
  role?: Role;
}

interface AuthContextType {
  user: User | null;
  /** Active access token (or session indicator when authenticated). */
  token: string | null;
  /** True once an access token is held in memory. */
  isAuthenticated: boolean;
  login: (email: string, password: string) => Promise<User>;
  register: (payload: RegisterPayload) => Promise<User>;
  bootstrap: (payload: RegisterPayload) => Promise<User>;
  setSession: (authResponse: AuthResponse) => void;
  logout: (reason?: LogoutReason) => Promise<void>;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
  isLoading: boolean;
  hasRole: (roles: Role | Role[]) => boolean;
  /** Why the last session ended, so every redirect to /login can explain it. */
  logoutReason: LogoutReason | null;
}

export type LogoutReason = 'manual' | 'expired' | 'idle' | 'password-changed' | 'other-tab';

const AuthContext = createContext<AuthContextType | undefined>(undefined);

/** Default landing page per role. */
export const homePathFor = (role?: Role): string => {
  switch (role) {
    case 'ROLE_MEMBER':
      return '/member';
    case 'ROLE_TRAINER':
      return '/trainer';
    case 'ROLE_ADMIN':
    case 'ROLE_SUPER_ADMIN':
      return '/admin';
    default:
      return '/login';
  }
};

const AUTH_CHANNEL = 'gym-auth';

/**
 * Internal bridge component that only mounts when AuthProvider is inside a <Router>.
 * Prevents `useNavigate() may be used only in the context of a <Router> component`
 * from ever occurring even if AuthProvider is mounted above <BrowserRouter>.
 */
const RouterNavigationBridge: React.FC<{
  navigateRef: React.MutableRefObject<NavigateFunction | null>;
  locationRef: React.MutableRefObject<Pick<Location, 'pathname' | 'search'>>;
}> = ({ navigateRef, locationRef }) => {
  const navigate = useNavigate();
  const location = useLocation();
  navigateRef.current = navigate;
  locationRef.current = location;
  return null;
};

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<User | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [logoutReason, setLogoutReason] = useState<LogoutReason | null>(null);
  const inRouterContext = useInRouterContext();
  const navigateRef = useRef<NavigateFunction | null>(null);
  const locationRef = useRef<Pick<Location, 'pathname' | 'search'>>({
    pathname: typeof window !== 'undefined' ? window.location.pathname : '/',
    search: typeof window !== 'undefined' ? window.location.search : '',
  });
  const channelRef = useRef<BroadcastChannel | null>(null);

  const clearSession = useCallback((reason: LogoutReason | null = null) => {
    setAccessToken(null);
    setLogoutReason(reason);
    setUser(null);
  }, []);

  const goToLogin = useCallback(
    (reason: LogoutReason) => {
      const current = locationRef.current;
      const from = current.pathname.startsWith('/login') ? undefined : current.pathname + current.search;
      if (navigateRef.current) {
        navigateRef.current('/login', { replace: true, state: { reason, from } });
      } else if (typeof window !== 'undefined' && !window.location.pathname.startsWith('/login')) {
        window.location.assign('/login');
      }
    },
    []
  );

  // Restore the session from the HttpOnly refresh cookie on first load
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        await refreshSession();
        const me = await authApi.getMe();
        if (!cancelled) setUser(me);
      } catch {
        if (!cancelled) clearSession();
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [clearSession]);

  // Session could not be renewed (expired / revoked / reuse detected)
  useEffect(() => {
    const onExpired = () => {
      if (!user) return;
      clearSession('expired');
      goToLogin('expired');
    };
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpired);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpired);
  }, [user, clearSession, goToLogin]);

  // Logging out in one tab logs out every tab (shared front-desk terminals)
  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const channel = new BroadcastChannel(AUTH_CHANNEL);
    channelRef.current = channel;
    channel.onmessage = (event) => {
      if (event.data === 'logout') {
        clearSession('other-tab');
        goToLogin('other-tab');
      }
    };
    return () => {
      channel.close();
      channelRef.current = null;
    };
  }, [clearSession, goToLogin]);

  const setSession = useCallback((authResponse: AuthResponse) => {
    setAccessToken(authResponse.token);
    setLogoutReason(null);
    setUser(authResponse.user);
  }, []);

  const login = useCallback(
    async (email: string, password: string) => {
      const res = await authApi.login(email, password);
      setSession(res);
      return res.user;
    },
    [setSession]
  );

  const register = useCallback(
    async (payload: RegisterPayload) => {
      const created = await authApi.register(payload);
      if (created.status === 'PENDING_APPROVAL') {
        return created;
      }
      return login(payload.email, payload.password);
    },
    [login]
  );

  const bootstrap = useCallback(
    async (payload: RegisterPayload) => {
      await authApi.bootstrap(payload);
      return login(payload.email, payload.password);
    },
    [login]
  );

  const logout = useCallback(
    async (reason: LogoutReason = 'manual') => {
      await authApi.logout();
      clearSession(reason);
      channelRef.current?.postMessage('logout');
      goToLogin(reason);
    },
    [clearSession, goToLogin]
  );

  const changePassword = useCallback(
    async (currentPassword: string, newPassword: string) => {
      await authApi.changePassword(currentPassword, newPassword);
      clearSession('password-changed');
      channelRef.current?.postMessage('logout');
      goToLogin('password-changed');
    },
    [clearSession, goToLogin]
  );

  const hasRole = useCallback(
    (roles: Role | Role[]): boolean => {
      if (!user) return false;
      const roleList = Array.isArray(roles) ? roles : [roles];
      return roleList.includes(user.role);
    },
    [user]
  );

  const value = useMemo<AuthContextType>(
    () => ({
      user,
      token: user ? getAccessToken() ?? 'active-session' : null,
      isAuthenticated: !!user,
      login,
      register,
      bootstrap,
      setSession,
      logout,
      changePassword,
      isLoading,
      hasRole,
      logoutReason,
    }),
    [user, login, register, bootstrap, setSession, logout, changePassword, isLoading, hasRole, logoutReason]
  );

  return (
    <AuthContext.Provider value={value}>
      {inRouterContext && <RouterNavigationBridge navigateRef={navigateRef} locationRef={locationRef} />}
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
