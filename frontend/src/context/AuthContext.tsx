import React, { createContext, useContext, useState, useEffect } from 'react';
import { User, Role, AuthResponse } from '../types';
import { authApi } from '../api/client';

interface AuthContextType {
  user: User | null;
  token: string | null;
  login: (email: string, password: string) => Promise<void>;
  register: (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }) => Promise<void>;
  bootstrap: (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }) => Promise<void>;
  setSession: (authResponse: AuthResponse) => void;
  logout: () => Promise<void>;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
  isLoading: boolean;
  hasRole: (roles: Role | Role[]) => boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<User | null>(() => {
    const saved = localStorage.getItem('gym_user');
    return saved ? JSON.parse(saved) : null;
  });
  const [token, setToken] = useState<string | null>(() => localStorage.getItem('gym_auth_token'));
  const [isLoading, setIsLoading] = useState<boolean>(true);

  useEffect(() => {
    const verifyAuth = async () => {
      const storedToken = localStorage.getItem('gym_auth_token');
      const storedRefresh = localStorage.getItem('gym_refresh_token');

      if (storedToken || storedRefresh) {
        try {
          const freshUser = await authApi.getMe();
          setUser(freshUser);
          localStorage.setItem('gym_user', JSON.stringify(freshUser));
        } catch {
          if (storedRefresh) {
            try {
              const res = await authApi.refreshToken(storedRefresh);
              setToken(res.token);
              localStorage.setItem('gym_auth_token', res.token);
              if (res.refreshToken) {
                localStorage.setItem('gym_refresh_token', res.refreshToken);
              }
              const freshUser = await authApi.getMe();
              setUser(freshUser);
              localStorage.setItem('gym_user', JSON.stringify(freshUser));
            } catch {
              await cleanSession();
            }
          } else {
            await cleanSession();
          }
        }
      }
      setIsLoading(false);
    };

    verifyAuth();
  }, []);

  const cleanSession = async () => {
    setToken(null);
    setUser(null);
    localStorage.removeItem('gym_auth_token');
    localStorage.removeItem('gym_refresh_token');
    localStorage.removeItem('gym_user');
  };

  const setSession = (authResponse: AuthResponse) => {
    setToken(authResponse.token);
    setUser(authResponse.user);
    localStorage.setItem('gym_auth_token', authResponse.token);
    if (authResponse.refreshToken) {
      localStorage.setItem('gym_refresh_token', authResponse.refreshToken);
    }
    localStorage.setItem('gym_user', JSON.stringify(authResponse.user));
  };

  const login = async (email: string, password: string) => {
    const res = await authApi.login(email, password);
    setSession(res);
  };

  const register = async (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }) => {
    await authApi.register(payload);
    await login(payload.email, payload.password);
  };

  const bootstrap = async (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }) => {
    await authApi.bootstrap(payload);
    await login(payload.email, payload.password);
  };

  const logout = async () => {
    try {
      await authApi.logout();
    } catch {
      // Ignore network errors on logout
    }
    await cleanSession();
  };

  const changePassword = async (currentPassword: string, newPassword: string) => {
    await authApi.changePassword(currentPassword, newPassword);
    await cleanSession();
  };

  const hasRole = (roles: Role | Role[]): boolean => {
    if (!user) return false;
    const roleList = Array.isArray(roles) ? roles : [roles];
    return roleList.includes(user.role);
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        token,
        login,
        register,
        bootstrap,
        setSession,
        logout,
        changePassword,
        isLoading,
        hasRole,
      }}
    >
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
