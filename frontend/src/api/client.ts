import axios from 'axios';
import {
  AuthResponse,
  RefreshTokenResponse,
  User,
  Role,
  UserStatus,
  MemberSearchResponse,
  MemberDetailResponse,
  CheckInResponse,
  MembershipPlan,
  PaymentResponse,
  Exercise,
  WorkoutRoutine,
  BodyMetric,
  DashboardStats,
  PagedResponse,
  StaffResponse,
  StaffInvitationResponse,
  InviteStaffRequest,
  AuditLogResponse,
  BootstrapStatusResponse,
  InvitationDetailsResponse,
  SubscriptionResponse,
  InvoiceResponse,
  ProrationPreviewResponse,
  HostedCheckoutResponse,
  DunningAttemptResponse,
  WebhookEventResponse,
} from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  headers: {
    'Content-Type': 'application/json',
  },
});

// Attach JWT token from localStorage to outgoing requests (excluding public auth endpoints)
api.interceptors.request.use((config) => {
  const isPublicAuth =
    config.url?.includes('/auth/login') ||
    config.url?.includes('/auth/register') ||
    config.url?.includes('/auth/bootstrap') ||
    config.url?.includes('/auth/forgot-password') ||
    config.url?.includes('/auth/reset-password') ||
    config.url?.includes('/auth/verify-email') ||
    config.url?.includes('/auth/invitation') ||
    config.url?.includes('/auth/accept-invite');

  const token = localStorage.getItem('gym_auth_token');
  if (token && !isPublicAuth) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// Intercept 401s to attempt silent token refresh before failing
let isRefreshing = false;
let failedQueue: Array<{
  resolve: (value?: unknown) => void;
  reject: (reason?: any) => void;
}> = [];

const processQueue = (error: any, token: string | null = null) => {
  failedQueue.forEach((prom) => {
    if (error) {
      prom.reject(error);
    } else {
      prom.resolve(token);
    }
  });
  failedQueue = [];
};

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;

    if (
      error.response?.status === 401 &&
      !originalRequest._retry &&
      !originalRequest.url?.includes('/auth/login') &&
      !originalRequest.url?.includes('/auth/refresh') &&
      !originalRequest.url?.includes('/auth/bootstrap')
    ) {
      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        })
          .then((token) => {
            originalRequest.headers.Authorization = `Bearer ${token}`;
            return api(originalRequest);
          })
          .catch((err) => Promise.reject(err));
      }

      originalRequest._retry = true;
      isRefreshing = true;

      const storedRefreshToken = localStorage.getItem('gym_refresh_token');
      if (storedRefreshToken) {
        try {
          const res = await axios.post<RefreshTokenResponse>('/api/v1/auth/refresh', {
            refreshToken: storedRefreshToken,
          });

          const { token, refreshToken } = res.data;
          localStorage.setItem('gym_auth_token', token);
          if (refreshToken) {
            localStorage.setItem('gym_refresh_token', refreshToken);
          }

          api.defaults.headers.common.Authorization = `Bearer ${token}`;
          originalRequest.headers.Authorization = `Bearer ${token}`;

          processQueue(null, token);
          return api(originalRequest);
        } catch (refreshErr) {
          processQueue(refreshErr, null);
          localStorage.removeItem('gym_auth_token');
          localStorage.removeItem('gym_refresh_token');
          localStorage.removeItem('gym_user');
          if (window.location.pathname !== '/login') {
            window.location.href = '/login';
          }
          return Promise.reject(refreshErr);
        } finally {
          isRefreshing = false;
        }
      } else {
        localStorage.removeItem('gym_auth_token');
        localStorage.removeItem('gym_user');
        if (window.location.pathname !== '/login') {
          window.location.href = '/login';
        }
      }
    }

    return Promise.reject(error);
  }
);

