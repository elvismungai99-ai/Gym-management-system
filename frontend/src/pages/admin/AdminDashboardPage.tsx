import React, { useState, useEffect } from 'react';
import { dashboardApi, billingApi, memberApi, staffApi, auditApi } from '../../api/client';
import {
  DashboardStats,
  MembershipPlan,
  PaymentResponse,
  MemberDetailResponse,
  StaffResponse,
  StaffInvitationResponse,
  AuditLogResponse,
  Role,
  UserStatus,
} from '../../types';
import { StatusBadge } from '../../components/Badge';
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
} from 'lucide-react';

export const AdminDashboardPage: React.FC = () => {
  const { user } = useAuth();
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
    if (activeTab === 'payments') loadPayments();
    if (activeTab === 'staff') loadStaff();
    if (activeTab === 'audit') loadAuditLogs();
  }, [activeTab, memberPage, memberStatusFilter, paymentPage, auditPage]);

  const loadDashboardStats = async () => {
    try {
      const statsData = await dashboardApi.getStats();
      setStats(statsData);
    } catch (err) {
      console.error('Failed to load stats', err);
    }
  };

  const loadPlans = async () => {
    try {
      const plansData = await billingApi.getPlans();
      setPlans(plansData);
    } catch (err) {
      console.error('Failed to load plans', err);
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
      console.error('Failed to load members', err);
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
      console.error('Failed to load payments', err);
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
      console.error('Failed to load staff data', err);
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
      console.error('Failed to load audit logs', err);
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
      setActionError(err.response?.data?.message || 'Failed to dispatch staff invitation.');
    }
  };

  const handleRevokeInvitation = async (id: string) => {
    if (!window.confirm('Are you sure you want to revoke this invitation?')) return;
    try {
      await staffApi.revokeInvitation(id);
      setActionMessage('Invitation revoked.');
      loadStaff();
    } catch (err: any) {
      setActionError(err.response?.data?.message || 'Failed to revoke invitation.');
    }
  };

  const handleResendInvitation = async (id: string) => {
    try {
      await staffApi.resendInvitation(id);
      setActionMessage('Invitation refreshed and resent.');
      loadStaff();
    } catch (err: any) {
      setActionError(err.response?.data?.message || 'Failed to resend invitation.');
    }
  };

  const handleUpdateStaffRole = async (staffId: string, newRole: Role) => {
    try {
      await staffApi.updateRole(staffId, newRole);
      setActionMessage('Staff role successfully updated.');
      loadStaff();
    } catch (err: any) {
      setActionError(err.response?.data?.message || 'Failed to update staff role.');
    }
  };

  const handleToggleStaffStatus = async (staffId: string, currentStatus: UserStatus) => {
    const newStatus: UserStatus = currentStatus === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    try {
      await staffApi.updateStatus(staffId, newStatus);
      setActionMessage(`Staff status updated to ${newStatus}.`);
      loadStaff();
    } catch (err: any) {
      setActionError(err.response?.data?.message || 'Failed to update staff status.');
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
      console.error('Failed to create plan', err);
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
            ${stats?.monthlyRevenue ? stats.monthlyRevenue.toFixed(2) : '0.00'}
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
          <Receipt className="w-4 h-4" />
          <span>Transactions & Ledger ({paymentTotalElements})</span>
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
                          <img
                            src={m.avatarUrl || 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=100'}
                            alt={m.fullName}
                            className="w-9 h-9 rounded-xl object-cover border border-slate-700"
                          />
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
                  <span className="text-3xl font-extrabold text-white">${p.price.toFixed(2)}</span>
                  <span className="text-xs text-slate-400">/ {p.durationDays} days</span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 4. TRANSACTIONS & LEDGER (WITH PAGINATION & SEARCH) */}
      {activeTab === 'payments' && (
        <div className="space-y-4">
          <form onSubmit={handlePaymentSearch} className="max-w-md relative">
            <Search className="w-4 h-4 text-slate-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={paymentSearch}
              onChange={(e) => setPaymentSearch(e.target.value)}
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
                    <th className="p-4">Plan</th>
                    <th className="p-4">Amount</th>
                    <th className="p-4">Method</th>
                    <th className="p-4">Date</th>
                    <th className="p-4">Cashier</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                  {payments.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="p-8 text-center text-slate-500">
                        No transactions recorded.
                      </td>
                    </tr>
                  ) : (
                    payments.map((p) => (
                      <tr key={p.id} className="hover:bg-slate-900/40">
                        <td className="p-4 font-mono font-semibold text-cyan-400">{p.invoiceNumber}</td>
                        <td className="p-4 font-bold text-white">
                          {p.memberName} <span className="text-slate-500 font-normal">({p.memberCode})</span>
                        </td>
                        <td className="p-4 text-slate-300">{p.planName}</td>
                        <td className="p-4 font-bold text-emerald-400">${p.amount.toFixed(2)}</td>
                        <td className="p-4">
                          <span className="px-2 py-0.5 rounded-md bg-slate-800 text-slate-300 text-[10px] font-semibold">
                            {p.paymentMethod}
                          </span>
                        </td>
                        <td className="p-4 text-slate-400">{new Date(p.paymentDate).toLocaleDateString()}</td>
                        <td className="p-4 text-slate-400">{p.recordedByName}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination Controls */}
            <div className="p-4 border-t border-slate-800/80 bg-slate-900/40 flex items-center justify-between text-xs text-slate-400">
              <span>
                Page {paymentPage + 1} of {Math.max(1, paymentTotalPages)} ({paymentTotalElements} total payments)
              </span>
              <div className="flex items-center space-x-2">
                <button
                  disabled={paymentPage === 0}
                  onClick={() => setPaymentPage((prev) => Math.max(0, prev - 1))}
                  className="px-3 py-1.5 rounded-lg border border-slate-800 hover:bg-slate-800 text-slate-300 disabled:opacity-40 flex items-center space-x-1"
                >
                  <ChevronLeft className="w-3.5 h-3.5" />
                  <span>Previous</span>
                </button>
                <button
                  disabled={paymentPage >= paymentTotalPages - 1}
                  onClick={() => setPaymentPage((prev) => prev + 1)}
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
        <div className="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4">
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
        <div className="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4">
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
    </div>
  );
};
