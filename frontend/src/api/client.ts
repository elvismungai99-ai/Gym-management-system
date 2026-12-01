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
  PaymentOptions,
  MpesaPaymentStatusResponse,
  MpesaPaymentPurpose,
  WebhookEventResponse,
  ApiErrorResponse,
  AttendanceRegisterResponse,
  TrainerRegisterEntry,
  GymClass,
  ClassSchedule,
  BookClassResponse,
  ClassBooking,
  ClassRoster,
  ClassAttendee,
  WaiverStatus,
  QrPass,
  WorkoutLog,
  WorkoutLogItem,
  WorkoutStats,
  DashboardAnalytics,
  PtPackage,
  PtSession,
  PtSessionStatus,
} from '../types';

/*
 * Session model (Phase 3 hardening)
 * - The short-lived ACCESS token lives only in memory (never localStorage), so an XSS
 *   payload cannot exfiltrate a long-lived credential from storage.
 * - The REFRESH token is an HttpOnly, SameSite=Strict cookie scoped to /api/v1/auth that
 *   JavaScript can never read. Cookie-authenticated calls carry X-Requested-With, which
 *   cross-site attackers cannot set without a CORS preflight.
 */
let accessToken: string | null = null;

export const getAccessToken = (): string | null => accessToken;
export const setAccessToken = (token: string | null): void => {
  accessToken = token;
};

/** Fired when the session can no longer be renewed (expired, revoked, or logged out elsewhere). */
export const SESSION_EXPIRED_EVENT = 'gym:session-expired';

// Remove credentials persisted by earlier versions of the app
['gym_auth_token', 'gym_refresh_token', 'gym_user'].forEach((key) => localStorage.removeItem(key));

const api = axios.create({
  baseURL: '/api/v1',
  withCredentials: true,
  timeout: 20000,
  headers: {
    'Content-Type': 'application/json',
    'X-Requested-With': 'XMLHttpRequest',
  },
});

const PUBLIC_AUTH_PATHS = [
  '/auth/login',
  '/auth/register',
  '/auth/bootstrap',
  '/auth/forgot-password',
  '/auth/reset-password',
  '/auth/verify-email',
  '/auth/resend-verification',
  '/auth/invitation',
  '/auth/accept-invite',
  '/auth/refresh',
];

const isPublicAuthPath = (url?: string) => !!url && PUBLIC_AUTH_PATHS.some((p) => url.includes(p));

api.interceptors.request.use((config) => {
  if (accessToken && !isPublicAuthPath(config.url)) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
});

/**
 * Single-flight session refresh: concurrent 401s share one /auth/refresh call so the
 * rotating refresh token is only presented once.
 */
let refreshInFlight: Promise<string> | null = null;

export const refreshSession = (): Promise<string> => {
  if (!refreshInFlight) {
    refreshInFlight = axios
      .post<RefreshTokenResponse>('/api/v1/auth/refresh', {}, {
        withCredentials: true,
        timeout: 20000,
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
      })
      .then((res) => {
        setAccessToken(res.data.token);
        return res.data.token;
      })
      .finally(() => {
        refreshInFlight = null;
      });
  }
  return refreshInFlight;
};

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;

    if (
      error.response?.status === 401 &&
      originalRequest &&
      !originalRequest._retry &&
      !isPublicAuthPath(originalRequest.url) &&
      !originalRequest.url?.includes('/auth/logout')
    ) {
      originalRequest._retry = true;
      try {
        const token = await refreshSession();
        originalRequest.headers.Authorization = `Bearer ${token}`;
        return api(originalRequest);
      } catch (refreshErr) {
        setAccessToken(null);
        window.dispatchEvent(new CustomEvent(SESSION_EXPIRED_EVENT));
        return Promise.reject(refreshErr);
      }
    }

    return Promise.reject(error);
  }
);

/** Normalised view of an API failure for UI messaging. */
export interface ApiError {
  status: number;
  code?: string;
  message: string;
  details?: Record<string, unknown>;
}

