import axios from 'axios';
import {
  AuthResponse,
  User,
  MemberSearchResponse,
  CheckInResponse,
  MembershipPlan,
  PaymentResponse,
  Exercise,
  WorkoutRoutine,
  BodyMetric,
  DashboardStats,
} from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  headers: {
    'Content-Type': 'application/json',
  },
});

// Attach JWT token from localStorage to every outgoing request
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('gym_auth_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// Intercept 401s to clear session
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('gym_auth_token');
      localStorage.removeItem('gym_user');
      if (window.location.pathname !== '/login') {
        window.location.href = '/login';
      }
    }
    return Promise.reject(error);
  }
);

export const authApi = {
  login: async (email: string, password: string): Promise<AuthResponse> => {
    const res = await api.post<AuthResponse>('/auth/login', { email, password });
    return res.data;
  },
  getMe: async (): Promise<User> => {
    const res = await api.get<User>('/auth/me');
    return res.data;
  },
};

export const checkInApi = {
  search: async (query?: string): Promise<MemberSearchResponse[]> => {
    const res = await api.get<MemberSearchResponse[]>('/check-ins/search-member', {
      params: { query },
    });
    return res.data;
  },
  checkIn: async (memberProfileId: string, notes?: string): Promise<CheckInResponse> => {
    const res = await api.post<CheckInResponse>('/check-ins', { memberProfileId, notes });
    return res.data;
  },
  getToday: async (): Promise<CheckInResponse[]> => {
    const res = await api.get<CheckInResponse[]>('/check-ins/today');
    return res.data;
  },
};

export const billingApi = {
  getPlans: async (): Promise<MembershipPlan[]> => {
    const res = await api.get<MembershipPlan[]>('/billing/plans');
    return res.data;
  },
  recordPayment: async (payload: {
    memberProfileId: string;
    planId: string;
    amount: number;
    paymentMethod: string;
    notes?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/payments', payload);
    return res.data;
  },
  getPayments: async (): Promise<PaymentResponse[]> => {
    const res = await api.get<PaymentResponse[]>('/billing/payments');
    return res.data;
  },
};

export const memberApi = {
  getAll: async () => {
    const res = await api.get('/members');
    return res.data;
  },
  getById: async (id: string) => {
    const res = await api.get(`/members/${id}`);
    return res.data;
  },
};

export const workoutApi = {
  getExercises: async (): Promise<Exercise[]> => {
    const res = await api.get<Exercise[]>('/workouts/exercises');
    return res.data;
  },
  getRoutines: async (memberProfileId: string): Promise<WorkoutRoutine[]> => {
    const res = await api.get<WorkoutRoutine[]>(`/workouts/routines/member/${memberProfileId}`);
    return res.data;
  },
  createRoutine: async (payload: any): Promise<WorkoutRoutine> => {
    const res = await api.post<WorkoutRoutine>('/workouts/routines', payload);
    return res.data;
  },
};

export const monitoringApi = {
  getBodyMetrics: async (memberProfileId: string): Promise<BodyMetric[]> => {
    const res = await api.get<BodyMetric[]>(`/monitoring/body-metrics/member/${memberProfileId}`);
    return res.data;
  },
  recordBodyMetric: async (payload: {
    memberProfileId: string;
    recordedDate: string;
    weightKg?: number;
    bodyFatPercentage?: number;
    chestCm?: number;
    waistCm?: number;
    hipsCm?: number;
    armsCm?: number;
    notes?: string;
  }): Promise<BodyMetric> => {
    const res = await api.post<BodyMetric>('/monitoring/body-metrics', payload);
    return res.data;
  },
};

export const dashboardApi = {
  getStats: async (): Promise<DashboardStats> => {
    const res = await api.get<DashboardStats>('/dashboard/stats');
    return res.data;
  },
};

export default api;
