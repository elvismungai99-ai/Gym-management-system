export type Role = 'ROLE_SUPER_ADMIN' | 'ROLE_ADMIN' | 'ROLE_TRAINER' | 'ROLE_MEMBER';
export type UserStatus = 'ACTIVE' | 'PENDING_APPROVAL' | 'INACTIVE' | 'SUSPENDED';
export type SubscriptionStatus = 'ACTIVE' | 'FROZEN' | 'PAST_DUE' | 'CANCELLED' | 'EXPIRED' | 'EXPIRING_SOON' | 'PENDING' | 'NOT_STARTED' | 'NO_PLAN';
/** New payments are CASH or MPESA; other values only appear on historical records. */
export type PaymentMethod = 'CASH' | 'MPESA' | 'CARD' | 'BANK_TRANSFER' | 'STRIPE';
export type InvoiceStatus = 'PAID' | 'PENDING' | 'PAST_DUE' | 'VOID' | 'REFUNDED';
export type MpesaPaymentStatus = 'PENDING' | 'SUCCESS' | 'FAILED' | 'CANCELLED' | 'TIMEOUT' | 'EXPIRED';
export type MpesaPaymentPurpose = 'MEMBERSHIP' | 'UPGRADE';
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
  /** Delivered as an HttpOnly cookie for browsers; never present in the JSON body. */
  refreshToken?: string | null;
  expiresIn: number;
  user: User;
}

export interface RefreshTokenResponse {
  token: string;
  refreshToken?: string | null;
  expiresIn: number;
}

export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
  /** Machine-readable business error, e.g. CHECK_IN_DENIED, DUPLICATE_CHECK_IN, VALIDATION_FAILED. */
  code?: string;
  details?: Record<string, unknown>;
}

export interface CheckInDeniedDetails {
  subscriptionStatus: SubscriptionStatus;
  memberName: string;
  memberCode: string;
  planName?: string;
  canOverride: boolean;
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
  waiverSigned?: boolean;
}

export interface WaiverStatus {
  signed: boolean;
  currentVersion: string;
  signedFullName?: string;
  emergencyContactName?: string;
  emergencyContactPhone?: string;
  medicalConditions?: string;
  parqCleared: boolean;
  signedAt?: string;
}

export interface QrPass {
  memberCode: string;
  fullName: string;
  qrPayload: string;
  expiresAtEpochSeconds: number;
  subscriptionStatus: SubscriptionStatus;
  planName: string;
  waiverSigned: boolean;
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
  /** True when the member may enter without a manager override. */
  accessGranted: boolean;
  waiverSigned?: boolean;
}

export interface CheckInResponse {
  id: string;
  memberProfileId: string;
  memberCode: string;
  memberName: string;
  phone?: string;
  checkInTime: string;
  checkOutTime?: string;
  checkedInBy: string;
  notes?: string;
  accessOverride?: boolean;
  overrideReason?: string;
  subscriptionStatus?: SubscriptionStatus;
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
  currentFloorOccupancy?: number;
  atRiskMembersCount?: number;
}

export interface WorkoutLogItem {
  exerciseId: string;
  exerciseName?: string;
  setNumber: number;
  completedReps: number;
  actualWeightKg?: number;
}

export interface WorkoutLog {
  id: string;
  memberProfileId: string;
  routineId?: string;
  routineTitle: string;
  loggedDate: string;
  durationMinutes?: number;
  notes?: string;
  items: WorkoutLogItem[];
}

export interface PersonalRecord {
  exerciseName: string;
  maxWeightKg: number;
  repsAtMax: number;
  achievedDate: string;
}

export interface WorkoutStats {
  totalWorkouts: number;
  currentStreakDays: number;
  longestStreakDays: number;
  totalVolumeKg: number;
  totalCheckIns: number;
  personalRecords: PersonalRecord[];
}

export interface MonthlyRevenuePoint {
  month: string;
  membershipRevenue: number;
  totalRevenue: number;
}

export interface PeakHourPoint {
  hour: number;
  label: string;
  checkIns: number;
}

export interface PlanBreakdownPoint {
  planName: string;
  activeCount: number;
}

export interface AtRiskMember {
  memberProfileId: string;
  memberCode: string;
  fullName: string;
  email: string;
  phone?: string;
  planName: string;
  planEndDate: string;
  lastCheckIn?: string;
  daysInactive: number;
}

export interface DashboardAnalytics {
  currentFloorOccupancy: number;
  atRiskMembersCount: number;
  revenueTrend: MonthlyRevenuePoint[];
  peakHours: PeakHourPoint[];
  planBreakdown: PlanBreakdownPoint[];
  atRiskMembers: AtRiskMember[];
}

