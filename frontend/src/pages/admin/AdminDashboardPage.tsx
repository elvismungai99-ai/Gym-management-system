import React, { useState, useEffect } from 'react';
import { dashboardApi, billingApi, memberApi, staffApi, auditApi, webhookApi, getErrorMessage } from '../../api/client';
import { useToast } from '../../components/ui/Toast';
import { useConfirm } from '../../components/ui/ConfirmDialog';
import {
  DashboardStats,
  MembershipPlan,
  PaymentResponse,
  MemberDetailResponse,
  StaffResponse,
  StaffInvitationResponse,
  AuditLogResponse,
  SubscriptionResponse,
  InvoiceResponse,
  MpesaPaymentStatusResponse,
  WebhookEventResponse,
  ProrationPreviewResponse,
  Role,
  UserStatus,
} from '../../types';
import { StatusBadge } from '../../components/Badge';
import { Avatar } from '../../components/ui/Avatar';
import { MpesaPayment } from '../../components/payments/MpesaPayment';
import { usePaymentOptions } from '../../hooks/usePaymentOptions';
import { formatCurrency } from '../../utils/format';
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
  UserPlus,
  FileText,
  RefreshCw,
  Trash2,
  Copy,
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
} from 'lucide-react';

export const AdminDashboardPage: React.FC = () => {
  const { user } = useAuth();
  const toast = useToast();
  const confirm = useConfirm();
  const [stats, setStats] = useState<DashboardStats | null>(null);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [activeTab, setActiveTab] = useState<'members' | 'staff' | 'plans' | 'payments' | 'audit'>('members');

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
  const [invitations, setInvitations] = useState<StaffInvitationResponse[]>([]);
  const [isInviteModalOpen, setIsInviteModalOpen] = useState(false);
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteFirstName, setInviteFirstName] = useState('');
  const [inviteLastName, setInviteLastName] = useState('');
  const [inviteRole, setInviteRole] = useState<Role>('ROLE_TRAINER');
  const [copiedToken, setCopiedToken] = useState<string | null>(null);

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
  const [upgradeMethod, setUpgradeMethod] = useState<'CASH' | 'MPESA'>('CASH');
  const [prorationPreview, setProrationPreview] = useState<ProrationPreviewResponse | null>(null);
  const [isProrationLoading, setIsProrationLoading] = useState(false);

  const [isPaymentModalOpen, setIsPaymentModalOpen] = useState(false);
  const [counterPaymentMemberId, setCounterPaymentMemberId] = useState('');
  const [counterPaymentPlanId, setCounterPaymentPlanId] = useState('');
  const [counterPaymentAmount, setCounterPaymentAmount] = useState(0);
  const [counterPaymentMethod, setCounterPaymentMethod] = useState<'CASH' | 'MPESA'>('CASH');
  const [counterMpesaCode, setCounterMpesaCode] = useState('');
  const [counterPaymentNotes, setCounterPaymentNotes] = useState('');

  // Feedback states
  const [actionMessage, setActionMessage] = useState('');
  const [actionError, setActionError] = useState('');

  // Plan creation state
  const [isPlanModalOpen, setIsPlanModalOpen] = useState(false);
  const [newPlan, setNewPlan] = useState({
    name: '',
    description: '',
    durationDays: 30,
    price: 49.99,
    isPopular: false,
  });

  useEffect(() => {
    loadDashboardStats();
    loadPlans();
  }, []);

  useEffect(() => {
    if (activeTab === 'members') loadMembers();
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
      setActionMessage(`Downloaded official PDF for Invoice ${invoiceNumber}`);
    } catch (err: any) {
      setActionError('Failed to generate or download invoice PDF.');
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
      setActionMessage(`Subscription for ${subToFreeze.memberName} has been frozen. Active days are preserved.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to freeze subscription.'));
    }
  };

  const handleUnfreezeSubscription = async (sub: SubscriptionResponse) => {
    try {
      await billingApi.unfreezeSubscription(sub.id);
      setActionMessage(`Subscription for ${sub.memberName} restored to ACTIVE and end date extended.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to unfreeze subscription.'));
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
      setActionMessage(`Subscription for ${subToCancel.memberName} cancelled.`);
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to cancel subscription.'));
    }
  };

  const handleOpenUpgradeModal = async (sub: SubscriptionResponse) => {
    setSubToUpgrade(sub);
    const otherPlan = plans.find((p) => p.id !== sub.planId);
    const initialTargetId = otherPlan ? otherPlan.id : plans[0]?.id || '';
    setUpgradeTargetPlanId(initialTargetId);
    setUpgradeMethod('CASH');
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
      await billingApi.upgradePlanWithCash(subToUpgrade.id, {
        newPlanId: upgradeTargetPlanId,
      });
      setIsUpgradeModalOpen(false);
      setActionMessage(`Plan changed for ${subToUpgrade.memberName}. Cash payment recorded.`);
      loadSubscriptions();
      loadInvoices();
      loadDashboardStats();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to execute plan upgrade.'));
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


  const handleOpenRecordPayment = () => {
    if (members.length > 0) {
      setCounterPaymentMemberId(members[0].memberProfileId);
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
      setActionMessage('Payment recorded and formal invoice generated.');
      loadPayments();
      loadInvoices();
      loadSubscriptions();
      loadDashboardStats();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to record payment.'));
    }
  };

  const loadStaff = async () => {
    try {
      const [staffData, invitesData] = await Promise.all([
        staffApi.getAll(),
        staffApi.getInvitations(),
      ]);
      setStaffList(staffData);
      setInvitations(invitesData);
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

  const handleInviteStaff = async (e: React.FormEvent) => {
    e.preventDefault();
    setActionError('');
    setActionMessage('');
    try {
      const invite = await staffApi.invite({
        email: inviteEmail,
        firstName: inviteFirstName,
        lastName: inviteLastName,
        role: inviteRole,
      });

      setIsInviteModalOpen(false);
      setInviteEmail('');
      setInviteFirstName('');
      setInviteLastName('');
      setActionMessage(`Invitation sent to ${invite.email} for role ${invite.role.replace('ROLE_', '')}`);
      loadStaff();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to dispatch staff invitation.'));
    }
  };

  const handleRevokeInvitation = async (id: string) => {
    const ok = await confirm({
      title: 'Revoke invitation?',
      message: 'The invitation link will stop working immediately. You can send a new invitation later.',
      confirmLabel: 'Revoke',
    });
    if (!ok) return;
    try {
      await staffApi.revokeInvitation(id);
      setActionMessage('Invitation revoked.');
      loadStaff();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to revoke invitation.'));
    }
  };

  const handleResendInvitation = async (id: string) => {
    try {
      await staffApi.resendInvitation(id);
      setActionMessage('Invitation refreshed and resent.');
      loadStaff();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to resend invitation.'));
    }
  };

  const handleUpdateStaffRole = async (staffId: string, newRole: Role) => {
    try {
      await staffApi.updateRole(staffId, newRole);
      setActionMessage('Staff role successfully updated.');
      loadStaff();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to update staff role.'));
    }
  };

  const handleToggleStaffStatus = async (staffId: string, currentStatus: UserStatus) => {
    const newStatus: UserStatus = currentStatus === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    try {
      await staffApi.updateStatus(staffId, newStatus);
      setActionMessage(`Staff status updated to ${newStatus}.`);
      loadStaff();
    } catch (err: any) {
      setActionError(getErrorMessage(err, 'Failed to update staff status.'));
    }
  };

  const copyInviteLink = (token: string) => {
    const link = `${window.location.origin}/accept-invite?token=${token}`;
    navigator.clipboard.writeText(link);
    setCopiedToken(token);
    setTimeout(() => setCopiedToken(null), 3000);
  };

  const handleCreatePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await billingApi.createPlan(newPlan);
      setIsPlanModalOpen(false);
      setNewPlan({
        name: '',
        description: '',
        durationDays: 30,
        price: 49.99,
        isPopular: false,
      });
      loadPlans();
      loadDashboardStats();
    } catch (err) {
      toast.error('Failed to create plan', getErrorMessage(err));
    }
  };

  const isSuperAdmin = user?.role === 'ROLE_SUPER_ADMIN';

  return (
    <div className="space-y-8">
      {/* Header */}
      <div>
        <h1 className="text-3xl font-extrabold text-white tracking-tight">Admin & Operations Dashboard</h1>
        <p className="text-slate-400 text-sm mt-1">
          High-level operational metrics, membership subscriptions, staff oversight, and security audit ledger
        </p>
      </div>

      {/* Notifications */}
      {actionMessage && (
        <div className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs font-semibold flex items-center justify-between">
          <span>{actionMessage}</span>
          <button onClick={() => setActionMessage('')} className="text-emerald-400 hover:text-emerald-300">
            ✕
          </button>
        </div>
      )}
      {actionError && (
        <div className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs font-semibold flex items-center justify-between">
          <span>{actionError}</span>
          <button onClick={() => setActionError('')} className="text-rose-400 hover:text-rose-300">
            ✕
          </button>
        </div>
      )}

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
          onClick={() => setActiveTab('staff')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 whitespace-nowrap transition-colors ${
            activeTab === 'staff' ? 'border-blue-500 text-blue-400' : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <ShieldCheck className="w-4 h-4 text-purple-400" />
          <span>Staff Team ({staffList.length})</span>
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

      {/* 2. STAFF MANAGEMENT & INVITATIONS */}
      {activeTab === 'staff' && (
        <div className="space-y-6">
          <div className="flex justify-between items-center">
            <div>
              <h3 className="text-base font-bold text-white">Gym Staff Roster</h3>
              <p className="text-xs text-slate-400">Manage trainers and administrators with role assignment and status control.</p>
            </div>
            <button
              onClick={() => setIsInviteModalOpen(true)}
              className="px-4 py-2 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white text-xs font-semibold rounded-xl flex items-center space-x-2 shadow-lg shadow-blue-600/20"
            >
              <UserPlus className="w-4 h-4" />
              <span>Invite Staff Member</span>
            </button>
          </div>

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
                  {staffList.map((s) => (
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
                        {isSuperAdmin && s.role !== 'ROLE_SUPER_ADMIN' && (
                          <select
                            value={s.role}
                            onChange={(e) => handleUpdateStaffRole(s.id, e.target.value as Role)}
                            className="bg-slate-900 border border-slate-700 text-xs rounded-lg px-2 py-1 text-slate-300 focus:outline-none"
                          >
                            <option value="ROLE_TRAINER">Trainer</option>
                            <option value="ROLE_ADMIN">Admin</option>
                          </select>
                        )}
                        {s.role !== 'ROLE_SUPER_ADMIN' && (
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
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* Pending Invitations Section */}
          <div className="space-y-3 pt-4">
            <h4 className="text-sm font-bold text-white flex items-center space-x-2">
              <UserPlus className="w-4 h-4 text-blue-400" />
              <span>Invitations Dispatched ({invitations.length})</span>
            </h4>

            <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm text-slate-300">
                  <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                    <tr>
                      <th className="p-4">Invited Person</th>
                      <th className="p-4">Invited Role</th>
                      <th className="p-4">Status</th>
                      <th className="p-4">Invited By</th>
                      <th className="p-4">Expires</th>
                      <th className="p-4 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                    {invitations.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="p-6 text-center text-slate-500">
                          No pending staff invitations.
                        </td>
                      </tr>
                    ) : (
                      invitations.map((inv) => (
                        <tr key={inv.id} className="hover:bg-slate-900/40">
                          <td className="p-4">
                            <p className="font-bold text-white">
                              {inv.firstName} {inv.lastName}
                            </p>
                            <p className="text-slate-500 text-[11px]">{inv.email}</p>
                          </td>
                          <td className="p-4">
                            <span className="font-mono text-blue-400">{inv.role.replace('ROLE_', '')}</span>
                          </td>
                          <td className="p-4">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                                inv.status === 'PENDING'
                                  ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                                  : inv.status === 'ACCEPTED'
                                  ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                                  : 'bg-slate-800 text-slate-400'
                              }`}
                            >
                              {inv.status}
                            </span>
                          </td>
                          <td className="p-4 text-slate-400">{inv.invitedByName}</td>
                          <td className="p-4 text-slate-400">{new Date(inv.expiresAt).toLocaleString()}</td>
                          <td className="p-4 text-right space-x-2">
                            {inv.status === 'PENDING' && (
                              <>
                                <button
                                  onClick={() => copyInviteLink(inv.token)}
                                  className="px-2.5 py-1 rounded-lg bg-blue-600/20 border border-blue-500/30 text-blue-400 hover:bg-blue-600/30 text-[11px] font-semibold inline-flex items-center space-x-1"
                                >
                                  <Copy className="w-3 h-3" />
                                  <span>{copiedToken === inv.token ? 'Copied Link!' : 'Copy Link'}</span>
                                </button>
                                <button
                                  onClick={() => handleResendInvitation(inv.id)}
                                  className="px-2.5 py-1 rounded-lg border border-slate-700 hover:bg-slate-800 text-slate-300 text-[11px] font-semibold inline-flex items-center space-x-1"
                                >
                                  <RefreshCw className="w-3 h-3" />
                                  <span>Resend</span>
                                </button>
                                <button
                                  onClick={() => handleRevokeInvitation(inv.id)}
                                  className="px-2.5 py-1 rounded-lg border border-rose-500/30 hover:bg-rose-500/10 text-rose-400 text-[11px] font-semibold inline-flex items-center space-x-1"
                                >
                                  <Trash2 className="w-3 h-3" />
                                  <span>Revoke</span>
                                </button>
                              </>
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
        </div>
      )}

      {/* 3. MEMBERSHIP TIERS */}
      {activeTab === 'plans' && (
        <div className="space-y-4">
          <div className="flex justify-between items-center">
            <h3 className="text-base font-bold text-white">Active Subscription Tiers</h3>
            <button
              onClick={() => setIsPlanModalOpen(true)}
              className="px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center space-x-1.5 shadow-lg shadow-blue-600/20"
            >
              <Plus className="w-4 h-4" />
              <span>Create Plan Tier</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {plans.map((p) => (
              <div
                key={p.id}
                className={`glass-panel p-6 rounded-3xl border relative transition-all ${
                  p.isPopular ? 'border-blue-500/60 ring-1 ring-blue-500/30' : 'border-slate-800/80'
                }`}
              >
                {p.isPopular && (
                  <span className="absolute -top-3 right-6 bg-gradient-to-r from-blue-600 to-indigo-600 text-white text-[10px] font-extrabold uppercase tracking-wider px-3 py-1 rounded-full shadow-lg">
                    Best Value
                  </span>
                )}
                <h4 className="text-lg font-bold text-white">{p.name}</h4>
                <p className="text-xs text-slate-400 mt-1 min-h-[32px]">{p.description}</p>
                <div className="mt-4 pt-4 border-t border-slate-800/80 flex items-baseline space-x-1">
                  <span className="text-3xl font-extrabold text-white">{formatCurrency(p.price)}</span>
                  <span className="text-xs text-slate-400">/ {p.durationDays} days</span>
                </div>
              </div>
            ))}
          </div>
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

      {/* INVITE STAFF MODAL */}
      {isInviteModalOpen && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <h3 className="text-lg font-bold text-white mb-1">Invite New Staff Member</h3>
            <p className="text-xs text-slate-400 mb-4">
              Send an invitation link with pre-assigned role permissions.
            </p>

            <form onSubmit={handleInviteStaff} className="space-y-4">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">First Name</label>
                  <input
                    type="text"
                    required
                    value={inviteFirstName}
                    onChange={(e) => setInviteFirstName(e.target.value)}
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                    placeholder="Coach"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Last Name</label>
                  <input
                    type="text"
                    required
                    value={inviteLastName}
                    onChange={(e) => setInviteLastName(e.target.value)}
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                    placeholder="Smith"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Email Address</label>
                <input
                  type="email"
                  required
                  value={inviteEmail}
                  onChange={(e) => setInviteEmail(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  placeholder="coach.smith@apexfitness.com"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Staff Role</label>
                <select
                  value={inviteRole}
                  onChange={(e) => setInviteRole(e.target.value as Role)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  <option value="ROLE_TRAINER">Trainer (Workout Builder & Member Assignment)</option>
                  {isSuperAdmin && <option value="ROLE_ADMIN">Administrator (Full Gym Operations)</option>}
                </select>
              </div>

              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsInviteModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/20"
                >
                  Send Invitation
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* CREATE PLAN MODAL */}
      {isPlanModalOpen && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <h3 className="text-lg font-bold text-white mb-4">Create Membership Tier</h3>
            <form onSubmit={handleCreatePlan} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Plan Name</label>
                <input
                  type="text"
                  required
                  value={newPlan.name}
                  onChange={(e) => setNewPlan({ ...newPlan, name: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  placeholder="Annual Elite Pass"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Description</label>
                <textarea
                  value={newPlan.description}
                  onChange={(e) => setNewPlan({ ...newPlan, description: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  rows={2}
                  placeholder="Includes towel service, sauna access, and unlimited visits."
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
                    onChange={(e) => setNewPlan({ ...newPlan, durationDays: parseInt(e.target.value) || 30 })}
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Price ($)</label>
                  <input
                    type="number"
                    step="0.01"
                    min="0"
                    required
                    value={newPlan.price}
                    onChange={(e) => setNewPlan({ ...newPlan, price: parseFloat(e.target.value) || 0 })}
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
                  Highlight as "Best Value"
                </label>
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsPlanModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/20"
                >
                  Save Tier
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
                <legend className="block text-xs font-semibold text-slate-300 uppercase mb-1">Payment</legend>
                <div className="grid grid-cols-2 gap-2" role="radiogroup">
                  {(['CASH', 'MPESA'] as const)
                    .filter((m) => m === 'CASH' || paymentOptions?.mpesa)
                    .map((m) => (
                      <button
                        key={m}
                        type="button"
                        role="radio"
                        aria-checked={upgradeMethod === m}
                        onClick={() => setUpgradeMethod(m)}
                        className={`py-2 rounded-xl text-xs font-semibold border ${
                          upgradeMethod === m ? 'bg-purple-600 border-purple-500 text-white' : 'bg-slate-900/80 border-slate-700 text-slate-400 hover:text-white'
                        }`}
                      >
                        {m === 'CASH' ? 'Cash at desk' : 'M-Pesa prompt'}
                      </button>
                    ))}
                </div>
              </fieldset>

              {upgradeMethod === 'MPESA' && prorationPreview ? (
                <MpesaPayment
                  key={upgradeTargetPlanId}
                  purpose="UPGRADE"
                  planId={upgradeTargetPlanId}
                  subscriptionId={subToUpgrade.id}
                  memberProfileId={subToUpgrade.memberProfileId}
                  amount={prorationPreview.netChargeToday}
                  payerLabel="the member"
                  onSuccess={() => {
                    setActionMessage(`Plan changed for ${subToUpgrade.memberName}. M-Pesa payment received.`);
                    loadSubscriptions();
                    loadInvoices();
                    window.setTimeout(() => setIsUpgradeModalOpen(false), 1500);
                  }}
                  onCancel={() => setIsUpgradeModalOpen(false)}
                />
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
                    Record cash & change plan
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
