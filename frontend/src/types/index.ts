export type Role = 'ROLE_SUPER_ADMIN' | 'ROLE_ADMIN' | 'ROLE_TRAINER' | 'ROLE_MEMBER';
export type UserStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED';
export type SubscriptionStatus = 'ACTIVE' | 'FROZEN' | 'PAST_DUE' | 'CANCELLED' | 'EXPIRED' | 'EXPIRING_SOON' | 'PENDING' | 'NO_PLAN';
export type PaymentMethod = 'CASH' | 'CARD' | 'BANK_TRANSFER' | 'STRIPE' | 'MPESA';
export type InvoiceStatus = 'PAID' | 'PENDING' | 'PAST_DUE' | 'VOID' | 'REFUNDED';
export type DunningStatus = 'SCHEDULED' | 'PROCESSING' | 'SUCCESSFUL' | 'FAILED' | 'EXHAUSTED';
export type MuscleGroup = 'CHEST' | 'BACK' | 'LEGS' | 'SHOULDERS' | 'ARMS' | 'CORE' | 'CARDIO';
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED';

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
  first: boolean;
}

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  fullName: string;
  phone?: string;
  role: Role;
  status: UserStatus;
  emailVerified?: boolean;
  avatarUrl?: string;
  memberProfileId?: string;
}

export interface BootstrapStatusResponse {
  bootstrapped: boolean;
  message: string;
}

export interface InvitationDetailsResponse {
  email: string;
  firstName: string;
  lastName: string;
  role: Role;
  expiresAt: string;
  valid: boolean;
  message: string;
}

export interface StaffResponse {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  fullName: string;
  phone?: string;
  role: Role;
  status: UserStatus;
  lastLoginAt?: string;
  createdAt: string;
}

export interface StaffInvitationResponse {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  role: Role;
  token: string;
  status: InvitationStatus;
  invitedByName: string;
  invitedByEmail: string;
  expiresAt: string;
  createdAt: string;
}

export interface InviteStaffRequest {
  email: string;
  firstName: string;
  lastName: string;
  role: Role;
}

export interface AuditLogResponse {
  id: string;
  timestamp: string;
  actorId?: string;
  actorEmail: string;
  actorRole: string;
  action: string;
  entityType: string;
  entityId?: string;
  details?: string;
  ipAddress?: string;
}

export interface AuthResponse {
  token: string;
  refreshToken: string;
  expiresIn: number;
  user: User;
}

export interface RefreshTokenResponse {
  token: string;
  refreshToken: string;
  expiresIn: number;
}

export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
}

export interface MemberDetailResponse {
  memberProfileId: string;
  userId: string;
  memberCode: string;
  firstName: string;
  lastName: string;
  fullName: string;
  email: string;
  phone?: string;
  avatarUrl?: string;
  dateOfBirth?: string;
  gender?: string;
  emergencyContactName?: string;
  emergencyContactPhone?: string;
  assignedTrainerId?: string;
  assignedTrainerName: string;
  joinDate: string;
  subscriptionStatus: SubscriptionStatus;
  currentPlanName: string;
  currentPlanEndDate?: string;
  daysRemaining: number;
  totalCheckIns: number;
}

export interface MemberSearchResponse {
  memberProfileId: string;
  userId: string;
  memberCode: string;
  fullName: string;
  phone?: string;
  email: string;
  avatarUrl?: string;
  subscriptionStatus: SubscriptionStatus;
  planName: string;
  planEndDate?: string;
  daysRemaining: number;
  assignedTrainerName: string;
  lastCheckIn?: string;
}

export interface CheckInResponse {
  id: string;
  memberProfileId: string;
  memberCode: string;
  memberName: string;
  phone?: string;
  checkInTime: string;
  checkedInBy: string;
  notes?: string;
}

export interface MembershipPlan {
  id: string;
  name: string;
  description: string;
  durationDays: number;
  price: number;
  isActive: boolean;
  isPopular: boolean;
}

export interface PaymentResponse {
  id: string;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  planName: string;
  amount: number;
  paymentMethod: PaymentMethod;
  invoiceNumber: string;
  paymentDate: string;
  recordedByName: string;
  notes?: string;
}

export interface Exercise {
  id: string;
  name: string;
  muscleGroup: MuscleGroup;
  equipment?: string;
  instructions?: string;
  videoUrl?: string;
}

export interface RoutineItem {
  id?: string;
  exerciseId: string;
  exerciseName?: string;
  muscleGroup?: MuscleGroup;
  sets: number;
  targetReps: number;
  targetWeightKg?: number;
  restSeconds?: number;
  orderIndex?: number;
}

export interface WorkoutRoutine {
  id: string;
  memberProfileId: string;
  memberName: string;
  trainerId?: string;
  trainerName?: string;
  title: string;
  dayOfWeek?: string;
  notes?: string;
  isActive: boolean;
  items: RoutineItem[];
}

export interface BodyMetric {
  id: string;
  memberProfileId: string;
  recordedDate: string;
  weightKg?: number;
  bodyFatPercentage?: number;
  chestCm?: number;
  waistCm?: number;
  hipsCm?: number;
  armsCm?: number;
  notes?: string;
}

export interface DashboardStats {
  totalMembers: number;
  activeSubscriptions: number;
  todayCheckIns: number;
  monthlyRevenue: number;
  expiringSoonCount: number;
}

export interface SubscriptionResponse {
  id: string;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  planId: string;
  planName: string;
  planPrice: number;
  startDate: string;
  endDate: string;
  status: SubscriptionStatus;
  autoRenew: boolean;
  billingCycle: string;
  freezeStartDate?: string;
  freezeEndDate?: string;
  freezeReason?: string;
  cancelAtPeriodEnd?: boolean;
  cancelledAt?: string;
  daysRemaining: number;
}

export interface InvoiceLineItemResponse {
  id: string;
  description: string;
  quantity: number;
  unitPrice: number;
  amount: number;
  isProratedCredit?: boolean;
}

export interface InvoiceResponse {
  id: string;
  invoiceNumber: string;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  planName: string;
  subtotal: number;
  discountAmount: number;
  taxAmount: number;
  totalAmount: number;
  currency: string;
  status: InvoiceStatus;
  issueDate: string;
  paidAt?: string;
  paymentMethod: string;
  lineItems: InvoiceLineItemResponse[];
}

export interface ProrationPreviewResponse {
  subscriptionId: string;
  currentPlanName: string;
  currentPlanPrice: number;
  remainingDays: number;
  dailyRate: number;
  unusedCredit: number;
  newPlanName: string;
  newPlanPrice: number;
  netChargeToday: number;
}

export interface HostedCheckoutResponse {
  sessionId: string;
  checkoutUrl: string;
  gateway: string;
  currency: string;
  amount: number;
  expiresAt: string;
  instructions?: string;
}

export interface DunningAttemptResponse {
  id: string;
  subscriptionId: string;
  memberName: string;
  memberEmail: string;
  planName: string;
  attemptNumber: number;
  maxAttempts: number;
  attemptDate: string;
  nextRetryDate?: string;
  status: DunningStatus;
  failureReason?: string;
}

export interface WebhookEventResponse {
  id: string;
  gateway: string;
  eventId: string;
  idempotencyKey?: string;
  eventType: string;
  payload: string;
  status: string;
  processedAt?: string;
  errorMessage?: string;
  createdAt: string;
}

