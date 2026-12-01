import React, { useState, useEffect } from 'react';
import { dashboardApi, billingApi, memberApi, staffApi, auditApi, webhookApi, checkInApi, getErrorMessage } from '../../api/client';
import { useToast } from '../../components/ui/Toast';
import {
  DashboardStats,
  MembershipPlan,
  PaymentResponse,
  MemberDetailResponse,
  StaffResponse,
  AuditLogResponse,
  SubscriptionResponse,
  InvoiceResponse,
  MpesaPaymentStatusResponse,
  WebhookEventResponse,
  ProrationPreviewResponse,
  AttendanceRegisterResponse,
  Role,
  UserStatus,
} from '../../types';
import { StatusBadge } from '../../components/Badge';
import { Avatar } from '../../components/ui/Avatar';
import { MpesaPayment } from '../../components/payments/MpesaPayment';
import { AnalyticsRetentionTab } from '../../components/admin/AnalyticsRetentionTab';
import { PtPackagesTab } from '../../components/admin/PtPackagesTab';
import { usePaymentOptions } from '../../hooks/usePaymentOptions';
import { formatCurrency, formatTime } from '../../utils/format';
import { useAuth } from '../../context/AuthContext';
import {
  Users,
  CheckCircle,
  DollarSign,
  AlertCircle,
  Plus,
  Receipt,
  Layers,
  ShieldCheck,
  FileText,
  ChevronLeft,
  ChevronRight,
  Search,
  Filter,
  Download,
  PauseCircle,
  PlayCircle,
  XCircle,
  TrendingUp,
  CreditCard,
  Radio,
  Clock,
  ArrowUpRight,
  Eye,
  Smartphone,
  ClipboardCheck,
  CheckSquare,
  Square,
  LogOut,
  Dumbbell,
} from 'lucide-react';

