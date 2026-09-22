import React, { useState, useEffect } from 'react';
import { checkInApi, billingApi } from '../../api/client';
import { MemberSearchResponse, CheckInResponse, MembershipPlan } from '../../types';
import { StatusBadge } from '../../components/Badge';
import {
  Search,
  UserCheck,
  CreditCard,
  Calendar,
  Clock,
  CheckCircle2,
  AlertTriangle,
  User as UserIcon,
} from 'lucide-react';

export const FrontDeskCheckInPage: React.FC = () => {
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<MemberSearchResponse[]>([]);
  const [todayCheckIns, setTodayCheckIns] = useState<CheckInResponse[]>([]);
  const [isSearching, setIsSearching] = useState(false);
  const [feedbackMessage, setFeedbackMessage] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  // Quick Payment Modal State
  const [selectedMember, setSelectedMember] = useState<MemberSearchResponse | null>(null);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState('');
  const [paymentMethod, setPaymentMethod] = useState('CARD');
  const [isProcessingPayment, setIsProcessingPayment] = useState(false);

  useEffect(() => {
    loadTodayCheckIns();
    loadPlans();
    handleSearch('');
  }, []);

  const loadTodayCheckIns = async () => {
    try {
      const data = await checkInApi.getToday();
      setTodayCheckIns(data);
    } catch (err) {
      console.error('Failed to load check-ins', err);
    }
  };

  const loadPlans = async () => {
    try {
      const data = await billingApi.getPlans();
      setPlans(data);
      if (data.length > 0) setSelectedPlanId(data[0].id);
    } catch (err) {
      console.error('Failed to load plans', err);
    }
  };

  const handleSearch = async (query: string) => {
    setIsSearching(true);
    try {
      const results = await checkInApi.search(query);
      setSearchResults(results);
    } catch (err) {
      console.error('Search failed', err);
    } finally {
      setIsSearching(false);
    }
  };

  const handleCheckIn = async (member: MemberSearchResponse) => {
    try {
      const res = await checkInApi.checkIn(member.memberProfileId);
      setFeedbackMessage({
        type: 'success',
        text: `Checked in ${res.memberName} (${res.memberCode}) successfully!`,
      });
      loadTodayCheckIns();
      // Refresh search results to update last check in timestamp
      handleSearch(searchQuery);
      setTimeout(() => setFeedbackMessage(null), 4000);
    } catch (err: any) {
      setFeedbackMessage({
        type: 'error',
        text: err.response?.data?.message || 'Check-in failed. Please verify member status.',
      });
      setTimeout(() => setFeedbackMessage(null), 4000);
    }
  };

  const handleRecordPayment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedMember || !selectedPlanId) return;

    const chosenPlan = plans.find((p) => p.id === selectedPlanId);
    if (!chosenPlan) return;

    setIsProcessingPayment(true);
    try {
      await billingApi.recordPayment({
        memberProfileId: selectedMember.memberProfileId,
        planId: selectedPlanId,
        amount: chosenPlan.price,
        paymentMethod,
        notes: 'Front desk renewal',
      });
      setFeedbackMessage({
        type: 'success',
        text: `Payment recorded & subscription renewed for ${selectedMember.fullName}!`,
      });
      setSelectedMember(null);
      handleSearch(searchQuery);
      setTimeout(() => setFeedbackMessage(null), 4000);
    } catch (err: any) {
      setFeedbackMessage({
        type: 'error',
        text: err.response?.data?.message || 'Payment recording failed.',
      });
    } finally {
      setIsProcessingPayment(false);
    }
  };

  return (
    <div className="space-y-8">
      {/* Page Title & Stats */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">Front-Desk Check-in</h1>
          <p className="text-slate-400 text-sm mt-1">
            Search members by name, phone, or code to verify subscription and log visits
          </p>
        </div>
        <div className="flex items-center space-x-3 bg-slate-900/80 border border-slate-800 px-4 py-2.5 rounded-2xl">
          <Clock className="w-5 h-5 text-blue-400" />
          <div>
            <p className="text-xs text-slate-400 font-medium">Today's Visits</p>
            <p className="text-lg font-bold text-white leading-tight">{todayCheckIns.length} Checked In</p>
          </div>
        </div>
      </div>

      {/* Feedback Toast Notification */}
      {feedbackMessage && (
        <div
          className={`p-4 rounded-2xl flex items-center space-x-3 text-sm font-semibold transition-all duration-300 ${
            feedbackMessage.type === 'success'
              ? 'bg-emerald-500/15 border border-emerald-500/30 text-emerald-300'
              : 'bg-rose-500/15 border border-rose-500/30 text-rose-300'
          }`}
        >
          {feedbackMessage.type === 'success' ? (
            <CheckCircle2 className="w-5 h-5 text-emerald-400 flex-shrink-0" />
          ) : (
            <AlertTriangle className="w-5 h-5 text-rose-400 flex-shrink-0" />
          )}
          <span>{feedbackMessage.text}</span>
        </div>
      )}

      {/* Quick Search Bar */}
      <div className="glass-panel p-4 rounded-2xl border border-slate-800/80 shadow-xl">
        <div className="relative">
          <Search className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => {
              setSearchQuery(e.target.value);
              handleSearch(e.target.value);
            }}
            placeholder="Type name, phone number, or member code (e.g. GYM-1001, Sarah)..."
            className="w-full pl-12 pr-4 py-3.5 bg-slate-900/90 border border-slate-700/70 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 text-base font-medium"
          />
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
        {/* Search Results / Member Cards (2 Columns on large screens) */}
        <div className="lg:col-span-2 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-bold text-white flex items-center space-x-2">
              <span>Member Verification</span>
              <span className="text-xs bg-slate-800 text-slate-400 px-2 py-0.5 rounded-full font-normal">
                {searchResults.length} found
              </span>
            </h2>
          </div>

          {isSearching ? (
            <div className="p-12 text-center text-slate-500 text-sm">Searching member directory...</div>
          ) : searchResults.length === 0 ? (
            <div className="p-12 glass-panel rounded-2xl text-center border border-slate-800/80">
              <UserIcon className="w-12 h-12 text-slate-600 mx-auto mb-3" />
              <p className="text-slate-300 font-semibold">No member matches found</p>
              <p className="text-xs text-slate-500 mt-1">Try a different name or phone query</p>
            </div>
          ) : (
            <div className="space-y-3">
              {searchResults.map((member) => (
                <div
                  key={member.memberProfileId}
                  className="glass-panel p-5 rounded-2xl border border-slate-800/80 hover:border-slate-700/80 transition-all duration-200 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
                >
                  <div className="flex items-center space-x-4">
                    <img
                      src={member.avatarUrl || 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=120'}
                      alt={member.fullName}
                      className="w-14 h-14 rounded-2xl object-cover border border-slate-700/80"
                    />
                    <div>
                      <div className="flex items-center space-x-2">
                        <h3 className="text-base font-bold text-white">{member.fullName}</h3>
                        <span className="text-xs px-2 py-0.5 rounded-md bg-blue-500/10 text-blue-400 font-mono font-semibold">
                          {member.memberCode}
                        </span>
                      </div>
                      <p className="text-xs text-slate-400 mt-0.5">{member.phone || member.email}</p>
                      <div className="flex flex-wrap items-center gap-2 mt-2">
                        <StatusBadge status={member.subscriptionStatus} />
                        <span className="text-xs text-slate-400">
                          {member.planName}
                          {member.planEndDate && ` (Ends ${member.planEndDate})`}
                        </span>
                      </div>
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="flex items-center space-x-2.5 sm:self-center">
                    <button
                      onClick={() => handleCheckIn(member)}
                      className="flex-1 sm:flex-none flex items-center justify-center space-x-2 px-4 py-2.5 rounded-xl font-semibold text-xs bg-emerald-600 hover:bg-emerald-500 text-white shadow-lg shadow-emerald-600/20 transition-all duration-200 active:scale-95"
                    >
                      <UserCheck className="w-4 h-4" />
                      <span>Check In</span>
                    </button>

                    <button
                      onClick={() => setSelectedMember(member)}
                      className="flex items-center justify-center space-x-1.5 px-3 py-2.5 rounded-xl font-medium text-xs bg-slate-800 hover:bg-slate-700 text-slate-300 hover:text-white border border-slate-700 transition-colors"
                      title="Renew or record payment"
                    >
                      <CreditCard className="w-4 h-4 text-blue-400" />
                      <span>Renew</span>
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Live Today Check-in Feed (1 Column) */}
        <div className="space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-bold text-white flex items-center space-x-2">
              <span>Today's Attendance Feed</span>
            </h2>
          </div>

          <div className="glass-panel p-5 rounded-2xl border border-slate-800/80 max-h-[600px] overflow-y-auto space-y-3">
            {todayCheckIns.length === 0 ? (
              <p className="text-center text-xs text-slate-500 py-8">No visits recorded yet today</p>
            ) : (
              todayCheckIns.map((ci) => (
                <div
                  key={ci.id}
                  className="p-3.5 rounded-xl bg-slate-900/60 border border-slate-800/60 flex items-center justify-between text-xs"
                >
                  <div>
                    <p className="font-bold text-slate-200">{ci.memberName}</p>
                    <p className="text-slate-400 font-mono text-[11px] mt-0.5">{ci.memberCode}</p>
                  </div>
                  <div className="text-right">
                    <p className="font-semibold text-emerald-400">
                      {new Date(ci.checkInTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                    </p>
                    <p className="text-slate-400 text-[10px] mt-0.5">By {ci.checkedInBy}</p>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </div>

      {/* Quick Payment / Renewal Modal */}
      {selectedMember && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl relative">
            <h3 className="text-lg font-bold text-white mb-1">Record Payment & Renew</h3>
            <p className="text-xs text-slate-400 mb-4">
              Renewing subscription for <span className="text-blue-400 font-semibold">{selectedMember.fullName}</span> ({selectedMember.memberCode})
            </p>

            <form onSubmit={handleRecordPayment} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Select Membership Tier
                </label>
                <select
                  value={selectedPlanId}
                  onChange={(e) => setSelectedPlanId(e.target.value)}
                  className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
                >
                  {plans.map((plan) => (
                    <option key={plan.id} value={plan.id}>
                      {plan.name} — ${plan.price.toFixed(2)} ({plan.durationDays} Days)
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Payment Method
                </label>
                <div className="grid grid-cols-3 gap-2">
                  {['CARD', 'CASH', 'BANK_TRANSFER'].map((method) => (
                    <button
                      key={method}
                      type="button"
                      onClick={() => setPaymentMethod(method)}
                      className={`py-2 px-3 rounded-xl text-xs font-semibold border transition-colors ${
                        paymentMethod === method
                          ? 'bg-blue-600 border-blue-500 text-white'
                          : 'bg-slate-900/80 border-slate-700 text-slate-400 hover:text-white'
                      }`}
                    >
                      {method.replace('_', ' ')}
                    </button>
                  ))}
                </div>
              </div>

              <div className="flex items-center space-x-3 pt-4 border-t border-slate-800">
                <button
                  type="button"
                  onClick={() => setSelectedMember(null)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-xs font-semibold"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isProcessingPayment}
                  className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/25 disabled:opacity-50"
                >
                  {isProcessingPayment ? 'Processing...' : 'Confirm Payment'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
