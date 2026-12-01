import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { checkInApi, billingApi, parseApiError, getErrorMessage } from '../../api/client';
import {
  MemberSearchResponse,
  CheckInResponse,
  MembershipPlan,
  CheckInDeniedDetails,
  AttendanceRegisterResponse,
} from '../../types';
import { StatusBadge } from '../../components/Badge';
import { Avatar } from '../../components/ui/Avatar';
import { Modal } from '../../components/ui/Modal';
import { Spinner } from '../../components/ui/Spinner';
import { useToast } from '../../components/ui/Toast';
import { useAuth } from '../../context/AuthContext';
import { useDebouncedValue } from '../../hooks/useDebouncedValue';
import { formatCurrency, formatTime } from '../../utils/format';
import { MpesaPayment } from '../../components/payments/MpesaPayment';
import { usePaymentOptions } from '../../hooks/usePaymentOptions';
import {
  Search,
  UserCheck,
  CreditCard,
  Clock,
  ShieldAlert,
  ShieldCheck,
  User as UserIcon,
  X,
  ClipboardCheck,
  CheckSquare,
  Square,
  LogOut,
  TrendingUp,
  QrCode,
} from 'lucide-react';

/** Cash at the desk; M-Pesa PIN prompt to the member's phone; or an M-Pesa code they already paid. */
type PaymentChoice = 'CASH' | 'MPESA_PROMPT' | 'MPESA_CODE';

const PAYMENT_CHOICES: { value: PaymentChoice; label: string; hint: string; needsMpesa?: boolean }[] = [
  { value: 'CASH', label: 'Cash', hint: 'Cash received at the desk' },
  { value: 'MPESA_PROMPT', label: 'M-Pesa prompt', hint: "Sends a PIN prompt to the member's phone", needsMpesa: true },
  { value: 'MPESA_CODE', label: 'M-Pesa code', hint: 'Member already paid the Paybill/Till: enter the SMS code' },
];

const MPESA_CODE_PATTERN = /^[A-Z0-9]{10}$/;

interface DeniedState {
  member: MemberSearchResponse;
  message: string;
  details: CheckInDeniedDetails;
}