export type PtPackageStatus = 'ACTIVE' | 'EXHAUSTED' | 'EXPIRED' | 'CANCELLED';
export type PtSessionStatus = 'SCHEDULED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export interface PtPackage {
  id: string;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  trainerId: string;
  trainerName: string;
  packageName: string;
  totalSessions: number;
  remainingSessions: number;
  pricePaid: number;
  currency: string;
  paymentMethod: PaymentMethod;
  status: PtPackageStatus;
  expiresAt?: string;
  createdAt: string;
}

export interface PtSession {
  id: string;
  ptPackageId: string;
  packageName: string;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  trainerId: string;
  trainerName: string;
  scheduledAt: string;
  durationMinutes: number;
  status: PtSessionStatus;
  notes?: string;
  completedAt?: string;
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

export interface PaymentOptions {
  cash: boolean;
  /** True once Daraja credentials are configured on the server. */
  mpesa: boolean;
  mpesaEnvironment?: 'sandbox' | 'production' | null;
  currency: string;
}

export interface MpesaPaymentStatusResponse {
  /** Null when an upgrade needed no payment and was applied immediately. */
  id: string | null;
  status: MpesaPaymentStatus;
  purpose: MpesaPaymentPurpose;
  memberProfileId: string;
  memberName: string;
  memberCode: string;
  planName?: string;
  amount: number;
  /** Masked, e.g. 2547****5678 */
  phone?: string;
  mpesaReceipt?: string;
  message: string;
  resultCode?: number;
  invoiceNumber?: string;
  createdAt?: string;
  completedAt?: string;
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

export interface TrainerRegisterEntry {
  trainerId: string;
  fullName: string;
  email: string;
  phone?: string;
  status: UserStatus;
  checkedInToday: boolean;
  checkInId?: string;
  checkInTime?: string;
  checkOutTime?: string;
  checkedInBy?: string;
  notes?: string;
  monthlyClockIns: number;
  assignedMembersCount: number;
}

export interface MemberRegisterEntry {
  memberProfileId: string;
  userId: string;
  memberCode: string;
  fullName: string;
  email: string;
  phone?: string;
  assignedTrainerName: string;
  subscriptionStatus: SubscriptionStatus;
  planName: string;
  planPrice: number;
  planEndDate?: string;
  daysRemaining: number;
  accessGranted: boolean;
  checkedInToday: boolean;
  todayCheckInTime?: string;
  checkedInBy?: string;
  subscriptionCheckIns: number;
  totalCheckIns: number;
  attendanceRatePercent: number;
  costPerVisit: number;
}

export interface AttendanceRegisterResponse {
  date: string;
  totalTrainers: number;
  presentTrainers: number;
  totalMembers: number;
  presentMembers: number;
  trainers: TrainerRegisterEntry[];
  members: MemberRegisterEntry[];
}

export type ClassStatus = 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED';
export type BookingStatus = 'CONFIRMED' | 'WAITLISTED' | 'CANCELLED' | 'ATTENDED';

export interface GymClass {
  id: string;
  name: string;
  description?: string;
  category: string;
  defaultCapacity: number;
  defaultDurationMinutes: number;
  active: boolean;
}

export interface ClassSchedule {
  id: string;
  gymClassId: string;
  className: string;
  classCategory: string;
  trainerId: string;
  trainerName: string;
  room: string;
  startTime: string;
  endTime: string;
  capacity: number;
  confirmedCount: number;
  attendedCount?: number;
  availableSpots: number;
  waitlistCount: number;
  status: ClassStatus;
  userBookingStatus?: BookingStatus;
  userWaitlistPosition?: number;
}

export interface BookClassResponse {
  bookingId: string;
  scheduleId: string;
  className: string;
  status: BookingStatus;
  waitlistPosition?: number;
  message: string;
}

export interface ClassBooking {
  bookingId: string;
  scheduleId: string;
  className: string;
  classCategory: string;
  trainerName: string;
  room: string;
  startTime: string;
  endTime: string;
  status: BookingStatus;
  waitlistPosition?: number;
  bookedAt: string;
}

export interface ClassAttendee {
  bookingId: string;
  memberProfileId: string;
  memberCode: string;
  memberName: string;
  phone?: string;
  bookedAt: string;
  waitlistPosition?: number;
  status?: BookingStatus;
}

export interface ClassRoster {
  scheduleId: string;
  className: string;
  trainerName: string;
  room: string;
  startTime: string;
  endTime: string;
  capacity: number;
  confirmedAttendees: ClassAttendee[];
  waitlistAttendees: ClassAttendee[];
}