export const authApi = {
  getBootstrapStatus: async (): Promise<BootstrapStatusResponse> => {
    const res = await api.get<BootstrapStatusResponse>('/auth/bootstrap-status');
    return res.data;
  },
  bootstrap: async (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }): Promise<User> => {
    const res = await api.post<User>('/auth/bootstrap', payload);
    return res.data;
  },
  login: async (email: string, password: string): Promise<AuthResponse> => {
    const res = await api.post<AuthResponse>('/auth/login', { email, password });
    return res.data;
  },
  register: async (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
  }): Promise<User> => {
    const res = await api.post<User>('/auth/register', payload);
    return res.data;
  },
  getInvitation: async (token: string): Promise<InvitationDetailsResponse> => {
    const res = await api.get<InvitationDetailsResponse>('/auth/invitation', { params: { token } });
    return res.data;
  },
  acceptInvitation: async (payload: {
    token: string;
    password: string;
    firstName?: string;
    lastName?: string;
    phone?: string;
  }): Promise<AuthResponse> => {
    const res = await api.post<AuthResponse>('/auth/accept-invite', payload);
    return res.data;
  },
  forgotPassword: async (email: string): Promise<{ message: string }> => {
    const res = await api.post<{ message: string }>('/auth/forgot-password', { email });
    return res.data;
  },
  resetPassword: async (token: string, newPassword: string): Promise<{ message: string }> => {
    const res = await api.post<{ message: string }>('/auth/reset-password', { token, newPassword });
    return res.data;
  },
  verifyEmail: async (token: string): Promise<{ message: string }> => {
    const res = await api.post<{ message: string }>('/auth/verify-email', { token });
    return res.data;
  },
  resendVerification: async (email: string): Promise<{ message: string }> => {
    const res = await api.post<{ message: string }>('/auth/resend-verification', null, { params: { email } });
    return res.data;
  },
  refreshToken: async (refreshToken: string): Promise<RefreshTokenResponse> => {
    const res = await api.post<RefreshTokenResponse>('/auth/refresh', { refreshToken });
    return res.data;
  },
  logout: async (): Promise<void> => {
    try {
      await api.post('/auth/logout');
    } catch {
      // Ignore network failures on logout
    }
  },
  changePassword: async (currentPassword: string, newPassword: string): Promise<{ message: string }> => {
    const res = await api.post<{ message: string }>('/auth/change-password', { currentPassword, newPassword });
    return res.data;
  },
  getMe: async (): Promise<User> => {
    const res = await api.get<User>('/auth/me');
    return res.data;
  },
};

export const staffApi = {
  getAll: async (): Promise<StaffResponse[]> => {
    const res = await api.get<StaffResponse[]>('/staff');
    return res.data;
  },
  invite: async (payload: InviteStaffRequest): Promise<StaffInvitationResponse> => {
    const res = await api.post<StaffInvitationResponse>('/staff/invitations', payload);
    return res.data;
  },
  getInvitations: async (): Promise<StaffInvitationResponse[]> => {
    const res = await api.get<StaffInvitationResponse[]>('/staff/invitations');
    return res.data;
  },
  revokeInvitation: async (id: string): Promise<{ message: string }> => {
    const res = await api.delete<{ message: string }>(`/staff/invitations/${id}`);
    return res.data;
  },
  resendInvitation: async (id: string): Promise<StaffInvitationResponse> => {
    const res = await api.post<StaffInvitationResponse>(`/staff/invitations/${id}/resend`);
    return res.data;
  },
  updateRole: async (id: string, role: Role): Promise<StaffResponse> => {
    const res = await api.patch<StaffResponse>(`/staff/${id}/role`, { role });
    return res.data;
  },
  updateStatus: async (id: string, status: UserStatus): Promise<StaffResponse> => {
    const res = await api.patch<StaffResponse>(`/staff/${id}/status`, { status });
    return res.data;
  },
};

