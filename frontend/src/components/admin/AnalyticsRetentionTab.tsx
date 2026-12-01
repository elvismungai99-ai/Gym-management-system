import React, { useEffect, useState } from 'react';
import {
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  ResponsiveContainer,
} from 'recharts';
import { AlertTriangle, Clock, TrendingUp, Users } from 'lucide-react';
import { dashboardApi, getErrorMessage } from '../../api/client';
import { DashboardAnalytics } from '../../types';
import { useToast } from '../ui/Toast';

export const AnalyticsRetentionTab: React.FC = () => {
  const toast = useToast();
  const [data, setData] = useState<DashboardAnalytics | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    dashboardApi
      .getAnalytics()
      .then(setData)
      .catch((err) => toast.error('Failed to load analytics', getErrorMessage(err)))
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return <div className="glass-panel p-8 rounded-2xl border border-slate-800 text-sm text-slate-400">Loading retention & revenue analytics…</div>;
  }
  if (!data) return null;

  return (
    <div className="space-y-6">
      {/* Top Retention KPI Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-1">
            <span className="text-xs font-semibold uppercase tracking-wider">Floor Occupancy Now</span>
            <Users className="w-4 h-4 text-emerald-400" />
          </div>
          <p className="text-2xl font-black text-emerald-400">{data.currentFloorOccupancy}</p>
          <p className="text-[11px] text-slate-500 mt-1">Checked in today, not yet checked out</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-1">
            <span className="text-xs font-semibold uppercase tracking-wider">At-Risk Members (14d+)</span>
            <AlertTriangle className="w-4 h-4 text-rose-400" />
          </div>
          <p className="text-2xl font-black text-rose-400">{data.atRiskMembersCount}</p>
          <p className="text-[11px] text-slate-500 mt-1">Active plan with 0 visits in 14 days</p>
        </div>
      </div>

      {/* Charts */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="glass-panel p-6 rounded-3xl border border-slate-800/80 space-y-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <TrendingUp className="w-4 h-4 text-cyan-400" />
            <span>6-Month Membership Revenue Trend</span>
          </h3>
          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.revenueTrend}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                <XAxis dataKey="month" stroke="#64748b" fontSize={11} />
                <YAxis stroke="#64748b" fontSize={11} />
                <Tooltip contentStyle={{ backgroundColor: '#0f172a', borderColor: '#334155', borderRadius: '12px', fontSize: '12px' }} />
                <Bar dataKey="membershipRevenue" name="Membership Revenue" fill="#3b82f6" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="glass-panel p-6 rounded-3xl border border-slate-800/80 space-y-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <Clock className="w-4 h-4 text-indigo-400" />
            <span>Peak Gym Hours (Last 30 Days)</span>
          </h3>
          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.peakHours}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                <XAxis dataKey="label" stroke="#64748b" fontSize={10} />
                <YAxis stroke="#64748b" fontSize={11} allowDecimals={false} />
                <Tooltip contentStyle={{ backgroundColor: '#0f172a', borderColor: '#334155', borderRadius: '12px', fontSize: '12px' }} />
                <Bar dataKey="checkIns" name="Check-ins" fill="#6366f1" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* Plan Breakdown */}
      {data.planBreakdown.length > 0 && (
        <div className="glass-panel p-5 rounded-3xl border border-slate-800/80 space-y-3">
          <h3 className="text-base font-bold text-white">Active Subscriptions by Plan</h3>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            {data.planBreakdown.map((pb) => (
              <div key={pb.planName} className="p-3.5 rounded-2xl bg-slate-900/60 border border-slate-800">
                <p className="text-xs text-slate-400 truncate">{pb.planName}</p>
                <p className="text-xl font-black text-white mt-1">{pb.activeCount}</p>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* At-Risk Members Table */}
      <div className="glass-panel rounded-2xl border border-slate-800/80 overflow-hidden">
        <div className="p-4 border-b border-slate-800 flex items-center justify-between">
          <div>
            <h3 className="text-base font-bold text-white">At-Risk Retention Queue</h3>
            <p className="text-xs text-slate-400">Active members who have not visited in 14+ days — reach out to prevent churn.</p>
          </div>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs text-slate-300">
            <thead className="bg-slate-900/80 uppercase text-slate-400 border-b border-slate-800">
              <tr>
                <th className="p-3.5">Member</th>
                <th className="p-3.5">Contact</th>
                <th className="p-3.5">Plan</th>
                <th className="p-3.5">Last Visit</th>
                <th className="p-3.5">Inactive</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/60">
              {data.atRiskMembers.length === 0 ? (
                <tr>
                  <td colSpan={5} className="p-6 text-center text-slate-500">
                    All active members have visited within the last 14 days!
                  </td>
                </tr>
              ) : (
                data.atRiskMembers.map((m) => (
                  <tr key={m.memberProfileId} className="hover:bg-slate-900/40">
                    <td className="p-3.5">
                      <p className="font-bold text-white">{m.fullName}</p>
                      <p className="text-[11px] font-mono text-slate-400">{m.memberCode}</p>
                    </td>
                    <td className="p-3.5">
                      <p>{m.phone || '-'}</p>
                      <p className="text-[11px] text-slate-400">{m.email}</p>
                    </td>
                    <td className="p-3.5">
                      <p className="text-slate-200 font-semibold">{m.planName}</p>
                      <p className="text-[11px] text-slate-500">Ends {m.planEndDate}</p>
                    </td>
                    <td className="p-3.5 text-slate-400">
                      {m.lastCheckIn ? new Date(m.lastCheckIn).toLocaleDateString() : 'Never'}
                    </td>
                    <td className="p-3.5">
                      <span className="px-2 py-0.5 rounded-full bg-rose-500/15 text-rose-300 border border-rose-500/25 font-bold">
                        {m.daysInactive}d inactive
                      </span>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