export const parseApiError = (err: unknown, fallback = 'Something went wrong. Please try again.'): ApiError => {
  if (axios.isAxiosError(err)) {
    const data = err.response?.data as Partial<ApiErrorResponse> | undefined;
    if (!err.response) {
      return {
        status: 0,
        message: err.code === 'ECONNABORTED'
          ? 'The server took too long to respond. Please try again.'
          : 'Unable to reach the server. Check your connection and try again.',
      };
    }
    if (err.response.status === 429) {
      const retry = err.response.headers?.['retry-after'];
      return {
        status: 429,
        code: 'RATE_LIMITED',
        message: `Too many attempts. Please wait ${retry ? `${retry} seconds` : 'a moment'} and try again.`,
      };
    }
    return {
      status: err.response.status,
      code: data?.code,
      message: data?.message || fallback,
      details: data?.details,
    };
  }
  return { status: 0, message: fallback };
};

export const getErrorMessage = (err: unknown, fallback?: string): string => parseApiError(err, fallback).message;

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
    role?: Role;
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
  refreshToken: async (): Promise<string> => refreshSession(),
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
  authorize: async (id: string): Promise<StaffResponse> => {
    const res = await api.post<StaffResponse>(`/staff/${id}/authorize`);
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
  checkIn: async (
    memberProfileId: string,
    options: { notes?: string; override?: boolean; overrideReason?: string } = {}
  ): Promise<CheckInResponse> => {
    const res = await api.post<CheckInResponse>('/check-ins', { memberProfileId, ...options });
    return res.data;
  },
  checkInByQr: async (
    qrPayload: string,
    options: { notes?: string; override?: boolean; overrideReason?: string } = {}
  ): Promise<CheckInResponse> => {
    const res = await api.post<CheckInResponse>('/check-ins/qr', { qrPayload, ...options });
    return res.data;
  },
  checkOut: async (checkInId: string): Promise<CheckInResponse> => {
    const res = await api.post<CheckInResponse>(`/check-ins/${checkInId}/checkout`);
    return res.data;
  },
  getActiveOnFloor: async (): Promise<CheckInResponse[]> => {
    const res = await api.get<CheckInResponse[]>('/check-ins/active');
    return res.data;
  },
  getToday: async (): Promise<CheckInResponse[]> => {
    const res = await api.get<CheckInResponse[]>('/check-ins/today');
    return res.data;
  },
  getRegister: async (date?: string): Promise<AttendanceRegisterResponse> => {
    const res = await api.get<AttendanceRegisterResponse>('/check-ins/register', {
      params: date ? { date } : undefined,
    });
    return res.data;
  },
  clockInTrainer: async (trainerId: string, notes?: string): Promise<TrainerRegisterEntry> => {
    const res = await api.post<TrainerRegisterEntry>(`/check-ins/trainers/${trainerId}`, { notes });
    return res.data;
  },
  clockOutTrainer: async (trainerId: string): Promise<TrainerRegisterEntry> => {
    const res = await api.post<TrainerRegisterEntry>(`/check-ins/trainers/${trainerId}/clock-out`);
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
  updatePlan: async (
    id: string,
    payload: {
      name: string;
      description: string;
      durationDays: number;
      price: number;
      isPopular?: boolean;
      isActive?: boolean;
    }
  ): Promise<MembershipPlan> => {
    const res = await api.put<MembershipPlan>(`/billing/plans/${id}`, payload);
    return res.data;
  },
  deactivatePlan: async (id: string): Promise<void> => {
    await api.delete(`/billing/plans/${id}`);
  },
  getPaymentOptions: async (): Promise<PaymentOptions> => {
    const res = await api.get<PaymentOptions>('/billing/payment-options');
    return res.data;
  },
  // M-Pesa STK push: sends a PIN prompt to the payer's phone
  sendMpesaPrompt: async (payload: {
    purpose: MpesaPaymentPurpose;
    planId: string;
    phone: string;
    memberProfileId?: string;
    subscriptionId?: string;
  }): Promise<MpesaPaymentStatusResponse> => {
    const res = await api.post<MpesaPaymentStatusResponse>('/billing/mpesa/stk-push', payload);
    return res.data;
  },
  getMpesaStatus: async (id: string): Promise<MpesaPaymentStatusResponse> => {
    const res = await api.get<MpesaPaymentStatusResponse>(`/billing/mpesa/requests/${id}`);
    return res.data;
  },
  getMpesaRequests: async (params?: { page?: number; size?: number }): Promise<PagedResponse<MpesaPaymentStatusResponse>> => {
    const res = await api.get<PagedResponse<MpesaPaymentStatusResponse>>('/billing/mpesa/requests', { params });
    return res.data;
  },
  recordPayment: async (payload: {
    memberProfileId: string;
    planId: string;
    amount?: number;
    /** CASH, or MPESA for a Paybill/Till payment already made (requires mpesaReceipt). */
    paymentMethod: 'CASH' | 'MPESA';
    mpesaReceipt?: string;
    notes?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/payments', payload);
    return res.data;
  },
  payWithCash: async (payload: {
    planId: string;
    memberProfileId?: string;
    notes?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/payments/cash', payload);
    return res.data;
  },
  payWithMpesa: async (payload: {
    planId: string;
    mpesaReceipt: string;
    phone?: string;
    memberProfileId?: string;
    notes?: string;
  }): Promise<PaymentResponse> => {
    const res = await api.post<PaymentResponse>('/billing/payments/mpesa', payload);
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
  /** Plan change paid in cash or via M-Pesa confirmation code. */
  upgradePlanWithCash: async (
    subscriptionId: string,
    payload: { newPlanId: string; paymentMethod?: 'CASH' | 'MPESA'; mpesaReceipt?: string }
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
  getMyQrPass: async (): Promise<QrPass> => {
    const res = await api.get<QrPass>('/members/my/qr-pass');
    return res.data;
  },
  getMyWaiver: async (): Promise<WaiverStatus> => {
    const res = await api.get<WaiverStatus>('/members/my/waiver');
    return res.data;
  },
  signMyWaiver: async (payload: {
    signedFullName: string;
    emergencyContactName?: string;
    emergencyContactPhone?: string;
    medicalConditions?: string;
    parqCleared: boolean;
    acceptedTerms: boolean;
  }): Promise<WaiverStatus> => {
    const res = await api.post<WaiverStatus>('/members/my/waiver', payload);
    return res.data;
  },
  updateMyProfile: async (payload: {
    phone?: string;
    dateOfBirth?: string;
    gender?: string;
    emergencyContactName?: string;
    emergencyContactPhone?: string;
  }): Promise<MemberDetailResponse> => {
    const res = await api.patch<MemberDetailResponse>('/members/my/profile', payload);
    return res.data;
  },
};

export const workoutApi = {
  getExercises: async (): Promise<Exercise[]> => {
    const res = await api.get<Exercise[]>('/workouts/exercises');
    return res.data;
  },
  createExercise: async (payload: {
    name: string;
    muscleGroup: string;
    equipment?: string;
    instructions?: string;
  }): Promise<Exercise> => {
    const res = await api.post<Exercise>('/workouts/exercises', payload);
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
  getWorkoutLogs: async (memberProfileId: string): Promise<WorkoutLog[]> => {
    const res = await api.get<WorkoutLog[]>(`/monitoring/workout-logs/member/${memberProfileId}`);
    return res.data;
  },
  logWorkout: async (payload: {
    memberProfileId: string;
    routineId?: string;
    loggedDate: string;
    durationMinutes?: number;
    notes?: string;
    items: WorkoutLogItem[];
  }): Promise<WorkoutLog> => {
    const res = await api.post<WorkoutLog>('/monitoring/workout-logs', payload);
    return res.data;
  },
  getWorkoutStats: async (memberProfileId: string): Promise<WorkoutStats> => {
    const res = await api.get<WorkoutStats>(`/monitoring/workout-stats/member/${memberProfileId}`);
    return res.data;
  },
};

export const dashboardApi = {
  getStats: async (): Promise<DashboardStats> => {
    const res = await api.get<DashboardStats>('/dashboard/stats');
    return res.data;
  },
  getAnalytics: async (): Promise<DashboardAnalytics> => {
    const res = await api.get<DashboardAnalytics>('/dashboard/analytics');
    return res.data;
  },
};

export const classApi = {
  getAllClasses: async (): Promise<GymClass[]> => {
    const res = await api.get<GymClass[]>('/classes');
    return res.data;
  },
  createClass: async (payload: {
    name: string;
    description?: string;
    category: string;
    defaultCapacity: number;
    defaultDurationMinutes: number;
  }): Promise<GymClass> => {
    const res = await api.post<GymClass>('/classes', payload);
    return res.data;
  },
  updateClass: async (
    id: string,
    payload: {
      name: string;
      description?: string;
      category: string;
      defaultCapacity: number;
      defaultDurationMinutes: number;
      active: boolean;
    }
  ): Promise<GymClass> => {
    const res = await api.put<GymClass>(`/classes/${id}`, payload);
    return res.data;
  },
  getUpcomingSchedules: async (from?: string, to?: string): Promise<ClassSchedule[]> => {
    const res = await api.get<ClassSchedule[]>('/classes/schedules', {
      params: { from, to },
    });
    return res.data;
  },
  createSchedule: async (payload: {
    gymClassId: string;
    trainerId: string;
    room?: string;
    startTime: string;
    endTime: string;
    capacity: number;
    repeatWeeks?: number;
  }): Promise<ClassSchedule> => {
    const res = await api.post<ClassSchedule>('/classes/schedules', payload);
    return res.data;
  },
  cancelSchedule: async (scheduleId: string): Promise<void> => {
    await api.post(`/classes/schedules/${scheduleId}/cancel`);
  },
  markAttendance: async (bookingId: string, attended = true): Promise<ClassAttendee> => {
    const res = await api.post<ClassAttendee>(`/classes/bookings/${bookingId}/attendance`, null, {
      params: { attended },
    });
    return res.data;
  },
  bookClass: async (scheduleId: string): Promise<BookClassResponse> => {
    const res = await api.post<BookClassResponse>(`/classes/schedules/${scheduleId}/book`);
    return res.data;
  },
  cancelBooking: async (bookingId: string): Promise<void> => {
    await api.post(`/classes/bookings/${bookingId}/cancel`);
  },
  getMyBookings: async (): Promise<ClassBooking[]> => {
    const res = await api.get<ClassBooking[]>('/classes/my-bookings');
    return res.data;
  },
  getScheduleRoster: async (scheduleId: string): Promise<ClassRoster> => {
    const res = await api.get<ClassRoster>(`/classes/schedules/${scheduleId}/roster`);
    return res.data;
  },
};

export const ptApi = {
  createPackage: async (payload: {
    memberProfileId: string;
    trainerId: string;
    packageName: string;
    totalSessions: number;
    pricePaid: number;
    paymentMethod?: 'CASH' | 'MPESA';
    mpesaReceipt?: string;
    expiresAt?: string;
  }): Promise<PtPackage> => {
    const res = await api.post<PtPackage>('/pt/packages', payload);
    return res.data;
  },
  getPackages: async (params?: { page?: number; size?: number }): Promise<PagedResponse<PtPackage>> => {
    const res = await api.get<PagedResponse<PtPackage>>('/pt/packages', { params });
    return res.data;
  },
  getMyPackages: async (): Promise<PtPackage[]> => {
    const res = await api.get<PtPackage[]>('/pt/packages/my');
    return res.data;
  },
  scheduleSession: async (payload: {
    ptPackageId: string;
    scheduledAt: string;
    durationMinutes?: number;
    notes?: string;
  }): Promise<PtSession> => {
    const res = await api.post<PtSession>('/pt/sessions', payload);
    return res.data;
  },
  getMySessions: async (): Promise<PtSession[]> => {
    const res = await api.get<PtSession[]>('/pt/sessions/my');
    return res.data;
  },
  updateSessionStatus: async (id: string, status: PtSessionStatus): Promise<PtSession> => {
    const res = await api.patch<PtSession>(`/pt/sessions/${id}/status`, null, { params: { status } });
    return res.data;
  },
};

export default api;