export const FrontDeskCheckInPage: React.FC = () => {
  const toast = useToast();
  const { hasRole } = useAuth();
  const isSuperAdmin = hasRole(['ROLE_SUPER_ADMIN']);
  const isFrontOfficeAdmin = hasRole(['ROLE_ADMIN']);
  const canTickMembers = hasRole(['ROLE_ADMIN', 'ROLE_TRAINER']);
  const isAdmin = isFrontOfficeAdmin;

  const searchRef = useRef<HTMLInputElement>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const debouncedQuery = useDebouncedValue(searchQuery, 250);
  const [searchResults, setSearchResults] = useState<MemberSearchResponse[]>([]);
  const [isSearching, setIsSearching] = useState(true);
  /** Query the current results belong to; Enter-to-check-in only acts on fresh results. */
  const [resultsFor, setResultsFor] = useState<string | null>(null);
  const searchSeq = useRef(0);

  const [todayCheckIns, setTodayCheckIns] = useState<CheckInResponse[]>([]);
  const [checkingInId, setCheckingInId] = useState<string | null>(null);
  const [recentlyAdmittedId, setRecentlyAdmittedId] = useState<string | null>(null);
  const [qrInput, setQrInput] = useState('');
  const [isQrSubmitting, setIsQrSubmitting] = useState(false);

  // View mode: Quick Search vs Daily Attendance Register (Trainers & Members)
  const [activeTab, setActiveTab] = useState<'search' | 'register'>('search');
  const [registerData, setRegisterData] = useState<AttendanceRegisterResponse | null>(null);
  const [isLoadingRegister, setIsLoadingRegister] = useState(false);
  const [tickingTrainerId, setTickingTrainerId] = useState<string | null>(null);

  // Denial / override flow
  const [denied, setDenied] = useState<DeniedState | null>(null);
  const [overrideReason, setOverrideReason] = useState('');
  const [isOverriding, setIsOverriding] = useState(false);

  // Renewal flow
  const [renewMember, setRenewMember] = useState<MemberSearchResponse | null>(null);
  const [admitAfterRenewal, setAdmitAfterRenewal] = useState(false);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<PaymentChoice>('CASH');
  const [mpesaCode, setMpesaCode] = useState('');
  const paymentOptions = usePaymentOptions();
  const availableChoices = PAYMENT_CHOICES.filter((c) => !c.needsMpesa || paymentOptions?.mpesa);
  const [isProcessingPayment, setIsProcessingPayment] = useState(false);

  const loadTodayCheckIns = useCallback(async () => {
    try {
      setTodayCheckIns(await checkInApi.getToday());
    } catch (err) {
      toast.error("Couldn't load today's attendance", getErrorMessage(err));
    }
  }, [toast]);

  const loadAttendanceRegister = useCallback(async () => {
    setIsLoadingRegister(true);
    try {
      const reg = await checkInApi.getRegister();
      setRegisterData(reg);
    } catch (err) {
      toast.error("Couldn't load attendance register", getErrorMessage(err));
    } finally {
      setIsLoadingRegister(false);
    }
  }, [toast]);

  const runSearch = useCallback(
    async (query: string) => {
      const seq = ++searchSeq.current;
      setIsSearching(true);
      try {
        const results = await checkInApi.search(query);
        // Ignore responses that arrive after a newer search was started
        if (seq === searchSeq.current) {
          setSearchResults(results);
          setResultsFor(query);
        }
      } catch (err) {
        if (seq === searchSeq.current) toast.error('Member search failed', getErrorMessage(err));
      } finally {
        if (seq === searchSeq.current) setIsSearching(false);
      }
    },
    [toast]
  );

  useEffect(() => {
    loadTodayCheckIns();
    loadAttendanceRegister();
    if (isAdmin) {
      billingApi
        .getPlans()
        .then((data) => {
          setPlans(data);
          if (data.length > 0) setSelectedPlanId(data[0].id);
        })
        .catch((err) => toast.error("Couldn't load membership plans", getErrorMessage(err)));
    }
  }, [isAdmin, loadTodayCheckIns, loadAttendanceRegister, toast]);

  useEffect(() => {
    runSearch(debouncedQuery.trim());
  }, [debouncedQuery, runSearch]);

  // "/" focuses the search box from anywhere on the page (like most admin tools)
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      const typing = ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName) || target.isContentEditable;
      if (e.key === '/' && !typing) {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  const refreshAfterChange = () => {
    loadTodayCheckIns();
    loadAttendanceRegister();
    runSearch(searchQuery.trim());
  };

  const handleClockInTrainer = async (trainerId: string, fullName: string) => {
    if (tickingTrainerId) return;
    setTickingTrainerId(trainerId);
    try {
      await checkInApi.clockInTrainer(trainerId, 'Front desk attendance register');
      toast.success('Trainer clocked in', `${fullName} ticked in on today's register.`);
      loadAttendanceRegister();
    } catch (err) {
      toast.error('Could not clock in trainer', getErrorMessage(err));
    } finally {
      setTickingTrainerId(null);
    }
  };

  const handleClockOutTrainer = async (trainerId: string, fullName: string) => {
    if (tickingTrainerId) return;
    setTickingTrainerId(trainerId);
    try {
      await checkInApi.clockOutTrainer(trainerId);
      toast.success('Trainer clocked out', `${fullName} clocked out for today.`);
      loadAttendanceRegister();
    } catch (err) {
      toast.error('Could not clock out trainer', getErrorMessage(err));
    } finally {
      setTickingTrainerId(null);
    }
  };

  const admitted = (res: CheckInResponse) => {
    setRecentlyAdmittedId(res.memberProfileId);
    window.setTimeout(() => setRecentlyAdmittedId((id) => (id === res.memberProfileId ? null : id)), 4000);
    toast.success(
      res.accessOverride ? `${res.memberName} admitted (override)` : `${res.memberName} checked in`,
      [res.memberCode, formatTime(res.checkInTime)].filter(Boolean).join(' · ')
    );
    refreshAfterChange();
  };

  const handleCheckIn = async (member: MemberSearchResponse) => {
    if (checkingInId) return;
    setCheckingInId(member.memberProfileId);
    try {
      admitted(await checkInApi.checkIn(member.memberProfileId));
    } catch (err) {
      const apiErr = parseApiError(err, 'Check-in failed. Please try again.');
      if (apiErr.code === 'CHECK_IN_DENIED') {
        setOverrideReason('');
        setDenied({ member, message: apiErr.message, details: apiErr.details as unknown as CheckInDeniedDetails });
      } else if (apiErr.code === 'DUPLICATE_CHECK_IN') {
        toast.warning('Already checked in', apiErr.message);
      } else {
        toast.error('Check-in failed', apiErr.message);
      }
    } finally {
      setCheckingInId(null);
    }
  };

  const handleOverride = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!denied || overrideReason.trim().length < 3) return;
    setIsOverriding(true);
    try {
      const res = await checkInApi.checkIn(denied.member.memberProfileId, {
        override: true,
        overrideReason: overrideReason.trim(),
      });
      setDenied(null);
      admitted(res);
    } catch (err) {
      toast.error('Override failed', getErrorMessage(err));
    } finally {
      setIsOverriding(false);
    }
  };

  const openRenewal = (member: MemberSearchResponse, admitAfter: boolean) => {
    setDenied(null);
    setAdmitAfterRenewal(admitAfter);
    setPaymentMethod('CASH');
    setMpesaCode('');
    setRenewMember(member);
  };

  const chosenPlan = useMemo(() => plans.find((p) => p.id === selectedPlanId), [plans, selectedPlanId]);

  const afterRenewal = async (member: MemberSearchResponse, planName: string, detail?: string) => {
    toast.success('Payment recorded', detail ?? `${member.fullName} renewed on ${planName}`);
    setRenewMember(null);
    if (admitAfterRenewal) {
      await handleCheckIn(member);
    } else {
      refreshAfterChange();
    }
  };

  const normalizedCode = mpesaCode.trim().toUpperCase();

  const handleRecordPayment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!renewMember || !chosenPlan || paymentMethod === 'MPESA_PROMPT') return;
    if (paymentMethod === 'MPESA_CODE' && !MPESA_CODE_PATTERN.test(normalizedCode)) return;

    setIsProcessingPayment(true);
    try {
      await billingApi.recordPayment({
        memberProfileId: renewMember.memberProfileId,
        planId: chosenPlan.id,
        amount: chosenPlan.price,
        paymentMethod: paymentMethod === 'MPESA_CODE' ? 'MPESA' : 'CASH',
        mpesaReceipt: paymentMethod === 'MPESA_CODE' ? normalizedCode : undefined,
        notes: 'Front desk renewal',
      });
      await afterRenewal(renewMember, chosenPlan.name);
    } catch (err) {
      toast.error('Payment could not be recorded', getErrorMessage(err));
    } finally {
      setIsProcessingPayment(false);
    }
  };

  const onSearchKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Escape') {
      setSearchQuery('');
    } else if (
      canTickMembers &&
      e.key === 'Enter' &&
      !isSearching &&
      resultsFor === searchQuery.trim() &&
      searchResults.length === 1
    ) {
      e.preventDefault();
      handleCheckIn(searchResults[0]);
    }
  };

  const handleQrCheckIn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!qrInput.trim() || isQrSubmitting) return;
    setIsQrSubmitting(true);
    try {
      const res = await checkInApi.checkInByQr(qrInput.trim());
      setQrInput('');
      admitted(res);
    } catch (err) {
      const apiErr = parseApiError(err, 'QR check-in failed.');
      toast.error('QR check-in failed', apiErr.message);
    } finally {
      setIsQrSubmitting(false);
    }
  };

  const handleCheckOut = async (checkInId: string, memberName: string) => {
    try {
      await checkInApi.checkOut(checkInId);
      toast.success('Checked out', `${memberName} checked out from the floor.`);
      refreshAfterChange();
    } catch (err) {
      toast.error('Check-out failed', getErrorMessage(err));
    }
  };

  const overrideCount = todayCheckIns.filter((c) => c.accessOverride).length;
  const activeOnFloorCount = todayCheckIns.filter((c) => !c.checkOutTime).length;

  return (
    <div className="space-y-6 lg:space-y-8">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">Front-Desk & Attendance Register</h1>
          <p className="text-slate-400 text-sm mt-1">
            Daily trainer shift log, member attendance register, and live check-in activity.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center space-x-1 bg-slate-900 p-1.5 rounded-2xl border border-slate-800">
            <button
              type="button"
              onClick={() => setActiveTab('search')}
              className={`px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-1.5 transition-all ${
                activeTab === 'search'
                  ? 'bg-blue-600 text-white shadow-lg shadow-blue-600/25'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              <Search className="w-4 h-4" />
              <span>Quick Check-in</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setActiveTab('register');
                loadAttendanceRegister();
              }}
              className={`px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-1.5 transition-all ${
                activeTab === 'register'
                  ? 'bg-emerald-600 text-white shadow-lg shadow-emerald-600/25'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              <ClipboardCheck className="w-4 h-4" />
              <span>Attendance Register</span>
            </button>
          </div>
          <div className="flex items-center space-x-3 bg-slate-900/80 border border-slate-800 px-4 py-2.5 rounded-2xl">
            <Clock className="w-5 h-5 text-blue-400" aria-hidden />
            <div>
              <p className="text-xs text-slate-400 font-medium">Today's visits</p>
              <p className="text-lg font-bold text-white leading-tight tabular-nums">{todayCheckIns.length}</p>
            </div>
          </div>
          <div className="flex items-center space-x-3 bg-emerald-500/5 border border-emerald-500/20 px-4 py-2.5 rounded-2xl">
            <UserCheck className="w-5 h-5 text-emerald-400" aria-hidden />
            <div>
              <p className="text-xs text-emerald-300/80 font-medium">On floor now</p>
              <p className="text-lg font-bold text-emerald-400 leading-tight tabular-nums">{activeOnFloorCount}</p>
            </div>
          </div>
          {overrideCount > 0 && (
            <div className="flex items-center space-x-3 bg-amber-500/5 border border-amber-500/20 px-4 py-2.5 rounded-2xl">
              <ShieldAlert className="w-5 h-5 text-amber-400" aria-hidden />
              <div>
                <p className="text-xs text-amber-300/80 font-medium">Overrides</p>
                <p className="text-lg font-bold text-amber-200 leading-tight tabular-nums">{overrideCount}</p>
              </div>
            </div>
          )}
        </div>
      </div>

      {activeTab === 'register' && (
        <div className="space-y-6">
          {/* Register Summary Banner */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Register Date</p>
              <p className="text-xl font-extrabold text-white mt-1">{registerData?.date ?? 'Today'}</p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Trainers Clocked In</p>
              <p className="text-xl font-extrabold text-emerald-400 mt-1">
                {registerData ? `${registerData.presentTrainers} / ${registerData.totalTrainers}` : '--'}
              </p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Members Clocked In</p>
              <p className="text-xl font-extrabold text-blue-400 mt-1">
                {registerData ? `${registerData.presentMembers} / ${registerData.totalMembers}` : '--'}
              </p>
            </div>
            <div className="glass-panel p-4 rounded-2xl border border-slate-800">
              <p className="text-xs text-slate-400 font-semibold uppercase">Value-for-Money Monitor</p>
              <p className="text-xs text-slate-300 mt-1.5">
                Tracks visits per subscription, attendance %, and effective cost per visit (KES).
              </p>
            </div>
          </div>

          {/* 1. Trainers Clock-In Register */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-bold text-white flex items-center gap-2">
                  <ClipboardCheck className="w-5 h-5 text-emerald-400" />
                  <span>Trainer Daily Attendance Register</span>
                </h2>
                <p className="text-xs text-slate-400 mt-0.5">
                  Front Office Admin ticks when trainers report on duty and when they clock out.
                </p>
              </div>
              {isLoadingRegister && <Spinner className="w-4 h-4 text-slate-400" />}
            </div>

            {!registerData || registerData.trainers.length === 0 ? (
              <p className="text-xs text-slate-500 py-6 text-center">No trainers registered yet.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs text-slate-300">
                  <thead className="bg-slate-900/80 uppercase text-[11px] font-semibold text-slate-400 border-b border-slate-800">
                    <tr>
                      <th className="p-3">Tick</th>
                      <th className="p-3">Trainer</th>
                      <th className="p-3">Account Status</th>
                      <th className="p-3">Clock-In</th>
                      <th className="p-3">Clock-Out</th>
                      <th className="p-3">Monthly Days</th>
                      <th className="p-3">Assigned Members</th>
                      <th className="p-3 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60">
                    {registerData.trainers.map((tr) => {
                      const busy = tickingTrainerId === tr.trainerId;
                      return (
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
                            <p className="text-[11px] text-slate-400">{tr.phone || tr.email}</p>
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
                          <td className="p-3 text-slate-300">{tr.assignedMembersCount} clients</td>
                          <td className="p-3 text-right">
                            {isFrontOfficeAdmin ? (
                              !tr.checkedInToday ? (
                                <button
                                  type="button"
                                  disabled={busy || tr.status !== 'ACTIVE'}
                                  onClick={() => handleClockInTrainer(tr.trainerId, tr.fullName)}
                                  className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                                >
                                  <CheckSquare className="w-3.5 h-3.5" />
                                  <span>Tick Clock-In</span>
                                </button>
                              ) : !tr.checkOutTime ? (
                                <button
                                  type="button"
                                  disabled={busy}
                                  onClick={() => handleClockOutTrainer(tr.trainerId, tr.fullName)}
                                  className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-amber-300 border border-amber-500/30 font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                                >
                                  <LogOut className="w-3.5 h-3.5" />
                                  <span>Clock Out</span>
                                </button>
                              ) : (
                                <span className="text-[11px] text-emerald-400 font-semibold">Completed shift</span>
                              )
                            ) : (
                              !tr.checkedInToday ? (
                                <span className="text-[11px] text-slate-500">Not clocked in yet</span>
                              ) : !tr.checkOutTime ? (
                                <span className="text-[11px] text-emerald-400 font-semibold">On shift (Clocked in)</span>
                              ) : (
                                <span className="text-[11px] text-emerald-400 font-semibold">Completed shift</span>
                              )
                            )}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          {/* 2. Gym Members Attendance Register & Value-for-Money Monitor */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-bold text-white flex items-center gap-2">
                  <TrendingUp className="w-5 h-5 text-blue-400" />
                  <span>Gym Members Attendance Register & Value-for-Money</span>
                </h2>
                <p className="text-xs text-slate-400 mt-0.5">
                  Tick members in as they arrive and monitor their subscription utilization and effective cost per visit.
                </p>
              </div>
            </div>

            {!registerData || registerData.members.length === 0 ? (
              <p className="text-xs text-slate-500 py-6 text-center">No members registered yet.</p>
            ) : (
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
                      <th className="p-3 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60">
                    {registerData.members.map((m) => {
                      const busy = checkingInId === m.memberProfileId;
                      const memberAsSearch: MemberSearchResponse = {
                        memberProfileId: m.memberProfileId,
                        userId: m.userId,
                        memberCode: m.memberCode,
                        fullName: m.fullName,
                        phone: m.phone,
                        email: m.email,
                        subscriptionStatus: m.subscriptionStatus,
                        planName: m.planName,
                        planEndDate: m.planEndDate,
                        daysRemaining: m.daysRemaining,
                        assignedTrainerName: m.assignedTrainerName,
                        accessGranted: m.accessGranted,
                      };
                      return (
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
                              <span className="text-slate-300 font-medium">{m.planName}</span>
                            </div>
                          </td>
                          <td className="p-3 font-mono text-emerald-400">
                            {m.todayCheckInTime ? formatTime(m.todayCheckInTime) : '--'}
                          </td>
                          <td className="p-3 font-bold text-white">
                            {m.subscriptionCheckIns} visits{' '}
                            <span className="text-slate-500 font-normal">({m.totalCheckIns} total)</span>
                          </td>
                          <td className="p-3">
                            <div className="flex items-center gap-2">
                              <div className="w-16 h-2 rounded-full bg-slate-800 overflow-hidden">
                                <div
                                  className="h-full bg-blue-500 rounded-full"
                                  style={{ width: `${Math.min(100, m.attendanceRatePercent)}%` }}
                                />
                              </div>
                              <span className="font-semibold text-blue-400">{m.attendanceRatePercent}%</span>
                            </div>
                          </td>
                          <td className="p-3 font-semibold text-emerald-300">
                            {m.planPrice > 0 ? `${formatCurrency(m.costPerVisit)} / visit` : '--'}
                          </td>
                          <td className="p-3 text-right">
                            <div className="inline-flex items-center gap-2">
                              {isSuperAdmin ? (
                                m.checkedInToday ? (
                                  <span className="text-[11px] text-emerald-400 font-semibold">Present today</span>
                                ) : (
                                  <span className="text-[11px] text-slate-500">Not checked in today</span>
                                )
                              ) : !m.checkedInToday ? (
                                <button
                                  type="button"
                                  disabled={busy}
                                  onClick={() => handleCheckIn(memberAsSearch)}
                                  className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold disabled:opacity-40 inline-flex items-center gap-1.5"
                                >
                                  <CheckSquare className="w-3.5 h-3.5" />
                                  <span>Tick In</span>
                                </button>
                              ) : (
                                <span className="text-[11px] text-emerald-400 font-semibold">Present today</span>
                              )}
                              {isFrontOfficeAdmin && (
                                <button
                                  type="button"
                                  onClick={() => openRenewal(memberAsSearch, false)}
                                  className="px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700 font-medium"
                                >
                                  Pay / Renew
                                </button>
                              )}
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Search */}
      {activeTab === 'search' && (
      <>
      <div className="glass-panel p-3 sm:p-4 rounded-2xl border border-slate-800/80 shadow-xl">
        <label htmlFor="member-search" className="sr-only">
          Search members
        </label>
        <div className="relative">
          <Search className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400" aria-hidden />
          <input
            id="member-search"
            ref={searchRef}
            type="search"
            autoFocus
            autoComplete="off"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onKeyDown={onSearchKeyDown}
            placeholder="Name, phone or member code…"
            className="w-full pl-12 pr-24 py-3.5 bg-slate-900/90 border border-slate-700/70 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 text-base font-medium"
          />
          <div className="absolute right-3 top-1/2 -translate-y-1/2 flex items-center gap-2">
            {isSearching && <Spinner className="w-4 h-4 text-slate-400" />}
            {searchQuery ? (
              <button
                type="button"
                onClick={() => {
                  setSearchQuery('');
                  searchRef.current?.focus();
                }}
                className="p-1.5 rounded-md text-slate-400 hover:text-white hover:bg-slate-800 focus-ring"
                aria-label="Clear search"
              >
                <X className="w-4 h-4" />
              </button>
            ) : (
              <kbd className="hidden sm:inline-block text-[10px] font-mono text-slate-500 border border-slate-700 rounded px-1.5 py-0.5">/</kbd>
            )}
          </div>
        </div>
        <p className="hidden sm:block text-[11px] text-slate-500 mt-2 px-1">
          Press <kbd className="font-mono">Enter</kbd> to check in when there is a single match · <kbd className="font-mono">Esc</kbd> clears
        </p>

        {canTickMembers && (
          <form onSubmit={handleQrCheckIn} className="mt-3 pt-3 border-t border-slate-800/80 flex flex-col sm:flex-row gap-2">
            <div className="relative flex-1">
              <QrCode className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-cyan-400" aria-hidden />
              <input
                type="text"
                value={qrInput}
                onChange={(e) => setQrInput(e.target.value)}
                placeholder="Scan or paste QR pass token (APEXGYM:...) or member code…"
                className="w-full pl-10 pr-3 py-2.5 bg-slate-900/90 border border-slate-700/70 rounded-xl text-white placeholder-slate-500 text-xs font-mono focus:outline-none focus:border-cyan-500"
              />
            </div>
            <button
              type="submit"
              disabled={!qrInput.trim() || isQrSubmitting}
              className="px-4 py-2.5 rounded-xl bg-cyan-600 hover:bg-cyan-500 text-white text-xs font-semibold disabled:opacity-50"
            >
              {isQrSubmitting ? 'Verifying…' : 'Verify QR Pass'}
            </button>
          </form>
        )}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 lg:gap-8">
        {/* Results */}
        <section className="lg:col-span-2 space-y-4" aria-labelledby="results-heading">
          <h2 id="results-heading" className="text-lg font-bold text-white flex items-center space-x-2">
            <span>Members</span>
            <span className="text-xs bg-slate-800 text-slate-400 px-2 py-0.5 rounded-full font-normal" aria-live="polite">
              {isSearching ? 'Searching…' : `${searchResults.length} found`}
            </span>
          </h2>

          {isSearching && searchResults.length === 0 ? (
            <div className="space-y-3" aria-hidden>
              {[0, 1, 2].map((i) => (
                <div key={i} className="glass-panel h-24 rounded-2xl border border-slate-800/80 animate-pulse" />
              ))}
            </div>
          ) : searchResults.length === 0 ? (
            <div className="p-10 glass-panel rounded-2xl text-center border border-slate-800/80">
              <UserIcon className="w-12 h-12 text-slate-600 mx-auto mb-3" aria-hidden />
              <p className="text-slate-300 font-semibold">No members match "{searchQuery}"</p>
              <p className="text-xs text-slate-500 mt-1">Check the spelling, or search by phone number or member code.</p>
            </div>
          ) : (
            <ul className={`space-y-3 transition-opacity ${isSearching ? 'opacity-60' : ''}`}>
              {searchResults.map((member) => {
                const busy = checkingInId === member.memberProfileId;
                const justIn = recentlyAdmittedId === member.memberProfileId;
                return (
                  <li
                    key={member.memberProfileId}
                    className={`glass-panel p-4 sm:p-5 rounded-2xl border transition-all duration-200 flex flex-col sm:flex-row sm:items-center justify-between gap-4 ${
                      justIn ? 'border-emerald-500/50 ring-1 ring-emerald-500/30' : 'border-slate-800/80 hover:border-slate-700/80'
                    }`}
                  >
                    <div className="flex items-center space-x-4 min-w-0">
                      <Avatar name={member.fullName} src={member.avatarUrl} size="lg" />
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <h3 className="text-base font-bold text-white truncate">{member.fullName}</h3>
                          <span className="text-xs px-2 py-0.5 rounded-md bg-blue-500/10 text-blue-400 font-mono font-semibold">
                            {member.memberCode}
                          </span>
                        </div>
                        <p className="text-xs text-slate-400 mt-0.5 truncate">{member.phone || member.email}</p>
                        <div className="flex flex-wrap items-center gap-2 mt-2">
                          <StatusBadge status={member.subscriptionStatus} />
                          {member.waiverSigned ? (
                            <span className="text-[10px] px-2 py-0.5 rounded-full bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 font-semibold">
                              Waiver Signed
                            </span>
                          ) : (
                            <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-500/10 text-amber-300 border border-amber-500/20 font-semibold">
                              Waiver Pending
                            </span>
                          )}
                          <span className="text-xs text-slate-400">
                            {member.planName}
                            {member.planEndDate && member.accessGranted && ` · ${member.daysRemaining} days left`}
                            {member.planEndDate && !member.accessGranted && ` · ended ${member.planEndDate}`}
                          </span>
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-2.5 sm:self-center">
                      {canTickMembers ? (
                        <button
                          type="button"
                          onClick={() => handleCheckIn(member)}
                          disabled={busy || !!checkingInId}
                          aria-label={`Check in ${member.fullName}`}
                          className={`flex-1 sm:flex-none min-w-[120px] flex items-center justify-center gap-2 px-4 py-2.5 rounded-xl font-semibold text-sm text-white shadow-lg transition-all duration-200 active:scale-95 disabled:opacity-60 disabled:cursor-not-allowed focus-ring ${
                            justIn
                              ? 'bg-emerald-700 shadow-emerald-700/20'
                              : member.accessGranted
                                ? 'bg-emerald-600 hover:bg-emerald-500 shadow-emerald-600/20'
                                : 'bg-slate-700 hover:bg-slate-600 shadow-black/20'
                          }`}
                        >
                          {busy ? (
                            <Spinner className="w-4 h-4" />
                          ) : justIn ? (
                            <ShieldCheck className="w-4 h-4" aria-hidden />
                          ) : (
                            <UserCheck className="w-4 h-4" aria-hidden />
                          )}
                          <span>{justIn ? 'Checked in' : member.accessGranted ? 'Check in' : 'Verify entry'}</span>
                        </button>
                      ) : (
                        <span className="px-3 py-1.5 rounded-xl bg-slate-800/80 border border-slate-700 text-xs font-semibold text-slate-300">
                          {member.accessGranted ? 'Active Access' : 'Inactive Plan'}
                        </span>
                      )}

                      {isFrontOfficeAdmin && (
                        <button
                          type="button"
                          onClick={() => openRenewal(member, false)}
                          className="flex items-center justify-center gap-1.5 px-3 py-2.5 rounded-xl font-medium text-sm bg-slate-800 hover:bg-slate-700 text-slate-300 hover:text-white border border-slate-700 transition-colors focus-ring"
                        >
                          <CreditCard className="w-4 h-4 text-blue-400" aria-hidden />
                          <span>Renew</span>
                        </button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </section>

        {/* Today's feed */}
        <section className="space-y-4" aria-labelledby="feed-heading">
          <h2 id="feed-heading" className="text-lg font-bold text-white">
            Today's attendance
          </h2>
          <div className="glass-panel p-4 sm:p-5 rounded-2xl border border-slate-800/80 max-h-[600px] overflow-y-auto space-y-3">
            {todayCheckIns.length === 0 ? (
              <p className="text-center text-xs text-slate-500 py-8">No visits recorded yet today</p>
            ) : (
              todayCheckIns.map((ci) => (
                <div
                  key={ci.id}
                  className="p-3.5 rounded-xl bg-slate-900/60 border border-slate-800/60 flex items-center justify-between gap-3 text-xs"
                >
                  <div className="min-w-0">
                    <p className="font-bold text-slate-200 truncate">{ci.memberName}</p>
                    <p className="text-slate-400 font-mono text-[11px] mt-0.5">{ci.memberCode}</p>
                    {ci.accessOverride && (
                      <p className="mt-1 inline-flex items-center gap-1 text-[10px] font-semibold text-amber-300" title={ci.overrideReason}>
                        <ShieldAlert className="w-3 h-3" aria-hidden /> Override: {ci.overrideReason}
                      </p>
                    )}
                  </div>
                  <div className="text-right flex-shrink-0">
                    <p className="font-semibold text-emerald-400 tabular-nums">
                      {formatTime(ci.checkInTime)}
                      {ci.checkOutTime && <span className="text-slate-400"> → {formatTime(ci.checkOutTime)}</span>}
                    </p>
                    <p className="text-slate-400 text-[10px] mt-0.5">by {ci.checkedInBy}</p>
                    {canTickMembers && !ci.checkOutTime && (
                      <button
                        type="button"
                        onClick={() => handleCheckOut(ci.id, ci.memberName)}
                        className="mt-1 text-[10px] font-semibold text-cyan-400 hover:underline"
                      >
                        Check out
                      </button>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>
        </section>
      </div>
      </>
      )}

      {/* Denied entry */}
      <Modal
        open={!!denied}
        title="Entry not permitted"
        onClose={() => !isOverriding && setDenied(null)}
        dismissible={!isOverriding}
      >
        {denied && (
          <div className="space-y-4">
            <div className="flex items-center gap-3 p-3 rounded-2xl bg-rose-500/5 border border-rose-500/20">
              <Avatar name={denied.member.fullName} src={denied.member.avatarUrl} />
              <div className="min-w-0">
                <p className="font-semibold text-white truncate">{denied.member.fullName}</p>
                <div className="flex items-center gap-2 mt-1">
                  <StatusBadge status={denied.details.subscriptionStatus} />
                  <span className="text-xs text-slate-400 font-mono">{denied.member.memberCode}</span>
                </div>
              </div>
            </div>
            <p className="text-sm text-slate-300" role="alert">
              {denied.message}
            </p>

            {isAdmin && plans.length > 0 && (
              <button
                type="button"
                data-autofocus
                onClick={() => openRenewal(denied.member, true)}
                className="w-full flex items-center justify-center gap-2 py-3 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold shadow-lg shadow-blue-600/25 focus-ring"
              >
                <CreditCard className="w-4 h-4" aria-hidden />
                Renew & check in
              </button>
            )}

            {denied.details.canOverride ? (
              <form onSubmit={handleOverride} className="space-y-3 pt-3 border-t border-slate-800">
                <label htmlFor="override-reason" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider">
                  Manager override reason
                </label>
                <textarea
                  id="override-reason"
                  value={overrideReason}
                  onChange={(e) => setOverrideReason(e.target.value)}
                  maxLength={255}
                  rows={2}
                  required
                  placeholder="e.g. Renewal paid by bank transfer, awaiting confirmation"
                  className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm placeholder-slate-500 focus:outline-none focus:border-amber-500"
                />
                <p className="text-[11px] text-slate-500">Overrides are recorded in the audit log with your name.</p>
                <div className="flex flex-col-reverse sm:flex-row gap-3">
                  <button
                    type="button"
                    onClick={() => setDenied(null)}
                    disabled={isOverriding}
                    className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
                  >
                    Don't admit
                  </button>
                  <button
                    type="submit"
                    disabled={isOverriding || overrideReason.trim().length < 3}
                    className="flex-1 flex items-center justify-center gap-2 py-2.5 rounded-xl bg-amber-600 hover:bg-amber-500 text-white text-sm font-semibold disabled:opacity-50 disabled:cursor-not-allowed focus-ring"
                  >
                    {isOverriding ? <Spinner className="w-4 h-4" /> : <ShieldAlert className="w-4 h-4" aria-hidden />}
                    Override & admit
                  </button>
                </div>
              </form>
            ) : (
              <div className="pt-3 border-t border-slate-800 space-y-3">
                <p className="text-xs text-slate-400">
                  Ask the member to renew at reception, or call a manager if an exception is needed.
                </p>
                <button
                  type="button"
                  data-autofocus={!isAdmin || undefined}
                  onClick={() => setDenied(null)}
                  className="w-full py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
                >
                  Close
                </button>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Renewal */}
      <Modal
        open={!!renewMember}
        title="Record payment & renew"
        description={
          renewMember && (
            <>
              Renewing <span className="text-blue-400 font-semibold">{renewMember.fullName}</span> ({renewMember.memberCode})
              {admitAfterRenewal && ' — they will be checked in once payment is recorded.'}
            </>
          )
        }
        onClose={() => setRenewMember(null)}
        dismissible={!isProcessingPayment}
      >
        <div className="space-y-4">
          <div>
            <label htmlFor="renew-plan" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
              Membership plan
            </label>
            <select
              id="renew-plan"
              value={selectedPlanId}
              onChange={(e) => setSelectedPlanId(e.target.value)}
              className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
            >
              {plans.map((plan) => (
                <option key={plan.id} value={plan.id}>
                  {plan.name} — {formatCurrency(plan.price)} ({plan.durationDays} days)
                </option>
              ))}
            </select>
          </div>

          <fieldset>
            <legend className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">How is the member paying?</legend>
            <div className={`grid gap-2 ${availableChoices.length === 3 ? 'grid-cols-3' : 'grid-cols-2'}`} role="radiogroup">
              {availableChoices.map(({ value, label }) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={paymentMethod === value}
                  data-autofocus={paymentMethod === value || undefined}
                  onClick={() => setPaymentMethod(value)}
                  className={`py-2.5 px-2 rounded-xl text-xs font-semibold border transition-colors focus-ring ${
                    paymentMethod === value
                      ? value === 'CASH'
                        ? 'bg-blue-600 border-blue-500 text-white'
                        : 'bg-emerald-600 border-emerald-500 text-white'
                      : 'bg-slate-900/80 border-slate-700 text-slate-400 hover:text-white'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
            <p className="text-[11px] text-slate-500 mt-1.5">
              {availableChoices.find((c) => c.value === paymentMethod)?.hint}
              {paymentOptions && !paymentOptions.mpesa && ' · M-Pesa prompts appear once Daraja keys are configured.'}
            </p>
          </fieldset>

          {paymentMethod === 'MPESA_PROMPT' && renewMember && chosenPlan ? (
            <MpesaPayment
              key={chosenPlan.id}
              purpose="MEMBERSHIP"
              planId={chosenPlan.id}
              amount={chosenPlan.price}
              memberProfileId={renewMember.memberProfileId}
              defaultPhone={renewMember.phone ?? ''}
              payerLabel="the member"
              onSuccess={(res) => {
                const member = renewMember;
                window.setTimeout(() => afterRenewal(member, chosenPlan.name, `${member.fullName} paid by M-Pesa${res.mpesaReceipt ? ` (${res.mpesaReceipt})` : ''}`), 1200);
              }}
              onCancel={() => setRenewMember(null)}
            />
          ) : (
            <form onSubmit={handleRecordPayment} className="space-y-4">
              {paymentMethod === 'MPESA_CODE' && (
                <div>
                  <label htmlFor="mpesa-code" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    M-Pesa confirmation code
                  </label>
                  <input
                    id="mpesa-code"
                    value={mpesaCode}
                    onChange={(e) => setMpesaCode(e.target.value.toUpperCase())}
                    maxLength={10}
                    autoComplete="off"
                    autoCapitalize="characters"
                    spellCheck={false}
                    placeholder="e.g. QKJ4ABC123"
                    className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-base font-mono tracking-widest placeholder-slate-500 focus:outline-none focus:border-emerald-500"
                  />
                  <p className="text-[11px] text-slate-500 mt-1">The 10-character code at the start of the member's M-Pesa SMS. Each code can be used once.</p>
                </div>
              )}

              {chosenPlan && (
                <div className="flex items-center justify-between p-3 rounded-xl bg-slate-900/70 border border-slate-800 text-sm">
                  <span className="text-slate-400">{paymentMethod === 'CASH' ? 'Cash to collect' : 'Amount paid'}</span>
                  <span className="font-bold text-white tabular-nums">{formatCurrency(chosenPlan.price)}</span>
                </div>
              )}

              <div className="flex flex-col-reverse sm:flex-row gap-3 pt-4 border-t border-slate-800">
                <button
                  type="button"
                  onClick={() => setRenewMember(null)}
                  disabled={isProcessingPayment}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={
                    isProcessingPayment || !chosenPlan || (paymentMethod === 'MPESA_CODE' && !MPESA_CODE_PATTERN.test(normalizedCode))
                  }
                  className="flex-1 flex items-center justify-center gap-2 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold shadow-lg shadow-blue-600/25 disabled:opacity-50 focus-ring"
                >
                  {isProcessingPayment && <Spinner className="w-4 h-4" />}
                  {admitAfterRenewal ? 'Confirm & check in' : 'Confirm payment'}
                </button>
              </div>
            </form>
          )}
        </div>
      </Modal>
    </div>
  );
};
