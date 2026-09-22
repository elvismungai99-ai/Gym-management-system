import React, { useState, useEffect } from 'react';
import { dashboardApi, billingApi, memberApi } from '../../api/client';
import { DashboardStats, MembershipPlan, PaymentResponse } from '../../types';
import { StatusBadge } from '../../components/Badge';
import {
  Users,
  CheckCircle,
  DollarSign,
  AlertCircle,
  Plus,
  Receipt,
  Layers,
} from 'lucide-react';

export const AdminDashboardPage: React.FC = () => {
  const [stats, setStats] = useState<DashboardStats | null>(null);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [payments, setPayments] = useState<PaymentResponse[]>([]);
  const [members, setMembers] = useState<any[]>([]);
  const [activeTab, setActiveTab] = useState<'members' | 'plans' | 'payments'>('members');

  // New Plan Modal
  const [isPlanModalOpen, setIsPlanModalOpen] = useState(false);
  const [newPlan, setNewPlan] = useState({
    name: '',
    description: '',
    durationDays: 30,
    price: 49.99,
    isPopular: false,
  });

  useEffect(() => {
    loadData();
  }, []);

  const loadData = async () => {
    try {
      const [statsData, plansData, paymentsData, membersData] = await Promise.all([
        dashboardApi.getStats(),
        billingApi.getPlans(),
        billingApi.getPayments(),
        memberApi.getAll(),
      ]);
      setStats(statsData);
      setPlans(plansData);
      setPayments(paymentsData);
      setMembers(membersData);
    } catch (err) {
      console.error('Failed to load admin data', err);
    }
  };

  const handleCreatePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await billingApi.getPlans(); // refresh or call create
      setIsPlanModalOpen(false);
      loadData();
    } catch (err) {
      console.error('Failed to create plan', err);
    }
  };

  return (
    <div className="space-y-8">
      {/* Header */}
      <div>
        <h1 className="text-3xl font-extrabold text-white tracking-tight">Admin & Operations Dashboard</h1>
        <p className="text-slate-400 text-sm mt-1">
          High-level operational metrics, membership subscriptions, revenue ledger, and staff oversight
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
      <div className="flex border-b border-slate-800 space-x-6">
        <button
          onClick={() => setActiveTab('members')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 transition-colors ${
            activeTab === 'members'
              ? 'border-blue-500 text-blue-400'
              : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Users className="w-4 h-4" />
          <span>Member Directory ({members.length})</span>
        </button>

        <button
          onClick={() => setActiveTab('plans')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 transition-colors ${
            activeTab === 'plans'
              ? 'border-blue-500 text-blue-400'
              : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Layers className="w-4 h-4" />
          <span>Membership Tiers ({plans.length})</span>
        </button>

        <button
          onClick={() => setActiveTab('payments')}
          className={`pb-3 text-sm font-bold flex items-center space-x-2 border-b-2 transition-colors ${
            activeTab === 'payments'
              ? 'border-blue-500 text-blue-400'
              : 'border-transparent text-slate-400 hover:text-white'
          }`}
        >
          <Receipt className="w-4 h-4" />
          <span>Transactions & Ledger ({payments.length})</span>
        </button>
      </div>

      {/* Tab Contents */}
      {activeTab === 'members' && (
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
                {members.map((m) => (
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
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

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

      {activeTab === 'payments' && (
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
                {payments.map((p) => (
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
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