export const AdminDashboardPage: React.FC = () => {
  const { user } = useAuth();
  const toast = useToast();
  const [stats, setStats] = useState<DashboardStats | null>(null);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [activeTab, setActiveTab] = useState<'members' | 'register' | 'staff' | 'plans' | 'payments' | 'pt' | 'analytics' | 'audit'>('members');

  // Attendance register & value-for-money state
  const [registerData, setRegisterData] = useState<AttendanceRegisterResponse | null>(null);
  const [busyRegisterId, setBusyRegisterId] = useState<string | null>(null);

  // Members state
  const [members, setMembers] = useState<MemberDetailResponse[]>([]);
  const [memberPage, setMemberPage] = useState(0);
  const [memberTotalPages, setMemberTotalPages] = useState(1);
  const [memberTotalElements, setMemberTotalElements] = useState(0);
  const [memberSearch, setMemberSearch] = useState('');
  const [memberStatusFilter, setMemberStatusFilter] = useState('ALL');

  // Payments state
  const [payments, setPayments] = useState<PaymentResponse[]>([]);
  const [paymentPage, setPaymentPage] = useState(0);
  const [paymentTotalPages, setPaymentTotalPages] = useState(1);
  const [paymentTotalElements, setPaymentTotalElements] = useState(0);
  const [paymentSearch, setPaymentSearch] = useState('');

  // Staff state
  const [staffList, setStaffList] = useState<StaffResponse[]>([]);

  // Audit logs state
  const [auditLogs, setAuditLogs] = useState<AuditLogResponse[]>([]);
  const [auditPage, setAuditPage] = useState(0);
  const [auditTotalPages, setAuditTotalPages] = useState(1);
  const [auditTotalElements, setAuditTotalElements] = useState(0);
  const [auditActionFilter, setAuditActionFilter] = useState('');

  // Revenue Engine (Phase 2)
  const [revenueSubTab, setRevenueSubTab] = useState<'invoices' | 'subscriptions' | 'mpesa' | 'webhooks'>('invoices');
  const [invoices, setInvoices] = useState<InvoiceResponse[]>([]);
  const [invoicePage, setInvoicePage] = useState(0);
  const [invoiceTotalPages, setInvoiceTotalPages] = useState(1);
  const [invoiceTotalElements, setInvoiceTotalElements] = useState(0);
  const [invoiceSearch, setInvoiceSearch] = useState('');

  const [subscriptions, setSubscriptions] = useState<SubscriptionResponse[]>([]);
  const [subPage, setSubPage] = useState(0);
  const [subTotalPages, setSubTotalPages] = useState(1);
  const [subTotalElements, setSubTotalElements] = useState(0);

  const [mpesaRequests, setMpesaRequests] = useState<MpesaPaymentStatusResponse[]>([]);
  const paymentOptions = usePaymentOptions();
  const [webhookLogs, setWebhookLogs] = useState<WebhookEventResponse[]>([]);
  const [webhookPage, setWebhookPage] = useState(0);
  const [webhookTotalPages, setWebhookTotalPages] = useState(1);
  const [selectedWebhookPayload, setSelectedWebhookPayload] = useState<string | null>(null);

  // Revenue Modals
  const [isFreezeModalOpen, setIsFreezeModalOpen] = useState(false);
  const [subToFreeze, setSubToFreeze] = useState<SubscriptionResponse | null>(null);
  const [freezeReason, setFreezeReason] = useState('Medical recovery / injury');
  const [expectedResumeDays, setExpectedResumeDays] = useState(14);

  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);
  const [subToCancel, setSubToCancel] = useState<SubscriptionResponse | null>(null);
  const [cancelImmediately, setCancelImmediately] = useState(false);
  const [cancelReason, setCancelReason] = useState('Relocation');

  const [isUpgradeModalOpen, setIsUpgradeModalOpen] = useState(false);
  const [subToUpgrade, setSubToUpgrade] = useState<SubscriptionResponse | null>(null);
  const [upgradeTargetPlanId, setUpgradeTargetPlanId] = useState('');
  const [upgradeMethod, setUpgradeMethod] = useState<'CASH' | 'MPESA_CODE' | 'MPESA_PROMPT'>('CASH');
  const [upgradeMpesaCode, setUpgradeMpesaCode] = useState('');
  const [prorationPreview, setProrationPreview] = useState<ProrationPreviewResponse | null>(null);
  const [isProrationLoading, setIsProrationLoading] = useState(false);

  const [isPaymentModalOpen, setIsPaymentModalOpen] = useState(false);
  const [counterPaymentMemberId, setCounterPaymentMemberId] = useState('');
  const [counterPaymentPlanId, setCounterPaymentPlanId] = useState('');
  const [counterPaymentAmount, setCounterPaymentAmount] = useState(0);
  const [counterPaymentMethod, setCounterPaymentMethod] = useState<'CASH' | 'MPESA'>('CASH');
  const [counterMpesaCode, setCounterMpesaCode] = useState('');
  const [counterPaymentNotes, setCounterPaymentNotes] = useState('');

  // Super Admin plan creation / price setting state
  const [isPlanModalOpen, setIsPlanModalOpen] = useState(false);
  const [editingPlanId, setEditingPlanId] = useState<string | null>(null);
  const [newPlan, setNewPlan] = useState({
    name: '',
    description: '',
    durationDays: '',
    price: '',
    isPopular: false,
  });

  useEffect(() => {
    loadDashboardStats();
    loadPlans();
    loadStaff();
  }, []);

  useEffect(() => {
    if (activeTab === 'members') loadMembers();
    if (activeTab === 'register') loadRegister();
    if (activeTab === 'payments') {
      loadPayments();
      if (revenueSubTab === 'invoices') loadInvoices();
      if (revenueSubTab === 'subscriptions') loadSubscriptions();
      if (revenueSubTab === 'mpesa') loadMpesaRequests();
      if (revenueSubTab === 'webhooks') loadWebhooks();
    }
    if (activeTab === 'staff') loadStaff();
    if (activeTab === 'audit') loadAuditLogs();
  }, [activeTab, revenueSubTab, memberPage, memberStatusFilter, paymentPage, invoicePage, subPage, webhookPage, auditPage]);

  const loadRegister = async () => {
    try {
      const reg = await checkInApi.getRegister();
      setRegisterData(reg);
    } catch (err) {
      toast.error('Failed to load attendance register', getErrorMessage(err));
    }
  };

  const handleRegisterTrainerClockIn = async (trainerId: string, fullName: string) => {
    if (busyRegisterId) return;
    setBusyRegisterId(trainerId);
    try {
      await checkInApi.clockInTrainer(trainerId, 'Admin dashboard attendance register');
      toast.success('Trainer clocked in', `${fullName} ticked in on today's attendance register.`);
      loadRegister();
    } catch (err) {
      toast.error('Failed to clock in trainer', getErrorMessage(err));
    } finally {
      setBusyRegisterId(null);
    }
  };

  const handleRegisterTrainerClockOut = async (trainerId: string, fullName: string) => {
    if (busyRegisterId) return;
    setBusyRegisterId(trainerId);
    try {
      await checkInApi.clockOutTrainer(trainerId);
      toast.success('Trainer clocked out', `${fullName} clocked out for today.`);
      loadRegister();
    } catch (err) {
      toast.error('Failed to clock out trainer', getErrorMessage(err));
    } finally {
      setBusyRegisterId(null);
    }
  };

  const handleRegisterMemberCheckIn = async (memberProfileId: string, fullName: string) => {
    if (busyRegisterId) return;
    setBusyRegisterId(memberProfileId);
    try {
      await checkInApi.checkIn(memberProfileId, { notes: 'Admin attendance register tick' });
      toast.success('Member checked in', `${fullName} ticked in on today's attendance register.`);
      loadRegister();
      loadDashboardStats();
    } catch (err) {
      toast.error('Failed to check in member', getErrorMessage(err));
    } finally {
      setBusyRegisterId(null);
    }
  };

  const loadDashboardStats = async () => {
    try {
      const statsData = await dashboardApi.getStats();
      setStats(statsData);
    } catch (err) {
      toast.error('Failed to load stats', getErrorMessage(err));
    }
  };

  const loadPlans = async () => {
    try {
      const plansData = await billingApi.getPlans();
      setPlans(plansData);
    } catch (err) {
      toast.error('Failed to load plans', getErrorMessage(err));
    }
  };

  const loadMembers = async () => {
    try {
      const paged = await memberApi.getAll({
        page: memberPage,
        size: 10,
        search: memberSearch || undefined,
        status: memberStatusFilter !== 'ALL' ? memberStatusFilter : undefined,
      });
      setMembers(paged.content);
      setMemberTotalPages(paged.totalPages);
      setMemberTotalElements(paged.totalElements);
    } catch (err) {
      toast.error('Failed to load members', getErrorMessage(err));
    }
  };

  const loadPayments = async () => {
    try {
      const paged = await billingApi.getPayments({
        page: paymentPage,
        size: 10,
        search: paymentSearch || undefined,
      });
      setPayments(paged.content);
      setPaymentTotalPages(paged.totalPages);
      setPaymentTotalElements(paged.totalElements);
    } catch (err) {
      toast.error('Failed to load payments', getErrorMessage(err));
    }
  };

  const loadInvoices = async () => {
    try {
      const paged = await billingApi.getInvoices({
        page: invoicePage,
        size: 10,
        search: invoiceSearch || undefined,
      });
      setInvoices(paged.content);
      setInvoiceTotalPages(paged.totalPages);
      setInvoiceTotalElements(paged.totalElements);
    } catch (err) {
      toast.error('Failed to load invoices', getErrorMessage(err));
    }
  };

  const loadSubscriptions = async () => {
    try {
      const paged = await billingApi.getAllSubscriptions({
        page: subPage,
        size: 10,
      });
      setSubscriptions(paged.content);
      setSubTotalPages(paged.totalPages);
      setSubTotalElements(paged.totalElements);
    } catch (err) {
      toast.error('Failed to load subscriptions', getErrorMessage(err));
    }
  };

  const loadMpesaRequests = async () => {
    try {
      const data = await billingApi.getMpesaRequests({ page: 0, size: 50 });
      setMpesaRequests(data.content);
    } catch (err) {
      toast.error('Failed to load M-Pesa payments', getErrorMessage(err));
    }
  };


  const loadWebhooks = async () => {
    try {
      const paged = await webhookApi.getEvents({
        page: webhookPage,
        size: 15,
      });
      setWebhookLogs(paged.content);
      setWebhookTotalPages(paged.totalPages);
    } catch (err) {
      toast.error('Failed to load webhooks', getErrorMessage(err));
    }
  };

  const handleDownloadInvoicePdf = async (invoiceId: string, invoiceNumber: string) => {
    try {
      await billingApi.downloadInvoicePdf(invoiceId, invoiceNumber);
    } catch (err: any) {
      toast.error('Failed to download invoice PDF', getErrorMessage(err));
    }
  };

  const handleOpenFreezeModal = (sub: SubscriptionResponse) => {
    setSubToFreeze(sub);
    setFreezeReason('Medical recovery / vacation pause');
    setExpectedResumeDays(14);
    setIsFreezeModalOpen(true);
  };

  const handleFreezeSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subToFreeze) return;
    try {
      const resumeDate = new Date();
      resumeDate.setDate(resumeDate.getDate() + expectedResumeDays);
      await billingApi.freezeSubscription(subToFreeze.id, {
        freezeStartDate: new Date().toISOString().split('T')[0],
        expectedResumeDate: resumeDate.toISOString().split('T')[0],
        reason: freezeReason,
      });
      setIsFreezeModalOpen(false);
      toast.success('Subscription frozen', `Active days for ${subToFreeze.memberName} are preserved.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      toast.error('Failed to freeze subscription', getErrorMessage(err));
    }
  };

  const handleUnfreezeSubscription = async (sub: SubscriptionResponse) => {
    try {
      await billingApi.unfreezeSubscription(sub.id);
      toast.success('Subscription restored', `${sub.memberName}'s subscription is now ACTIVE.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      toast.error('Failed to unfreeze subscription', getErrorMessage(err));
    }
  };

  const handleOpenCancelModal = (sub: SubscriptionResponse) => {
    setSubToCancel(sub);
    setCancelImmediately(false);
    setCancelReason('Member requested cancellation');
    setIsCancelModalOpen(true);
  };

  const handleCancelSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subToCancel) return;
    try {
      await billingApi.cancelSubscription(subToCancel.id, {
        immediately: cancelImmediately,
        reason: cancelReason,
      });
      setIsCancelModalOpen(false);
      toast.success('Subscription cancelled', `Subscription for ${subToCancel.memberName} updated.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      toast.error('Failed to cancel subscription', getErrorMessage(err));
    }
  };

  const handleOpenUpgradeModal = async (sub: SubscriptionResponse) => {
    setSubToUpgrade(sub);
    const otherPlan = plans.find((p) => p.id !== sub.planId);
    const initialTargetId = otherPlan ? otherPlan.id : plans[0]?.id || '';
    setUpgradeTargetPlanId(initialTargetId);
    setUpgradeMethod('CASH');
    setUpgradeMpesaCode('');
    setIsUpgradeModalOpen(true);
    if (initialTargetId) {
      fetchProrationPreview(sub.id, initialTargetId);
    }
  };

  const fetchProrationPreview = async (subId: string, newPlanId: string) => {
    setIsProrationLoading(true);
    try {
      const prev = await billingApi.previewProration(subId, newPlanId);
      setProrationPreview(prev);
    } catch (err) {
      toast.error('Failed to preview proration', getErrorMessage(err));
    } finally {
      setIsProrationLoading(false);
    }
  };

  const handleUpgradeSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subToUpgrade || !upgradeTargetPlanId) return;
    try {
      const isMpesa = upgradeMethod === 'MPESA_CODE';
      await billingApi.upgradePlanWithCash(subToUpgrade.id, {
        newPlanId: upgradeTargetPlanId,
        paymentMethod: isMpesa ? 'MPESA' : 'CASH',
        mpesaReceipt: isMpesa ? upgradeMpesaCode.trim().toUpperCase() : undefined,
      });
      setIsUpgradeModalOpen(false);
      toast.success(
        'Subscription upgraded',
        `Plan changed for ${subToUpgrade.memberName}. ${isMpesa ? 'M-Pesa' : 'Cash'} payment recorded.`
      );
      loadSubscriptions();
      loadInvoices();
      loadDashboardStats();
    } catch (err: any) {
      toast.error('Failed to execute plan upgrade', getErrorMessage(err));
    }
  };

  const handleCheckMpesa = async (id: string) => {
    try {
      const res = await billingApi.getMpesaStatus(id);
      toast.info(`M-Pesa: ${res.status.toLowerCase()}`, res.message);
      loadMpesaRequests();
      if (res.status === 'SUCCESS') {
        loadSubscriptions();
        loadInvoices();
      }
    } catch (err) {
      toast.error('Could not check M-Pesa status', getErrorMessage(err));
    }
  };


  const handleOpenRecordPayment = async () => {
    let currentMembers = members;
    if (currentMembers.length === 0) {
      try {
        const paged = await memberApi.getAll({ page: 0, size: 50 });
        currentMembers = paged.content;
        setMembers(currentMembers);
      } catch {
        // Ignore
      }
    }
    if (currentMembers.length > 0) {
      setCounterPaymentMemberId(currentMembers[0].memberProfileId);
    }
    if (plans.length > 0) {
      setCounterPaymentPlanId(plans[0].id);
      setCounterPaymentAmount(plans[0].price);
    }
    setCounterPaymentMethod('CASH');
    setCounterMpesaCode('');
    setCounterPaymentNotes('');
    setIsPaymentModalOpen(true);
  };

  const handleRecordCounterPayment = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await billingApi.recordPayment({
        memberProfileId: counterPaymentMemberId,
        planId: counterPaymentPlanId,
        amount: counterPaymentAmount,
        paymentMethod: counterPaymentMethod,
        mpesaReceipt: counterPaymentMethod === 'MPESA' ? counterMpesaCode.trim().toUpperCase() : undefined,
        notes: counterPaymentNotes,
      });
      setIsPaymentModalOpen(false);
      toast.success('Payment recorded', 'Formal invoice generated.');
      loadPayments();
      loadInvoices();
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      toast.error('Failed to record payment', getErrorMessage(err));
    }
  };

  const loadStaff = async () => {
    try {
      const staffData = await staffApi.getAll();
      setStaffList(staffData);
    } catch (err) {
      toast.error('Failed to load staff data', getErrorMessage(err));
    }
  };

  const loadAuditLogs = async () => {
    try {
      const paged = await auditApi.getLogs({
        page: auditPage,
        size: 15,
        action: auditActionFilter || undefined,
      });
      setAuditLogs(paged.content);
      setAuditTotalPages(paged.totalPages);
      setAuditTotalElements(paged.totalElements);
    } catch (err) {
      toast.error('Failed to load audit logs', getErrorMessage(err));
    }
  };

  const handleMemberSearch = (e: React.FormEvent) => {
    e.preventDefault();
    setMemberPage(0);
    loadMembers();
  };

  const handlePaymentSearch = (e: React.FormEvent) => {
    e.preventDefault();
    setPaymentPage(0);
    loadPayments();
  };

  const handleInvoiceSearch = (e: React.FormEvent) => {
    e.preventDefault();
    setInvoicePage(0);
    loadInvoices();
  };

  const handleAuditFilter = (e: React.FormEvent) => {
    e.preventDefault();
    setAuditPage(0);
    loadAuditLogs();
  };

  const handleUpdateStaffRole = async (staffId: string, newRole: Role) => {
    try {
      await staffApi.updateRole(staffId, newRole);
      toast.success('Staff role updated');
      loadStaff();
    } catch (err: any) {
      toast.error('Failed to update staff role', getErrorMessage(err));
    }
  };

  const handleAuthorizeStaff = async (staffId: string, fullName: string, role: Role) => {
    try {
      await staffApi.authorize(staffId);
      const roleLabel = role === 'ROLE_ADMIN' ? 'Admin / Front Office' : 'Trainer';
      toast.success('Staff authorized', `${fullName} (${roleLabel}) is now ACTIVE.`);
      loadStaff();
    } catch (err: any) {
      toast.error('Failed to authorize staff account', getErrorMessage(err));
    }
  };

  const handleToggleStaffStatus = async (staffId: string, currentStatus: UserStatus) => {
    const newStatus: UserStatus = currentStatus === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    try {
      await staffApi.updateStatus(staffId, newStatus);
      toast.success(`Staff status updated to ${newStatus}`);
      loadStaff();
    } catch (err: any) {
      toast.error('Failed to update staff status', getErrorMessage(err));
    }
  };

  const handleOpenCreatePlan = () => {
    setEditingPlanId(null);
    setNewPlan({
      name: '',
      description: '',
      durationDays: '',
      price: '',
      isPopular: false,
    });
    setIsPlanModalOpen(true);
  };

  const handleOpenEditPlan = (plan: MembershipPlan) => {
    setEditingPlanId(plan.id);
    setNewPlan({
      name: plan.name,
      description: plan.description || '',
      durationDays: String(plan.durationDays),
      price: String(plan.price),
      isPopular: Boolean(plan.isPopular),
    });
    setIsPlanModalOpen(true);
  };

  const handleCreatePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    const durationDays = parseInt(newPlan.durationDays, 10);
    const price = parseFloat(newPlan.price);
    if (!durationDays || durationDays < 1 || !price || price < 1) {
      toast.error('Invalid plan details', 'Enter a valid duration in days and price in KES.');
      return;
    }
    try {
      if (editingPlanId) {
        await billingApi.updatePlan(editingPlanId, {
          name: newPlan.name.trim(),
          description: newPlan.description.trim(),
          durationDays,
          price,
          isPopular: newPlan.isPopular,
          isActive: true,
        });
        toast.success('Plan updated', `"${newPlan.name.trim()}" set to ${formatCurrency(price)}.`);
      } else {
        await billingApi.createPlan({
          name: newPlan.name.trim(),
          description: newPlan.description.trim(),
          durationDays,
          price,
          isPopular: newPlan.isPopular,
        });
        toast.success('Plan created', `"${newPlan.name.trim()}" created at ${formatCurrency(price)}.`);
      }
      setIsPlanModalOpen(false);
      setEditingPlanId(null);
      setNewPlan({
        name: '',
        description: '',
        durationDays: '',
        price: '',
        isPopular: false,
      });
      loadPlans();
      loadDashboardStats();
    } catch (err) {
      toast.error(editingPlanId ? 'Failed to update plan' : 'Failed to create plan', getErrorMessage(err));
    }
  };

  const handleDeactivatePlan = async (plan: MembershipPlan) => {
    try {
      await billingApi.deactivatePlan(plan.id);
      toast.success('Plan deactivated', `"${plan.name}" has been deactivated.`);
      loadPlans();
      loadDashboardStats();
    } catch (err) {
      toast.error('Failed to deactivate plan', getErrorMessage(err));
    }
  };

  const isSuperAdmin = user?.role === 'ROLE_SUPER_ADMIN';

  return (
    <div className="space-y-8">
      {/* Header */}
      <div>
        <h1 className="text-3xl font-extrabold text-white tracking-tight">Admin & Operations Dashboard</h1>
        <p className="text-slate-400 text-sm mt-1">
          Operational metrics, membership subscriptions, staff management, and audit logs
        </p>
      </div>

      {/* KPI Stats Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Total Members</span>
            <Users className="w-5 h-5 text-blue-400" />
          </div>
          <p className="text-2xl font-black text-white">{stats?.totalMembers ?? '-'}</p>
          <p className="text-[11px] text-slate-500 mt-1">Registered clients</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Active Plans</span>
            <CheckCircle className="w-5 h-5 text-emerald-400" />
          </div>
          <p className="text-2xl font-black text-emerald-400">{stats?.activeSubscriptions ?? '-'}</p>
          <p className="text-[11px] text-slate-500 mt-1">Valid subscriptions</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Today's Visits</span>
            <Users className="w-5 h-5 text-indigo-400" />
          </div>
          <p className="text-2xl font-black text-white">{stats?.todayCheckIns ?? '-'}</p>
          <p className="text-[11px] text-slate-500 mt-1">Front desk check-ins</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Month Revenue</span>
            <DollarSign className="w-5 h-5 text-cyan-400" />
          </div>
          <p className="text-2xl font-black text-cyan-400">
            {formatCurrency(stats?.monthlyRevenue ?? 0)}
          </p>
          <p className="text-[11px] text-slate-500 mt-1">Cash, card & transfers</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Expiring Soon</span>
            <AlertCircle className="w-5 h-5 text-amber-400" />
          </div>
          <p className="text-2xl font-black text-amber-400">{stats?.expiringSoonCount ?? '0'}</p>
          <p className="text-[11px] text-slate-500 mt-1">Within next 7 days</p>
        </div>
      </div>

      {/* Tabs */}
      <div className="flex border-b border-slate-800 space-x-6 overflow-x-auto pb-1">
        <button
          onClick={() => setActiveTab('members')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'members' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Users className="w-4 h-4" />
          <span>Member Directory ({memberTotalElements})</span>
        </button>

        <button
          onClick={() => setActiveTab('register')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'register' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <ClipboardCheck className="w-4 h-4 text-emerald-400" />
          <span>Attendance Register & Value</span>
        </button>

        <button
          onClick={() => setActiveTab('staff')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'staff' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <ShieldCheck className="w-4 h-4 text-purple-400" />
          <span>Staff & Authorizations ({staffList.length})</span>
          {staffList.some((s) => s.status === 'PENDING_APPROVAL') && (
            <span className="px-1.5 py-0.5 rounded-full bg-amber-500 text-slate-950 text-[10px] font-extrabold">
              {staffList.filter((s) => s.status === 'PENDING_APPROVAL').length}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveTab('plans')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'plans' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Layers className="w-4 h-4" />
          <span>Membership Tiers ({plans.length})</span>
        </button>

        <button
          onClick={() => setActiveTab('payments')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'payments' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Receipt className="w-4 h-4 text-emerald-400" />
          <span>Revenue & Subscriptions ({invoiceTotalElements})</span>
        </button>

        <button
          onClick={() => setActiveTab('pt')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'pt' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Dumbbell className="w-4 h-4 text-indigo-400" />
          <span>PT Packs</span>
        </button>

        <button
          onClick={() => setActiveTab('analytics')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'analytics' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <TrendingUp className="w-4 h-4 text-cyan-400" />
          <span>Retention & BI</span>
          {(stats?.atRiskMembersCount ?? 0) > 0 && (
            <span className="px-1.5 py-0.5 rounded-full bg-rose-500 text-white text-[10px] font-extrabold">
              {stats?.atRiskMembersCount}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveTab('audit')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'audit' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <FileText className="w-4 h-4 text-amber-400" />
          <span>Audit Log</span>
        </button>
      </div>

      {/* 1. MEMBER DIRECTORY (WITH PAGINATION & FILTERING) */}
      {activeTab === 'members' && (
        <div className="space-y-4">
          {/* Filter Bar */}
          <div className="flex flex-col sm:flex-row gap-3 justify-between items-stretch sm:items-center">
            <form onSubmit={handleMemberSearch} className="flex-1 max-w-md relative">
              <Search className="w-4 h-4 text-slate-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={memberSearch}
                onChange={(e) => setMemberSearch(e.target.value)}
                placeholder="Search by name, member code, email, or phone..."
                className="w-full pl-10 pr-4 py-2.5 bg-slate-900 border border-slate-800 rounded-xl text-white placeholder-slate-500 text-xs focus:outline-none focus:border-blue-500"
              />
            </form>

            <div className="flex items-center space-x-3">
              <div className="flex items-center space-x-2 bg-slate-900 border border-slate-800 px-3 py-1.5 rounded-xl">
                <Filter className="w-3.5 h-3.5 text-slate-400" />
                <select
                  value={memberStatusFilter}
                  onChange={(e) => {
                    setMemberStatusFilter(e.target.value);
                    setMemberPage(0);
                  }}
                  className="bg-transparent text-xs text-slate-300 font-semibold focus:outline-none"
                >
                  <option value="ALL">All Statuses</option>
                  <option value="ACTIVE">Active Plan</option>
                  <option value="EXPIRING_SOON">Expiring Soon</option>
                  <option value="EXPIRED">Expired</option>
                  <option value="NO_PLAN">No Plan</option>
                </select>
              </div>
            </div>
          </div>

          <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-slate-300">
                <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-4">Member</th>
                    <th className="p-4">Code</th>
                    <th className="p-4">Contact</th>
                    <th className="p-4">Status</th>
                    <th className="p-4">Current Plan</th>
                    <th className="p-4">Trainer</th>
                    <th className="p-4 text-center">Visits</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                  {members.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="p-8 text-center text-slate-500">
                        No members found matching your search.
                      </td>
                    </tr>
                  ) : (
                    members.map((m) => (
                      <tr key={m.memberProfileId} className="hover:bg-slate-900/40 transition-colors">
                        <td className="p-4 flex items-center space-x-3">
                          <Avatar name={m.fullName} src={m.avatarUrl} size="sm" />
                          <div>
                            <p className="font-bold text-white text-sm">{m.fullName}</p>
                            <p className="text-slate-500 text-[11px]">Joined {m.joinDate}</p>
                          </div>
                        </td>
                        <td className="p-4 font-mono text-blue-400">{m.memberCode}</td>
                        <td className="p-4">
                          <p>{m.phone || 'No phone'}</p>
                          <p className="text-slate-500 text-[11px]">{m.email}</p>
                        </td>
                        <td className="p-4">
                          <StatusBadge status={m.subscriptionStatus} />
                        </td>
                        <td className="p-4 text-slate-300">
                          {m.currentPlanName}
                          {m.currentPlanEndDate && (
                            <span className="block text-[10px] text-slate-500">Ends {m.currentPlanEndDate}</span>
                          )}
                        </td>
                        <td className="p-4 text-slate-300">{m.assignedTrainerName}</td>
                        <td className="p-4 text-center">
                          <span className="px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 font-bold">
                            {m.totalCheckIns}
                          </span>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination Controls */}
            <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
              <span>
                Page {memberPage + 1} of {Math.max(1, memberTotalPages)} ({memberTotalElements} total members)
              </span>
              <div className="flex items-center space-x-2">
                <button
                  disabled={memberPage === 0}
                  onClick={() => setMemberPage((prev) => Math.max(0, prev - 1))}
                  className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                >
                  <ChevronLeft className="w-3.5 h-3.5" />
                  <span>Previous</span>
                </button>
                <button
                  disabled={memberPage >= memberTotalPages - 1}
                  onClick={() => setMemberPage((prev) => prev + 1)}
                  className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                >
                  <span>Next</span>
                  <ChevronRight className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* 1B. ATTENDANCE REGISTER & VALUE FOR MONEY MONITOR */}
      {activeTab === 'register' && (
        <div className="space-y-6">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Register Date</p>
              <p className="text-xl font-extrabold text-white mt-1">{registerData?.date ?? 'Today'}</p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Trainers Present</p>
              <p className="text-xl font-extrabold text-emerald-400 mt-1">
                {registerData ? `${registerData.presentTrainers} / ${registerData.totalTrainers}` : '--'}
              </p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Members Present</p>
              <p className="text-xl font-extrabold text-blue-400 mt-1">
                {registerData ? `${registerData.presentMembers} / ${registerData.totalMembers}` : '--'}
              </p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Value-for-Money Tracking</p>
              <p className="text-xs text-slate-300 mt-1">
                Monitors trainer clock-ins, member attendance rate %, and effective KES cost per visit.
              </p>
            </div>
          </div>

          {/* Trainer Register */}
          <div className="glass-panel p-6 rounded-2xl border border-slate-800 space-y-4">
            <div>
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <ClipboardCheck className="w-4 h-4 text-emerald-400" />
                <span>Trainer Clock-In Register</span>
              </h3>
              <p className="text-xs text-slate-400">
                Daily shift attendance and monthly activity record for gym trainers.
              </p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs text-slate-300">
                <thead className="bg-slate-900/80 uppercase text-[11px] font-semibold text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-3">Tick</th>
                    <th className="p-3">Trainer</th>
                    <th className="p-3">Status</th>
                    <th className="p-3">Clock-In</th>
                    <th className="p-3">Clock-Out</th>
                    <th className="p-3">Monthly Days</th>
                    <th className="p-3">Assigned Clients</th>
                    <th className="p-3 text-right">{isSuperAdmin ? 'Shift Activity' : 'Action'}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {!registerData || registerData.trainers.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="p-6 text-center text-slate-500">
                        No trainers registered yet.
                      </td>
                    </tr>
                  ) : (
                    registerData.trainers.map((tr) => (
                      <tr key={tr.trainerId} className="hover:bg-slate-900/40">
                        <td className="p-3">
                          {tr.checkedInToday ? (
                            <CheckSquare className="w-5 h-5 text-emerald-400" />
                          ) : (
                            <Square className="w-5 h-5 text-slate-600" />
                          )}
                        </td>
                        <td className="p-3">
                          <p className="font-bold text-white">{tr.fullName}</p>
                          <p className="text-[11px] text-slate-400">{tr.email}</p>
                        </td>
                        <td className="p-3">
                          <StatusBadge status={tr.status} />
                        </td>
                        <td className="p-3 font-mono text-emerald-400">
                          {tr.checkInTime ? formatTime(tr.checkInTime) : '--'}
                        </td>
                        <td className="p-3 font-mono text-slate-300">
                          {tr.checkOutTime ? formatTime(tr.checkOutTime) : '--'}
                        </td>
                        <td className="p-3 font-bold text-white">{tr.monthlyClockIns} days</td>
                        <td className="p-3 text-slate-300">{tr.assignedMembersCount} members</td>
                        <td className="p-3 text-right">
                          {isSuperAdmin ? (
                            !tr.checkedInToday ? (
                              <span className="text-[11px] text-slate-500 font-medium">Not clocked in yet</span>
                            ) : !tr.checkOutTime ? (
                              <span className="text-[11px] text-emerald-400 font-semibold">On shift (Clocked in)</span>
                            ) : (
                              <span className="text-[11px] text-emerald-400 font-semibold">Completed shift</span>
                            )
                          ) : !tr.checkedInToday ? (
                            <button
                              type="button"
                              disabled={busyRegisterId === tr.trainerId || tr.status !== 'ACTIVE'}
                              onClick={() => handleRegisterTrainerClockIn(tr.trainerId, tr.fullName)}
                              className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                            >
                              <CheckSquare className="w-3.5 h-3.5" />
                              <span>Tick Clock-In</span>
                            </button>
                          ) : !tr.checkOutTime ? (
                            <button
                              type="button"
                              disabled={busyRegisterId === tr.trainerId}
                              onClick={() => handleRegisterTrainerClockOut(tr.trainerId, tr.fullName)}
                              className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-amber-300 border border-amber-500/30 font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                            >
                              <LogOut className="w-3.5 h-3.5" />
                              <span>Clock Out</span>
                            </button>
                          ) : (
                            <span className="text-[11px] text-emerald-400 font-semibold">Completed shift</span>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          {/* Member Register & Value for Money */}
          <div className="glass-panel p-6 rounded-2xl border border-slate-800 space-y-4">
            <div>
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <TrendingUp className="w-4 h-4 text-blue-400" />
                <span>Gym Members Attendance Register & Value-for-Money</span>
              </h3>
              <p className="text-xs text-slate-400">
                Daily member check-in log, attendance frequency, and effective cost per visit.
              </p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs text-slate-300">
                <thead className="bg-slate-900/80 uppercase text-[11px] font-semibold text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-3">Tick</th>
                    <th className="p-3">Member</th>
                    <th className="p-3">Plan & Status</th>
                    <th className="p-3">Clock-In Today</th>
                    <th className="p-3">Plan Visits</th>
                    <th className="p-3">Attendance Rate</th>
                    <th className="p-3">Value (Cost / Visit)</th>
                    <th className="p-3 text-right">{isSuperAdmin ? 'Attendance Activity' : 'Action'}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {!registerData || registerData.members.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="p-6 text-center text-slate-500">
                        No members registered yet.
                      </td>
                    </tr>
                  ) : (
                    registerData.members.map((m) => (
                      <tr key={m.memberProfileId} className="hover:bg-slate-900/40">
                        <td className="p-3">
                          {m.checkedInToday ? (
                            <CheckSquare className="w-5 h-5 text-emerald-400" />
                          ) : (
                            <Square className="w-5 h-5 text-slate-600" />
                          )}
                        </td>
                        <td className="p-3">
                          <p className="font-bold text-white">{m.fullName}</p>
                          <p className="text-[11px] text-slate-400 font-mono">{m.memberCode}</p>
                        </td>
                        <td className="p-3">
                          <div className="flex items-center gap-2">
                            <StatusBadge status={m.subscriptionStatus} />
                            <span className="text-slate-300">{m.planName}</span>
                          </div>
                        </td>
                        <td className="p-3 font-mono text-emerald-400">
                          {m.todayCheckInTime ? formatTime(m.todayCheckInTime) : '--'}
                        </td>
                        <td className="p-3 font-bold text-white">
                          {m.subscriptionCheckIns} visits{' '}
                          <span className="text-slate-500 font-normal">({m.totalCheckIns} total)</span>
                        </td>
                        <td className="p-3 font-semibold text-blue-400">{m.attendanceRatePercent}%</td>
                        <td className="p-3 font-semibold text-emerald-300">
                          {m.planPrice > 0 ? `${formatCurrency(m.costPerVisit)} / visit` : '--'}
                        </td>
                        <td className="p-3 text-right">
                          {isSuperAdmin ? (
                            m.checkedInToday ? (
                              <span className="text-[11px] text-emerald-400 font-semibold">Present today</span>
                            ) : (
                              <span className="text-[11px] text-slate-500 font-medium">Not checked in today</span>
                            )
                          ) : !m.checkedInToday ? (
                            <button
                              type="button"
                              disabled={busyRegisterId === m.memberProfileId || !m.accessGranted}
                              onClick={() => handleRegisterMemberCheckIn(m.memberProfileId, m.fullName)}
                              className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                            >
                              <CheckSquare className="w-3.5 h-3.5" />
                              <span>Tick In</span>
                            </button>
                          ) : (
                            <span className="text-[11px] text-emerald-400 font-semibold">Present today</span>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* 2. STAFF MANAGEMENT & ACCOUNT AUTHORIZATIONS */}
      {activeTab === 'staff' && (
        <div className="space-y-6">
          <div>
            <h3 className="text-base font-bold text-white">Gym Staff Roster & Account Authorizations</h3>
            <p className="text-xs text-slate-400 mt-0.5">
              Manage active staff accounts and pending role approvals.
            </p>
          </div>

          {staffList.some((s) => s.status === 'PENDING_APPROVAL') && (
            <div className="p-4 rounded-2xl bg-amber-500/10 border border-amber-500/30 space-y-3">
              <div className="flex items-center gap-2 text-amber-300 text-xs font-bold uppercase tracking-wider">
                <AlertCircle className="w-4 h-4" />
                <span>Pending Staff Authorizations</span>
              </div>
              <div className="space-y-2">
                {staffList
                  .filter((s) => s.status === 'PENDING_APPROVAL')
                  .map((s) => {
                    const canAuthorize =
                      (isSuperAdmin && s.role === 'ROLE_ADMIN') ||
                      (!isSuperAdmin && user?.role === 'ROLE_ADMIN' && s.role === 'ROLE_TRAINER');
                    return (
                      <div
                        key={s.id}
                        className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-3 rounded-xl bg-slate-900/80 border border-slate-800 text-xs"
                      >
                        <div>
                          <p className="font-bold text-white">
                            {s.fullName}{' '}
                            <span className="ml-2 px-2 py-0.5 rounded bg-blue-500/20 text-blue-300 font-mono text-[10px]">
                              {s.role === 'ROLE_ADMIN' ? 'ADMIN / FRONT OFFICE' : 'TRAINER'}
                            </span>
                          </p>
                          <p className="text-slate-400 text-[11px] mt-0.5">{s.email}</p>
                        </div>
                        <div>
                          {canAuthorize ? (
                            <button
                              type="button"
                              onClick={() => handleAuthorizeStaff(s.id, s.fullName, s.role)}
                              className="px-3.5 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-semibold shadow-lg shadow-emerald-600/20 inline-flex items-center gap-1.5"
                            >
                              <CheckCircle className="w-3.5 h-3.5" />
                              <span>Authorize {s.role === 'ROLE_ADMIN' ? 'Admin / Front Office' : 'Trainer'}</span>
                            </button>
                          ) : (
                            <span className="text-[11px] text-amber-300 font-medium">
                              {s.role === 'ROLE_ADMIN'
                                ? 'Authorized by Super Administrator only'
                                : 'Authorized by Admin / Front Office only'}
                            </span>
                          )}
                        </div>
                      </div>
                    );
                  })}
              </div>
            </div>
          )}

          {/* Active Staff Table */}
          <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-slate-300">
                <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-4">Staff Member</th>
                    <th className="p-4">Role</th>
                    <th className="p-4">Status</th>
                    <th className="p-4">Last Active</th>
                    <th className="p-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                  {staffList.map((s) => {
                    const canManage =
                      (isSuperAdmin && s.role === 'ROLE_ADMIN') ||
                      (!isSuperAdmin && user?.role === 'ROLE_ADMIN' && s.role === 'ROLE_TRAINER');
                    return (
                      <tr key={s.id} className="hover:bg-slate-900/40">
                        <td className="p-4 flex items-center space-x-3">
                          <div className="w-9 h-9 rounded-xl bg-slate-800 border border-slate-700 flex items-center justify-center font-bold text-blue-400">
                            {s.firstName[0]}
                            {s.lastName[0]}
                          </div>
                          <div>
                            <p className="font-bold text-white text-sm">{s.fullName}</p>
                            <p className="text-slate-500 text-[11px]">{s.email}</p>
                          </div>
                        </td>
                        <td className="p-4">
                          <span
                            className={`px-2.5 py-1 rounded-md text-[11px] font-bold ${
                              s.role === 'ROLE_SUPER_ADMIN'
                                ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                                : s.role === 'ROLE_ADMIN'
                                ? 'bg-purple-500/20 text-purple-300 border border-purple-500/30'
                                : 'bg-indigo-500/20 text-indigo-300 border border-indigo-500/30'
                            }`}
                          >
                            {s.role.replace('ROLE_', '')}
                          </span>
                        </td>
                        <td className="p-4">
                          <span
                            className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                              s.status === 'ACTIVE'
                                ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30'
                                : s.status === 'PENDING_APPROVAL'
                                ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                                : 'bg-rose-500/20 text-rose-400 border border-rose-500/30'
                            }`}
                          >
                            {s.status}
                          </span>
                        </td>
                        <td className="p-4 text-slate-400">
                          {s.lastLoginAt ? new Date(s.lastLoginAt).toLocaleString() : 'Never logged in'}
                        </td>
                        <td className="p-4 text-right space-x-2">
                          {s.status === 'PENDING_APPROVAL' && canManage && (
                            <button
                              onClick={() => handleAuthorizeStaff(s.id, s.fullName, s.role)}
                              className="px-2.5 py-1 rounded-lg text-[11px] font-semibold bg-emerald-600 hover:bg-emerald-500 text-white"
                            >
                              Authorize
                            </button>
                          )}
                          {s.role !== 'ROLE_SUPER_ADMIN' && s.status !== 'PENDING_APPROVAL' && canManage && (
                            <button
                              onClick={() => handleToggleStaffStatus(s.id, s.status)}
                              className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold border ${
                                s.status === 'ACTIVE'
                                  ? 'border-rose-500/30 text-rose-400 hover:bg-rose-500/10'
                                  : 'border-emerald-500/30 text-emerald-400 hover:bg-emerald-500/10'
                              }`}
                            >
                              {s.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                            </button>
                          )}
                          {s.role !== 'ROLE_SUPER_ADMIN' && !canManage && (
                            <span className="text-[11px] text-slate-500">
                              {s.role === 'ROLE_ADMIN'
                                ? 'Super Admin only'
                                : 'Admin / Front Office only'}
                            </span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* 3. MEMBERSHIP TIERS (SUPER ADMIN SETS MEMBERSHIP PRICES) */}
      {activeTab === 'plans' && (
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3">
            <div>
              <h3 className="text-base font-bold text-white">Gym Membership Plans & Pricing</h3>
              <p className="text-xs text-slate-400 mt-0.5">
                Active membership tiers and pricing available to gym members.
              </p>
            </div>
            {isSuperAdmin && (
              <button
                onClick={handleOpenCreatePlan}
                className="px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center space-x-1.5 shadow-lg shadow-blue-600/20 self-start sm:self-auto"
              >
                <Plus className="w-4 h-4" />
                <span>Create Plan & Set Price</span>
              </button>
            )}
          </div>

          {plans.length === 0 ? (
            <div className="glass-panel p-10 rounded-3xl border border-slate-800/80 text-center space-y-3">
              <Layers className="w-10 h-10 text-slate-600 mx-auto" />
              <p className="text-sm font-bold text-white">No membership plans configured yet</p>
              <p className="text-xs text-slate-400 max-w-md mx-auto">
                {isSuperAdmin
                  ? 'Click "Create Plan & Set Price" to publish gym membership tiers and prices so members can choose their favourable plan.'
                  : 'The Super Admin has not published any gym membership plans yet.'}
              </p>
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
              {plans.map((p) => (
                <div
                  key={p.id}
                  className={`glass-panel p-6 rounded-3xl border relative transition-all flex flex-col justify-between ${
                    p.isPopular ? 'border-blue-500/60 ring-1 ring-blue-500/30' : 'border-slate-800/80'
                  }`}
                >
                  {p.isPopular && (
                    <span className="absolute -top-3 right-6 bg-gradient-to-r from-blue-600 to-indigo-600 text-white text-[10px] font-extrabold uppercase tracking-wider px-3 py-1 rounded-full shadow-lg">
                      Best Value
                    </span>
                  )}
                  <div>
                    <h4 className="text-lg font-bold text-white">{p.name}</h4>
                    <p className="text-xs text-slate-400 mt-1 min-h-[32px]">{p.description}</p>
                    <div className="mt-4 pt-4 border-t border-slate-800/80 flex items-baseline space-x-1">
                      <span className="text-3xl font-extrabold text-white">{formatCurrency(p.price)}</span>
                      <span className="text-xs text-slate-400">/ {p.durationDays} days</span>
                    </div>
                  </div>
                  {isSuperAdmin && (
                    <div className="mt-4 pt-3 border-t border-slate-800/60 flex items-center justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => handleOpenEditPlan(p)}
                        className="px-3 py-1.5 rounded-lg bg-blue-600/15 hover:bg-blue-600/25 text-blue-400 border border-blue-500/30 text-xs font-semibold transition-colors"
                      >
                        Edit Price / Plan
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDeactivatePlan(p)}
                        className="px-2.5 py-1.5 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 border border-rose-500/20 text-xs font-semibold transition-colors"
                      >
                        Remove
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* 4. REVENUE ENGINE & SUBSCRIPTION LIFECYCLE */}
      {activeTab === 'payments' && (
        <div className="space-y-6">
          {/* Revenue Sub-Navigation & Actions */}
          <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-4 border-b border-slate-800 pb-4">
            <div className="flex flex-wrap items-center gap-2">
              <button
                onClick={() => setRevenueSubTab('invoices')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center space-x-2 ${
                  revenueSubTab === 'invoices'
                    ? 'bg-blue-600 text-white shadow-lg shadow-blue-600/25'
                    : 'bg-slate-900 border border-slate-800 text-slate-400 hover:text-white'
                }`}
              >
                <Receipt className="w-3.5 h-3.5" />
                <span>Invoices & Receipts ({invoiceTotalElements})</span>
              </button>

              <button
                onClick={() => setRevenueSubTab('subscriptions')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center space-x-2 ${
                  revenueSubTab === 'subscriptions'
                    ? 'bg-emerald-600 text-white shadow-lg shadow-emerald-600/25'
                    : 'bg-slate-900 border border-slate-800 text-slate-400 hover:text-white'
                }`}
              >
                <Layers className="w-3.5 h-3.5" />
                <span>Subscriptions ({subTotalElements})</span>
              </button>

              <button
                onClick={() => setRevenueSubTab('mpesa')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center space-x-2 ${
                  revenueSubTab === 'mpesa'
                    ? 'bg-emerald-600 text-white shadow-lg shadow-emerald-600/25'
                    : 'bg-slate-900 border border-slate-800 text-slate-400 hover:text-white'
                }`}
              >
                <Smartphone className="w-3.5 h-3.5" />
                <span>M-Pesa Payments</span>
              </button>

              <button
                onClick={() => setRevenueSubTab('webhooks')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center space-x-2 ${
                  revenueSubTab === 'webhooks'
                    ? 'bg-purple-600 text-white shadow-lg shadow-purple-600/25'
                    : 'bg-slate-900 border border-slate-800 text-slate-400 hover:text-white'
                }`}
              >
                <Radio className="w-3.5 h-3.5" />
                <span>M-Pesa Callbacks</span>
              </button>
            </div>

            <button
              onClick={handleOpenRecordPayment}
              className="px-4 py-2 bg-gradient-to-r from-emerald-600 to-teal-600 hover:from-emerald-500 hover:to-teal-500 text-white rounded-xl text-xs font-bold shadow-lg shadow-emerald-600/20 flex items-center space-x-2 self-start md:self-auto"
            >
              <Plus className="w-4 h-4" />
              <span>Record Counter Payment</span>
            </button>
          </div>

          {/* SUB-VIEW 1: INVOICES & OFFICIAL PDF RECEIPTS */}
          {revenueSubTab === 'invoices' && (
            <div className="space-y-4">
              <form onSubmit={handleInvoiceSearch} className="max-w-md relative">
                <Search className="w-4 h-4 text-slate-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={invoiceSearch}
                  onChange={(e) => setInvoiceSearch(e.target.value)}
                  placeholder="Search by invoice #, member name, or code..."
                  className="w-full pl-10 pr-4 py-2.5 bg-slate-900 border border-slate-800 rounded-xl text-white placeholder-slate-500 text-xs focus:outline-none focus:border-blue-500"
                />
              </form>

              <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-sm text-slate-300">
                    <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                      <tr>
                        <th className="p-4">Invoice #</th>
                        <th className="p-4">Member</th>
                        <th className="p-4">Plan / Items</th>
                        <th className="p-4">Amount</th>
                        <th className="p-4">Status</th>
                        <th className="p-4">Method</th>
                        <th className="p-4">Date</th>
                        <th className="p-4 text-right">Receipt / PDF</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                      {invoices.length === 0 ? (
                        <tr>
                          <td colSpan={8} className="p-8 text-center text-slate-500">
                            No invoices generated yet.
                          </td>
                        </tr>
                      ) : (
                        invoices.map((inv) => (
                          <tr key={inv.id} className="hover:bg-slate-900/40">
                            <td className="p-4 font-mono font-bold text-cyan-400">{inv.invoiceNumber}</td>
                            <td className="p-4 font-bold text-white">
                              {inv.memberName} <span className="text-slate-500 font-normal">({inv.memberCode})</span>
                            </td>
                            <td className="p-4 text-slate-300">
                              {inv.lineItems && inv.lineItems.length > 0 ? (
                                <div className="space-y-0.5">
                                  {inv.lineItems.map((li, idx) => (
                                    <div key={idx} className="flex items-center space-x-1.5 text-[11px]">
                                      <span className={li.isProratedCredit ? 'text-amber-400 font-medium' : 'text-slate-300'}>
                                        {li.description}
                                      </span>
                                    </div>
                                  ))}
                                </div>
                              ) : (
                                inv.planName
                              )}
                            </td>
                            <td className="p-4 font-bold text-emerald-400">
                              {formatCurrency(inv.totalAmount)}{' '}
                              <span className="text-[10px] text-slate-500 font-normal">{inv.currency}</span>
                            </td>
                            <td className="p-4">
                              <span
                                className={`px-2.5 py-1 rounded-full text-[10px] font-semibold tracking-wide border ${
                                  inv.status === 'PAID'
                                    ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                                    : inv.status === 'PAST_DUE'
                                    ? 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                                    : inv.status === 'PENDING'
                                    ? 'bg-blue-500/10 text-blue-400 border-blue-500/30'
                                    : 'bg-slate-800 text-slate-400 border-slate-700'
                                }`}
                              >
                                {inv.status}
                              </span>
                            </td>
                            <td className="p-4">
                              <span className="px-2 py-0.5 rounded-md bg-slate-800 text-slate-300 text-[10px] font-semibold">
                                {inv.paymentMethod}
                              </span>
                            </td>
                            <td className="p-4 text-slate-400">
                              {new Date(inv.issueDate || inv.paidAt || Date.now()).toLocaleDateString()}
                            </td>
                            <td className="p-4 text-right">
                              <button
                                onClick={() => handleDownloadInvoicePdf(inv.id, inv.invoiceNumber)}
                                className="px-3 py-1.5 bg-blue-600/10 hover:bg-blue-600/20 text-blue-400 border border-blue-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1.5 transition-colors"
                                title="Download Official Tax Invoice PDF"
                              >
                                <Download className="w-3.5 h-3.5" />
                                <span>PDF</span>
                              </button>
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>

                {/* Pagination Controls */}
                <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
                  <span>
                    Page {invoicePage + 1} of {Math.max(1, invoiceTotalPages)} ({invoiceTotalElements} total invoices)
                  </span>
                  <div className="flex items-center space-x-2">
                    <button
                      disabled={invoicePage === 0}
                      onClick={() => setInvoicePage((prev) => Math.max(0, prev - 1))}
                      className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                    >
                      <ChevronLeft className="w-3.5 h-3.5" />
                      <span>Previous</span>
                    </button>
                    <button
                      disabled={invoicePage >= invoiceTotalPages - 1}
                      onClick={() => setInvoicePage((prev) => prev + 1)}
                      className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                    >
                      <span>Next</span>
                      <ChevronRight className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* SUB-VIEW 2: SUBSCRIPTION LIFECYCLE MANAGEMENT */}
          {revenueSubTab === 'subscriptions' && (
            <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm text-slate-300">
                  <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                    <tr>
                      <th className="p-4">Member</th>
                      <th className="p-4">Plan Tier</th>
                      <th className="p-4">Current Period</th>
                      <th className="p-4">Auto-Renew</th>
                      <th className="p-4">Status</th>
                      <th className="p-4 text-right">Lifecycle Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                    {subscriptions.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="p-8 text-center text-slate-500">
                          No subscriptions recorded.
                        </td>
                      </tr>
                    ) : (
                      subscriptions.map((s) => (
                        <tr key={s.id} className="hover:bg-slate-900/40">
                          <td className="p-4 font-bold text-white">
                            {s.memberName} <span className="text-slate-500 font-normal">({s.memberCode})</span>
                          </td>
                          <td className="p-4">
                            <span className="font-semibold text-white">{s.planName}</span>
                            <span className="block text-[11px] text-slate-400">
                              {formatCurrency(s.planPrice)} / {s.billingCycle}
                            </span>
                          </td>
                          <td className="p-4 text-slate-300">
                            <div>
                              {s.startDate} to {s.endDate}
                            </div>
                            <span className="text-[11px] text-slate-500">
                              {s.status === 'FROZEN'
                                ? `Frozen (${s.freezeReason || 'Paused'})`
                                : `${s.daysRemaining} days remaining`}
                            </span>
                          </td>
                          <td className="p-4">
                            {s.autoRenew ? (
                              <span className="px-2 py-0.5 rounded-full bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 text-[10px] font-semibold">
                                Recurring
                              </span>
                            ) : (
                              <span className="px-2 py-0.5 rounded-full bg-slate-800 text-slate-400 text-[10px] font-semibold">
                                Manual Pass
                              </span>
                            )}
                          </td>
                          <td className="p-4">
                            <span
                              className={`px-2.5 py-1 rounded-full text-[10px] font-semibold tracking-wide border ${
                                s.status === 'ACTIVE'
                                  ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                                  : s.status === 'FROZEN'
                                  ? 'bg-sky-500/10 text-sky-400 border-sky-500/30'
                                  : s.status === 'PAST_DUE'
                                  ? 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                                  : s.status === 'CANCELLED'
                                  ? 'bg-red-500/10 text-red-400 border-red-500/30'
                                  : 'bg-slate-800 text-slate-500 border-slate-700'
                              }`}
                            >
                              {s.status}
                            </span>
                          </td>
                          <td className="p-4 text-right">
                            <div className="flex items-center justify-end space-x-1.5">
                              {s.status === 'FROZEN' ? (
                                <button
                                  onClick={() => handleUnfreezeSubscription(s)}
                                  className="px-2.5 py-1 bg-sky-500/10 hover:bg-sky-500/20 text-sky-400 border border-sky-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                                >
                                  <PlayCircle className="w-3.5 h-3.5" />
                                  <span>Resume</span>
                                </button>
                              ) : s.status === 'ACTIVE' ? (
                                <>
                                  <button
                                    onClick={() => handleOpenFreezeModal(s)}
                                    className="px-2.5 py-1 bg-sky-500/10 hover:bg-sky-500/20 text-sky-400 border border-sky-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                                    title="Freeze membership pass"
                                  >
                                    <PauseCircle className="w-3.5 h-3.5" />
                                    <span>Freeze</span>
                                  </button>
                                  <button
                                    onClick={() => handleOpenUpgradeModal(s)}
                                    className="px-2.5 py-1 bg-purple-500/10 hover:bg-purple-500/20 text-purple-400 border border-purple-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                                    title="Upgrade plan with proration calculation"
                                  >
                                    <TrendingUp className="w-3.5 h-3.5" />
                                    <span>Upgrade</span>
                                  </button>
                                  <button
                                    onClick={() => handleOpenCancelModal(s)}
                                    className="px-2.5 py-1 bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                                    title="Cancel subscription"
                                  >
                                    <XCircle className="w-3.5 h-3.5" />
                                    <span>Cancel</span>
                                  </button>
                                </>
                              ) : s.status === 'PAST_DUE' ? (
                                <button
                                  onClick={() => handleOpenCancelModal(s)}
                                  className="px-2.5 py-1 bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                                >
                                  <XCircle className="w-3.5 h-3.5" />
                                  <span>Cancel</span>
                                </button>
                              ) : null}
                            </div>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>

              {/* Pagination */}
              <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
                <span>
                  Page {subPage + 1} of {Math.max(1, subTotalPages)} ({subTotalElements} total subscriptions)
                </span>
                <div className="flex items-center space-x-2">
                  <button
                    disabled={subPage === 0}
                    onClick={() => setSubPage((prev) => Math.max(0, prev - 1))}
                    className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                  >
                    <ChevronLeft className="w-3.5 h-3.5" />
                    <span>Previous</span>
                  </button>
                  <button
                    disabled={subPage >= subTotalPages - 1}
                    onClick={() => setSubPage((prev) => prev + 1)}
                    className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                  >
                    <span>Next</span>
                    <ChevronRight className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* SUB-VIEW 3: DUNNING & RETRY ENGINE */}
          {revenueSubTab === 'mpesa' && (
            <div className="space-y-4">
              {paymentOptions && !paymentOptions.mpesa && (
                <div className="p-4 rounded-2xl bg-amber-500/5 border border-amber-500/20 text-amber-200 text-xs">
                  M-Pesa is not configured yet. Add your Daraja credentials to <code className="font-mono">backend/.env</code> and
                  restart the server; cash payments work in the meantime.
                </div>
              )}
              {paymentOptions?.mpesa && paymentOptions.mpesaEnvironment === 'sandbox' && (
                <div className="p-3 rounded-2xl bg-blue-500/5 border border-blue-500/20 text-blue-200 text-xs">
                  Using the Daraja <strong>sandbox</strong>: prompts are test transactions.
                </div>
              )}
              <div className="glass-panel rounded-3xl border border-slate-800 overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-900/80 text-slate-400 uppercase tracking-wider">
                    <tr>
                      <th className="p-4">Sent</th>
                      <th className="p-4">Member</th>
                      <th className="p-4">For</th>
                      <th className="p-4">Amount</th>
                      <th className="p-4">Phone</th>
                      <th className="p-4">Status</th>
                      <th className="p-4 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60">
                    {mpesaRequests.length === 0 ? (
                      <tr>
                        <td colSpan={7} className="p-8 text-center text-slate-500">
                          No M-Pesa prompts have been sent yet.
                        </td>
                      </tr>
                    ) : (
                      mpesaRequests.map((r) => (
                        <tr key={r.id ?? r.createdAt} className="hover:bg-slate-900/40">
                          <td className="p-4 text-slate-400 whitespace-nowrap">
                            {r.createdAt ? new Date(r.createdAt).toLocaleString([], { dateStyle: 'short', timeStyle: 'short' }) : ''}
                          </td>
                          <td className="p-4">
                            <p className="font-bold text-white">{r.memberName}</p>
                            <p className="text-slate-500 font-mono text-[11px]">{r.memberCode}</p>
                          </td>
                          <td className="p-4 text-slate-300">
                            {r.purpose === 'UPGRADE' ? 'Upgrade to ' : ''}
                            {r.planName}
                          </td>
                          <td className="p-4 font-bold text-white tabular-nums">{formatCurrency(r.amount)}</td>
                          <td className="p-4 font-mono text-slate-400">{r.phone}</td>
                          <td className="p-4">
                            <span
                              className={`px-2.5 py-1 rounded-full text-[10px] font-semibold border ${
                                r.status === 'SUCCESS'
                                  ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20'
                                  : r.status === 'PENDING'
                                    ? 'bg-amber-500/10 text-amber-300 border-amber-500/20'
                                    : 'bg-rose-500/10 text-rose-300 border-rose-500/20'
                              }`}
                            >
                              {r.status}
                            </span>
                            <p className="text-[11px] text-slate-500 mt-1 max-w-xs">
                              {r.mpesaReceipt ? `Ref ${r.mpesaReceipt}` : r.message}
                            </p>
                          </td>
                          <td className="p-4 text-right">
                            {r.status === 'PENDING' && r.id && (
                              <button
                                onClick={() => handleCheckMpesa(r.id!)}
                                className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 text-[11px] font-semibold"
                              >
                                Check status
                              </button>
                            )}
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {revenueSubTab === 'webhooks' && (
            <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
              <div className="p-4 border-b border-slate-800/80 bg-slate-900/50 flex items-center justify-between">
                <div>
                  <h4 className="text-sm font-bold text-white flex items-center space-x-2">
                    <Radio className="w-4 h-4 text-purple-400 animate-pulse" />
                    <span>Cryptographically Verified Ingestion Queue</span>
                  </h4>
                  <p className="text-xs text-slate-400 mt-0.5">
                    M-Pesa Daraja callbacks (only received when a public callback URL is configured). Every payment is still confirmed with Safaricom before activation.
                  </p>
                </div>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm text-slate-300">
                  <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                    <tr>
                      <th className="p-4">Gateway</th>
                      <th className="p-4">Event ID / Hash</th>
                      <th className="p-4">Type</th>
                      <th className="p-4">Status</th>
                      <th className="p-4">Timestamp</th>
                      <th className="p-4 text-right">Raw Payload</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                    {webhookLogs.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="p-8 text-center text-slate-500">
                          No webhook payloads logged yet.
                        </td>
                      </tr>
                    ) : (
                      webhookLogs.map((wh) => (
                        <tr key={wh.id} className="hover:bg-slate-900/40">
                          <td className="p-4">
                            <span
                              className="px-2 py-0.5 rounded-md text-[10px] font-bold bg-emerald-900/30 text-emerald-300 border border-emerald-700/50"
                            >
                              {wh.gateway}
                            </span>
                          </td>
                          <td className="p-4 font-mono text-cyan-400 max-w-[180px] truncate" title={wh.eventId}>
                            {wh.eventId}
                          </td>
                          <td className="p-4 font-mono text-slate-200">{wh.eventType}</td>
                          <td className="p-4">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                                wh.status === 'PROCESSED'
                                  ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/30'
                                  : wh.status === 'FAILED'
                                  ? 'bg-red-500/10 text-red-400 border border-red-500/30'
                                  : 'bg-blue-500/10 text-blue-400 border border-blue-500/30'
                              }`}
                            >
                              {wh.status}
                            </span>
                          </td>
                          <td className="p-4 text-slate-400">
                            {new Date(wh.createdAt).toLocaleString()}
                          </td>
                          <td className="p-4 text-right">
                            <button
                              onClick={() => setSelectedWebhookPayload(wh.payload)}
                              className="px-2.5 py-1 bg-slate-800 hover:bg-slate-700 text-slate-300 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                            >
                              <Eye className="w-3.5 h-3.5" />
                              <span>Inspect</span>
                            </button>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>

              {/* Webhook Pagination */}
              <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
                <span>
                  Page {webhookPage + 1} of {Math.max(1, webhookTotalPages)}
                </span>
                <div className="flex items-center space-x-2">
                  <button
                    disabled={webhookPage === 0}
                    onClick={() => setWebhookPage((prev) => Math.max(0, prev - 1))}
                    className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                  >
                    <ChevronLeft className="w-3.5 h-3.5" />
                    <span>Previous</span>
                  </button>
                  <button
                    disabled={webhookPage >= webhookTotalPages - 1}
                    onClick={() => setWebhookPage((prev) => prev + 1)}
                    className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                  >
                    <span>Next</span>
                    <ChevronRight className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {/* 5. AUDIT LOG (WHO CHANGED WHAT, WHEN) */}
      {activeTab === 'audit' && (
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-3 justify-between items-stretch sm:items-center">
            <form onSubmit={handleAuditFilter} className="flex-1 max-w-md relative">
              <Search className="w-4 h-4 text-slate-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={auditActionFilter}
                onChange={(e) => setAuditActionFilter(e.target.value)}
                placeholder="Filter by action (e.g. PAYMENT, STAFF, MEMBER)..."
                className="w-full pl-10 pr-4 py-2.5 bg-slate-900 border border-slate-800 rounded-xl text-white placeholder-slate-500 text-xs focus:outline-none focus:border-amber-500"
              />
            </form>
          </div>

          <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-slate-300">
                <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-4">Timestamp</th>
                    <th className="p-4">Actor</th>
                    <th className="p-4">Action</th>
                    <th className="p-4">Target Entity</th>
                    <th className="p-4">Details</th>
                    <th className="p-4">IP Address</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                  {auditLogs.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="p-8 text-center text-slate-500">
                        No audit events recorded.
                      </td>
                    </tr>
                  ) : (
                    auditLogs.map((log) => (
                      <tr key={log.id} className="hover:bg-slate-900/40">
                        <td className="p-4 font-mono text-[11px] text-slate-400 whitespace-nowrap">
                          {new Date(log.timestamp).toLocaleString()}
                        </td>
                        <td className="p-4">
                          <p className="font-bold text-white">{log.actorEmail}</p>
                          <span className="text-[10px] text-slate-400 font-mono">{log.actorRole}</span>
                        </td>
                        <td className="p-4">
                          <span
                            className={`px-2 py-0.5 rounded text-[10px] font-bold font-mono ${
                              log.action.includes('BOOTSTRAP') || log.action.includes('ROLE')
                                ? 'bg-purple-500/20 text-purple-300 border border-purple-500/30'
                                : log.action.includes('PAYMENT')
                                ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                                : log.action.includes('LOCKED') || log.action.includes('SUSPENDED')
                                ? 'bg-rose-500/20 text-rose-300 border border-rose-500/30'
                                : 'bg-blue-500/20 text-blue-300 border border-blue-500/30'
                            }`}
                          >
                            {log.action}
                          </span>
                        </td>
                        <td className="p-4 text-slate-300">
                          <span className="font-bold text-white">{log.entityType}</span>
                          {log.entityId && <span className="block text-[10px] text-slate-500 truncate max-w-[120px]">{log.entityId}</span>}
                        </td>
                        <td className="p-4 text-slate-300 max-w-xs">{log.details}</td>
                        <td className="p-4 font-mono text-slate-500 text-[11px]">{log.ipAddress || '127.0.0.1'}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination Controls */}
            <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
              <span>
                Page {auditPage + 1} of {Math.max(1, auditTotalPages)} ({auditTotalElements} total events)
              </span>
              <div className="flex items-center space-x-2">
                <button
                  disabled={auditPage === 0}
                  onClick={() => setAuditPage((prev) => Math.max(0, prev - 1))}
                  className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                >
                  <ChevronLeft className="w-3.5 h-3.5" />
                  <span>Previous</span>
                </button>
                <button
                  disabled={auditPage >= auditTotalPages - 1}
                  onClick={() => setAuditPage((prev) => prev + 1)}
                  className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                >
                  <span>Next</span>
                  <ChevronRight className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'pt' && <PtPackagesTab />}

      {activeTab === 'analytics' && <AnalyticsRetentionTab />}

      {/* CREATE / EDIT PLAN MODAL (SUPER ADMIN ONLY) */}
      {isPlanModalOpen && isSuperAdmin && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <h3 className="text-lg font-bold text-white mb-1">
              {editingPlanId ? 'Edit Membership Plan & Price' : 'Create Membership Tier & Price'}
            </h3>
            <p className="text-xs text-slate-400 mb-4">
              Plans and prices set here are immediately displayed on the Member Portal for members to choose.
            </p>
            <form onSubmit={handleCreatePlan} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Plan Name</label>
                <input
                  type="text"
                  required
                  value={newPlan.name}
                  onChange={(e) => setNewPlan({ ...newPlan, name: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  placeholder="e.g. Monthly Standard, Quarterly Pro, Annual Elite"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Description</label>
                <textarea
                  value={newPlan.description}
                  onChange={(e) => setNewPlan({ ...newPlan, description: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  rows={2}
                  placeholder="Describe what is included in this membership tier..."
                />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Duration (Days)</label>
                  <input
                    type="number"
                    min="1"
                    required
                    value={newPlan.durationDays}
                    onChange={(e) => setNewPlan({ ...newPlan, durationDays: e.target.value })}
                    placeholder="e.g. 30"
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Price (KES)</label>
                  <input
                    type="number"
                    step="1"
                    min="1"
                    required
                    value={newPlan.price}
                    onChange={(e) => setNewPlan({ ...newPlan, price: e.target.value })}
                    placeholder="Enter price in KES"
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  />
                </div>
              </div>
              <div className="flex items-center space-x-2">
                <input
                  type="checkbox"
                  id="isPopular"
                  checked={newPlan.isPopular}
                  onChange={(e) => setNewPlan({ ...newPlan, isPopular: e.target.checked })}
                  className="rounded border-slate-700 text-blue-600 focus:ring-0"
                />
                <label htmlFor="isPopular" className="text-xs text-slate-300">
                  Highlight as "Best Value" on Member Portal
                </label>
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setIsPlanModalOpen(false);
                    setEditingPlanId(null);
                  }}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/20"
                >
                  {editingPlanId ? 'Update Price & Plan' : 'Save Tier'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* 1. FREEZE SUBSCRIPTION MODAL */}
      {isFreezeModalOpen && subToFreeze && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-sky-400 mb-3">
              <PauseCircle className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Freeze Membership</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Freezing membership for <strong className="text-white">{subToFreeze.memberName}</strong> ({subToFreeze.planName}).
              Active days will be saved and the pass expiry extended automatically upon resume.
            </p>
            <form onSubmit={handleFreezeSubscription} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Duration to Freeze (Days)</label>
                <input
                  type="number"
                  min="1"
                  max="180"
                  required
                  value={expectedResumeDays}
                  onChange={(e) => setExpectedResumeDays(parseInt(e.target.value) || 14)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Reason for Freeze</label>
                <select
                  value={freezeReason}
                  onChange={(e) => setFreezeReason(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  <option value="Medical recovery / injury">Medical recovery / injury</option>
                  <option value="Travel / Vacation">Travel / Vacation</option>
                  <option value="Temporary relocation / work">Temporary relocation / work</option>
                  <option value="Personal emergency">Personal emergency</option>
                </select>
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsFreezeModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-sky-600 hover:bg-sky-500 text-white text-xs font-semibold shadow-lg shadow-sky-600/20"
                >
                  Confirm Freeze
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* 2. CANCEL SUBSCRIPTION MODAL */}
      {isCancelModalOpen && subToCancel && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-red-400 mb-3">
              <XCircle className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Cancel Subscription</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Cancelling subscription for <strong className="text-white">{subToCancel.memberName}</strong> ({subToCancel.planName}).
            </p>
            <form onSubmit={handleCancelSubscription} className="space-y-4">
              <div className="bg-slate-900/60 p-3 rounded-xl border border-slate-800">
                <label className="flex items-center space-x-3 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={cancelImmediately}
                    onChange={(e) => setCancelImmediately(e.target.checked)}
                    className="rounded border-slate-700 text-red-600 focus:ring-0"
                  />
                  <div>
                    <span className="text-xs font-semibold text-white block">Cancel Immediately</span>
                    <span className="text-[11px] text-slate-400 block">
                      {cancelImmediately
                        ? 'Revokes gym access immediately.'
                        : 'Retains access until current billing period ends on ' + subToCancel.endDate + '.'}
                    </span>
                  </div>
                </label>
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Cancellation Reason</label>
                <input
                  type="text"
                  required
                  value={cancelReason}
                  onChange={(e) => setCancelReason(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  placeholder="Relocation, cost, dissatisfaction, etc."
                />
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsCancelModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Keep Active
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-red-600 hover:bg-red-500 text-white text-xs font-semibold shadow-lg shadow-red-600/20"
                >
                  Confirm Cancellation
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* 3. UPGRADE & PRORATION MODAL */}
      {isUpgradeModalOpen && subToUpgrade && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-lg p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-purple-400 mb-3">
              <TrendingUp className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Upgrade Plan with Proration</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Select a new membership tier for <strong className="text-white">{subToUpgrade.memberName}</strong>.
              Remaining days from current plan are credited toward the new tier.
            </p>
            <form onSubmit={handleUpgradeSubscription} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Target Plan</label>
                <select
                  value={upgradeTargetPlanId}
                  onChange={(e) => {
                    setUpgradeTargetPlanId(e.target.value);
                    if (subToUpgrade && e.target.value) {
                      fetchProrationPreview(subToUpgrade.id, e.target.value);
                    }
                  }}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  {plans.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} — {formatCurrency(p.price)} ({p.durationDays} days)
                    </option>
                  ))}
                </select>
              </div>

              {/* Proration Preview Breakdown */}
              {isProrationLoading ? (
                <div className="p-4 bg-slate-900/60 rounded-xl border border-slate-800 text-center text-xs text-slate-400">
                  Calculating proration credit...
                </div>
              ) : prorationPreview ? (
                <div className="p-4 bg-slate-900/60 rounded-xl border border-slate-800 space-y-2 text-xs">
                  <div className="flex justify-between text-slate-400">
                    <span>Current Plan Credit ({prorationPreview.remainingDays} days unused @ {formatCurrency(prorationPreview.dailyRate)}/day):</span>
                    <span className="text-emerald-400 font-semibold">-{formatCurrency(prorationPreview.unusedCredit)}</span>
                  </div>
                  <div className="flex justify-between text-slate-400">
                    <span>New Plan Price ({prorationPreview.newPlanName}):</span>
                    <span className="text-white font-semibold">{formatCurrency(prorationPreview.newPlanPrice)}</span>
                  </div>
                  <div className="pt-2 border-t border-slate-800 flex justify-between font-bold text-sm">
                    <span className="text-white">Net Due Today:</span>
                    <span className="text-purple-400">{formatCurrency(prorationPreview.netChargeToday)}</span>
                  </div>
                </div>
              ) : null}

              <fieldset>
                <legend className="block text-xs font-semibold text-slate-300 uppercase mb-1">Payment Method</legend>
                <div className="grid grid-cols-2 gap-2" role="radiogroup">
                  <button
                    type="button"
                    role="radio"
                    aria-checked={upgradeMethod === 'CASH'}
                    onClick={() => setUpgradeMethod('CASH')}
                    className={`py-2 rounded-xl text-xs font-semibold border ${
                      upgradeMethod === 'CASH'
                        ? 'bg-purple-600 border-purple-500 text-white'
                        : 'bg-slate-900/80 border-slate-700 text-slate-400 hover:text-white'
                    }`}
                  >
                    Cash Payment
                  </button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked={upgradeMethod === 'MPESA_CODE' || upgradeMethod === 'MPESA_PROMPT'}
                    onClick={() => setUpgradeMethod(paymentOptions?.mpesa ? 'MPESA_PROMPT' : 'MPESA_CODE')}
                    className={`py-2 rounded-xl text-xs font-semibold border ${
                      upgradeMethod === 'MPESA_CODE' || upgradeMethod === 'MPESA_PROMPT'
                        ? 'bg-emerald-600 border-emerald-500 text-white'
                        : 'bg-slate-900/80 border-slate-700 text-slate-400 hover:text-white'
                    }`}
                  >
                    M-Pesa Payment
                  </button>
                </div>
              </fieldset>

              {upgradeMethod === 'MPESA_CODE' && prorationPreview && prorationPreview.netChargeToday > 0 && (
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">
                    M-Pesa Confirmation Code (10 chars)
                  </label>
                  <input
                    type="text"
                    required
                    maxLength={10}
                    pattern="[A-Za-z0-9]{10}"
                    value={upgradeMpesaCode}
                    onChange={(e) => setUpgradeMpesaCode(e.target.value.toUpperCase())}
                    placeholder="e.g. QKJ4ABC123"
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm font-mono tracking-widest"
                  />
                </div>
              )}

              {upgradeMethod === 'MPESA_PROMPT' && prorationPreview ? (
                <div className="space-y-3">
                  <MpesaPayment
                    key={upgradeTargetPlanId}
                    purpose="UPGRADE"
                    planId={upgradeTargetPlanId}
                    subscriptionId={subToUpgrade.id}
                    memberProfileId={subToUpgrade.memberProfileId}
                    amount={prorationPreview.netChargeToday}
                    payerLabel="the member"
                    onSuccess={() => {
                      toast.success('Subscription upgraded', `Plan changed for ${subToUpgrade.memberName}. M-Pesa payment received.`);
                      loadSubscriptions();
                      loadInvoices();
                      window.setTimeout(() => setIsUpgradeModalOpen(false), 1500);
                    }}
                    onCancel={() => setIsUpgradeModalOpen(false)}
                  />
                  <button
                    type="button"
                    onClick={() => setUpgradeMethod('MPESA_CODE')}
                    className="w-full text-center text-[11px] text-emerald-400 hover:text-emerald-300 font-semibold"
                  >
                    Already paid via M-Pesa? Enter confirmation code instead
                  </button>
                </div>
              ) : (
                <div className="flex space-x-3 pt-2">
                  <button
                    type="button"
                    onClick={() => setIsUpgradeModalOpen(false)}
                    className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    className="flex-1 py-2.5 rounded-xl bg-purple-600 hover:bg-purple-500 text-white text-xs font-semibold shadow-lg shadow-purple-600/20"
                  >
                    {upgradeMethod === 'MPESA_CODE' ? 'Record M-Pesa & Change Plan' : 'Record Cash & Change Plan'}
                  </button>
                </div>
              )}
            </form>
          </div>
        </div>
      )}

      {/* 4. RECORD COUNTER PAYMENT MODAL */}
      {isPaymentModalOpen && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-emerald-400 mb-3">
              <CreditCard className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Record Counter Payment</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Record in-person payment (Cash, Physical POS, or Wire) and immediately issue an official tax invoice and receipt.
            </p>
            <form onSubmit={handleRecordCounterPayment} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Select Member</label>
                <select
                  required
                  value={counterPaymentMemberId}
                  onChange={(e) => setCounterPaymentMemberId(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  <option value="" disabled>Select a member...</option>
                  {members.map((m) => (
                    <option key={m.memberProfileId} value={m.memberProfileId}>
                      {m.fullName} ({m.memberCode})
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Select Plan</label>
                <select
                  required
                  value={counterPaymentPlanId}
                  onChange={(e) => {
                    setCounterPaymentPlanId(e.target.value);
                    const selected = plans.find((p) => p.id === e.target.value);
                    if (selected) setCounterPaymentAmount(selected.price);
                  }}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  <option value="" disabled>Select a plan...</option>
                  {plans.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} — {formatCurrency(p.price)}
                    </option>
                  ))}
                </select>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Amount (KES)</label>
                  <input
                    type="number"
                    step="1"
                    min="0"
                    required
                    value={counterPaymentAmount}
                    onChange={(e) => setCounterPaymentAmount(parseFloat(e.target.value) || 0)}
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Method</label>
                  <select
                    value={counterPaymentMethod}
                    onChange={(e) => setCounterPaymentMethod(e.target.value as 'CASH' | 'MPESA')}
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  >
                    <option value="CASH">Cash</option>
                    <option value="MPESA">M-Pesa (already paid to Paybill/Till)</option>
                  </select>
                </div>
              </div>
              {counterPaymentMethod === 'MPESA' && (
                <div>
                  <label htmlFor="counter-mpesa-code" className="block text-xs font-semibold text-slate-300 uppercase mb-1">
                    M-Pesa confirmation code
                  </label>
                  <input
                    id="counter-mpesa-code"
                    required
                    value={counterMpesaCode}
                    onChange={(e) => setCounterMpesaCode(e.target.value.toUpperCase())}
                    maxLength={10}
                    pattern="[A-Za-z0-9]{10}"
                    title="10 letters/digits from the M-Pesa SMS, e.g. QKJ4ABC123"
                    autoComplete="off"
                    placeholder="e.g. QKJ4ABC123"
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm font-mono tracking-widest"
                  />
                </div>
              )}
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Notes / Reference (Optional)</label>
                <input
                  type="text"
                  value={counterPaymentNotes}
                  onChange={(e) => setCounterPaymentNotes(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  placeholder="Anything staff should know about this payment"
                />
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsPaymentModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold shadow-lg shadow-emerald-600/20"
                >
                  Record & Issue Invoice
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* 5. WEBHOOK PAYLOAD INSPECTOR MODAL */}
      {selectedWebhookPayload !== null && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-2xl p-6 rounded-3xl border border-slate-800 shadow-2xl space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-bold text-white flex items-center space-x-2">
                <Radio className="w-4 h-4 text-purple-400" />
                <span>Raw Webhook Payload</span>
              </h3>
              <button
                onClick={() => setSelectedWebhookPayload(null)}
                className="text-slate-400 hover:text-white text-xs font-semibold px-2 py-1 bg-slate-800 rounded-lg"
              >
                Close
              </button>
            </div>
            <div className="bg-slate-950 p-4 rounded-xl border border-slate-800 overflow-x-auto max-h-96">
              <pre className="text-[11px] font-mono text-emerald-400">
                {(() => {
                  try {
                    return JSON.stringify(JSON.parse(selectedWebhookPayload), null, 2);
                  } catch {
                    return selectedWebhookPayload;
                  }
                })()}
              </pre>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
