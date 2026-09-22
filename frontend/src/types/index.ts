export type Role = 'ROLE_ADMIN' | 'ROLE_TRAINER' | 'ROLE_MEMBER';
export type UserStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED';
export type SubscriptionStatus = 'ACTIVE' | 'EXPIRING_SOON' | 'EXPIRED' | 'NO_PLAN';
export type PaymentMethod = 'CASH' | 'CARD' | 'BANK_TRANSFER';
export type MuscleGroup = 'CHEST' | 'BACK' | 'LEGS' | 'SHOULDERS' | 'ARMS' | 'CORE' | 'CARDIO';

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  fullName: string;
  phone?: string;
  role: Role;
  status: UserStatus;
  avatarUrl?: string;
  memberProfileId?: string;
}

export interface AuthResponse {
  token: string;
  user: User;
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