export const auditApi = {
  getLogs: async (params?: {
    page?: number;
    size?: number;
    action?: string;
    entityType?: string;
    actorEmail?: string;
  }): Promise<PagedResponse<AuditLogResponse>> => {
    const res = await api.get<PagedResponse<AuditLogResponse>>('/audit-logs', { params });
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
  createPlan: async (payload: {
    name: string;
    description: string;
    durationDays: number;
    price: number;
    isPopular?: boolean;
  }): Promise<MembershipPlan> => {
    const res = await api.post<MembershipPlan>('/billing/plans', payload);
    return res.data;
  },
  getGateways: async (): Promise<string[]> => {
    const res = await api.get<string[]>('/billing/gateways');
    return res.data;
  },
  createHostedCheckout: async (payload: {
    planId: string;
    gateway: string;
    phone?: string;
    currency?: string;
  }): Promise<HostedCheckoutResponse> => {
    const res = await api.post<HostedCheckoutResponse>('/billing/checkout/hosted', payload);
    return res.data;
  },
  chargeTokenizedCard: async (payload: {
    planId: string;
    paymentMethodToken: string;
    cardBrand?: string;
    cardLast4?: string;
    expMonth?: number;
    expYear?: number;
    gateway?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/checkout/tokenize', payload);
    return res.data;
  },
  recordPayment: async (payload: {
    memberProfileId: string;
    planId: string;
    amount: number;
    paymentMethod: string;
    gateway?: string;
    notes?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/payments', payload);
    return res.data;
  },
  getPayments: async (params?: {
    page?: number;
    size?: number;
    search?: string;
  }): Promise<PagedResponse<PaymentResponse>> => {
    const res = await api.get<PagedResponse<PaymentResponse>>('/billing/payments', { params });
    return res.data;
  },
  getAllPayments: async (): Promise<PaymentResponse[]> => {
    const res = await api.get<PaymentResponse[]>('/billing/payments/all');
    return res.data;
  },
  // Invoices & PDFs
  getInvoices: async (params?: {
    page?: number;
    size?: number;
    search?: string;
  }): Promise<PagedResponse<InvoiceResponse>> => {
    const res = await api.get<PagedResponse<InvoiceResponse>>('/billing/invoices', { params });
    return res.data;
  },
  getMyInvoices: async (): Promise<InvoiceResponse[]> => {
    const res = await api.get<InvoiceResponse[]>('/billing/invoices/my');
    return res.data;
  },
  downloadInvoicePdf: async (invoiceId: string, invoiceNumber: string): Promise<void> => {
    const res = await api.get(`/billing/invoices/${invoiceId}/pdf`, {
      responseType: 'blob',
    });
    const blob = new Blob([res.data], { type: 'application/pdf' });
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `Invoice-${invoiceNumber || invoiceId}.pdf`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    window.URL.revokeObjectURL(url);
  },
  // Subscriptions & Lifecycle
  getAllSubscriptions: async (params?: {
    page?: number;
    size?: number;
  }): Promise<PagedResponse<SubscriptionResponse>> => {
    const res = await api.get<PagedResponse<SubscriptionResponse>>('/billing/subscriptions', { params });
    return res.data;
  },
  getMySubscriptions: async (): Promise<SubscriptionResponse[]> => {
    const res = await api.get<SubscriptionResponse[]>('/billing/subscriptions/my');
    return res.data;
  },
  previewProration: async (subscriptionId: string, newPlanId: string): Promise<ProrationPreviewResponse> => {
    const res = await api.get<ProrationPreviewResponse>(`/billing/subscriptions/${subscriptionId}/proration-preview`, {
      params: { newPlanId },
    });
    return res.data;
  },
  upgradePlan: async (
    subscriptionId: string,
    payload: { newPlanId: string; paymentMethodToken?: string; gateway?: string }
  ): Promise<SubscriptionResponse> => {
    const res = await api.post<SubscriptionResponse>(`/billing/subscriptions/${subscriptionId}/upgrade`, payload);
    return res.data;
  },
  freezeSubscription: async (
    subscriptionId: string,
    payload: { freezeStartDate?: string; expectedResumeDate?: string; reason: string }
  ): Promise<SubscriptionResponse> => {
    const res = await api.post<SubscriptionResponse>(`/billing/subscriptions/${subscriptionId}/freeze`, payload);
    return res.data;
  },
  unfreezeSubscription: async (subscriptionId: string): Promise<SubscriptionResponse> => {
    const res = await api.post<SubscriptionResponse>(`/billing/subscriptions/${subscriptionId}/unfreeze`);
    return res.data;
  },
  cancelSubscription: async (
    subscriptionId: string,
    payload: { immediately?: boolean; reason: string }
  ): Promise<SubscriptionResponse> => {
    const res = await api.post<SubscriptionResponse>(`/billing/subscriptions/${subscriptionId}/cancel`, payload);
    return res.data;
  },
  // Dunning Retries
  getDunningAttempts: async (): Promise<DunningAttemptResponse[]> => {
    const res = await api.get<DunningAttemptResponse[]>('/billing/dunning');
    return res.data;
  },
  retryDunning: async (id: string): Promise<DunningAttemptResponse> => {
    const res = await api.post<DunningAttemptResponse>(`/billing/dunning/${id}/retry`);
    return res.data;
  },
};

export const webhookApi = {
  getEvents: async (params?: { page?: number; size?: number }): Promise<PagedResponse<WebhookEventResponse>> => {
    const res = await api.get<PagedResponse<WebhookEventResponse>>('/webhooks/events', { params });
    return res.data;
  },
};

export const memberApi = {
  getAll: async (params?: {
    page?: number;
    size?: number;
    search?: string;
    status?: string;
  }): Promise<PagedResponse<MemberDetailResponse>> => {
    const res = await api.get<PagedResponse<MemberDetailResponse>>('/members', { params });
    return res.data;
  },
  getAllList: async (): Promise<MemberDetailResponse[]> => {
    const res = await api.get<MemberDetailResponse[]>('/members/all');
    return res.data;
  },
  getById: async (id: string): Promise<MemberDetailResponse> => {
    const res = await api.get<MemberDetailResponse>(`/members/${id}`);
    return res.data;
  },
  assignTrainer: async (memberProfileId: string, trainerId: string): Promise<MemberDetailResponse> => {
    const res = await api.patch<MemberDetailResponse>(`/members/${memberProfileId}/trainer`, null, {
      params: { trainerId },
    });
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
