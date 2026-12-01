import React, { useState, useEffect } from 'react';
import { useAuth } from '../../context/AuthContext';
import { monitoringApi, workoutApi, memberApi, billingApi, getErrorMessage } from '../../api/client';
import { useToast } from '../../components/ui/Toast';
import { Modal } from '../../components/ui/Modal';
import { MpesaPayment } from '../../components/payments/MpesaPayment';
import { MemberPassAndWaiver } from '../../components/member/MemberPassAndWaiver';
import { WorkoutLoggerSection } from '../../components/member/WorkoutLoggerSection';
import { usePaymentOptions } from '../../hooks/usePaymentOptions';
import { formatCurrency } from '../../utils/format';
import {
  BodyMetric,
  WorkoutRoutine,
  SubscriptionResponse,
  InvoiceResponse,
  MembershipPlan,
  ProrationPreviewResponse,
  MpesaPaymentStatusResponse,
} from '../../types';
import {
  LineChart,
  Line,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  ResponsiveContainer,
  Area,
  AreaChart,
} from 'recharts';
import {
  Activity,
  TrendingDown,
  Scale,
  CalendarCheck,
  Plus,
  Dumbbell,
  CheckCircle2,
  CreditCard,
  Receipt,
  Download,
  PauseCircle,
  PlayCircle,
  XCircle,
  TrendingUp,
  Smartphone,
  ExternalLink,
  Clock,
  Sparkles,
} from 'lucide-react';

export const MemberProgressPage: React.FC = () => {
  const { user } = useAuth();
  const toast = useToast();
  const [activeTab, setActiveTab] = useState<'fitness' | 'billing'>('fitness');

  // Fitness State
  const [metrics, setMetrics] = useState<BodyMetric[]>([]);
  const [routines, setRoutines] = useState<WorkoutRoutine[]>([]);
  const [memberProfile, setMemberProfile] = useState<any>(null);
  const [isLogModalOpen, setIsLogModalOpen] = useState(false);

  // New Metric Form State
  const [weightKg, setWeightKg] = useState('');
  const [bodyFat, setBodyFat] = useState('');
  const [waistCm, setWaistCm] = useState('');
  const [metricNotes, setMetricNotes] = useState('');

  // Billing & Subscriptions State (Phase 2)
  const [mySubscriptions, setMySubscriptions] = useState<SubscriptionResponse[]>([]);
  const [myInvoices, setMyInvoices] = useState<InvoiceResponse[]>([]);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState<string>('');
  const [memberPaymentMethod, setMemberPaymentMethod] = useState<'MPESA' | 'CASH'>('MPESA');
  const [mpesaPhone, setMpesaPhone] = useState<string>(user?.phone ?? '');
  const [mpesaCode, setMpesaCode] = useState<string>('');
  const [useMpesaCodeMode, setUseMpesaCodeMode] = useState<boolean>(false);
  const [isPayingCash, setIsPayingCash] = useState(false);
  const [isPayingMpesa, setIsPayingMpesa] = useState(false);
  const paymentOptions = usePaymentOptions();
  /** Bumped after each payment so the M-Pesa form resets for the next purchase. */
  const [checkoutKey, setCheckoutKey] = useState(0);

  // Freeze Modal State
  const [isFreezeModalOpen, setIsFreezeModalOpen] = useState(false);
  const [freezeDays, setFreezeDays] = useState(14);
  const [freezeReason, setFreezeReason] = useState('Vacation / Travel');

  // Cancel Modal State
  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);
  const [cancelReason, setCancelReason] = useState('Relocation');
  const [cancelImmediately, setCancelImmediately] = useState(false);

  // Upgrade Modal State
  const [isUpgradeModalOpen, setIsUpgradeModalOpen] = useState(false);
  const [upgradeTargetPlanId, setUpgradeTargetPlanId] = useState('');
  const [upgradePaymentMethod, setUpgradePaymentMethod] = useState<'MPESA' | 'CASH'>('MPESA');
  const [upgradeMpesaCode, setUpgradeMpesaCode] = useState('');
  const [prorationPreview, setProrationPreview] = useState<ProrationPreviewResponse | null>(null);
  const [isProrationLoading, setIsProrationLoading] = useState(false);

  useEffect(() => {
    loadMemberData();
    loadBillingData();
  }, [user]);

  const loadMemberData = async () => {
    // Members only ever load their OWN profile (the staff-only member list is never used here)
    if (!user?.memberProfileId) return;
    try {
      const currentMember = await memberApi.getById(user.memberProfileId);
      setMemberProfile(currentMember);
      const [metricData, routineData] = await Promise.all([
        monitoringApi.getBodyMetrics(currentMember.memberProfileId),
        workoutApi.getRoutines(currentMember.memberProfileId),
      ]);
      setMetrics(metricData);
      setRoutines(routineData);

      // Pre-fill the logger with the member's latest measurements instead of sample values
      const latest = metricData[metricData.length - 1];
      if (latest) {
        if (latest.weightKg != null) setWeightKg(String(latest.weightKg));
        if (latest.bodyFatPercentage != null) setBodyFat(String(latest.bodyFatPercentage));
        if (latest.waistCm != null) setWaistCm(String(latest.waistCm));
      }
    } catch (err) {
      toast.error('Could not load your progress', getErrorMessage(err));
    }
  };

  const loadBillingData = async () => {
    try {
      const [subs, invs, availablePlans] = await Promise.all([
        billingApi.getMySubscriptions(),
        billingApi.getMyInvoices(),
        billingApi.getPlans(),
      ]);
      setMySubscriptions(subs);
      setMyInvoices(invs);
      setPlans(availablePlans);
      if (availablePlans.length > 0 && !selectedPlanId) {
        setSelectedPlanId(availablePlans[0].id);
      }
      if (subs.length === 0) {
        setActiveTab('billing');
      }
    } catch (err) {
      toast.error('Could not load your membership details', getErrorMessage(err));
    }
  };

  const handleRecordMetric = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!memberProfile) return;

    try {
      await monitoringApi.recordBodyMetric({
        memberProfileId: memberProfile.memberProfileId,
        recordedDate: new Date().toISOString().split('T')[0],
        weightKg: parseFloat(weightKg),
        bodyFatPercentage: parseFloat(bodyFat),
        waistCm: parseFloat(waistCm),
        notes: metricNotes,
      });

      toast.success('Measurement logged', 'Your latest body metrics have been recorded.');
      setIsLogModalOpen(false);
      loadMemberData();
    } catch (err) {
      toast.error('Failed to record metric', getErrorMessage(err));
    }
  };

  const handleDownloadInvoicePdf = async (invoiceId: string, invoiceNumber: string) => {
    try {
      await billingApi.downloadInvoicePdf(invoiceId, invoiceNumber);
    } catch (err) {
      toast.error('Failed to download invoice PDF', getErrorMessage(err));
    }
  };

  const handlePaymentConfirmed = (res: MpesaPaymentStatusResponse) => {
    toast.success('Payment received', res.mpesaReceipt ? `M-Pesa ref ${res.mpesaReceipt}` : res.message);
    loadBillingData();
    window.setTimeout(() => setCheckoutKey((k) => k + 1), 2500);
  };

  const handleCashCheckout = async () => {
    if (!selectedPlan || isPayingCash) return;
    setIsPayingCash(true);
    try {
      const res = await billingApi.payWithCash({
        planId: selectedPlan.id,
        notes: 'Cash payment for membership plan',
      });
      toast.success('Cash payment recorded', `Receipt ${res.invoiceNumber} issued for ${selectedPlan.name}`);
      loadBillingData();
    } catch (err) {
      toast.error('Cash payment failed', getErrorMessage(err));
    } finally {
      setIsPayingCash(false);
    }
  };

  const handleMpesaCodeCheckout = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedPlan || isPayingMpesa) return;
    const cleanCode = mpesaCode.trim().toUpperCase();
    if (!/^[A-Z0-9]{10}$/.test(cleanCode)) {
      toast.error('Invalid M-Pesa code', 'Enter the 10-character M-Pesa confirmation code (e.g. QKJ4ABC123).');
      return;
    }
    setIsPayingMpesa(true);
    try {
      const res = await billingApi.payWithMpesa({
        planId: selectedPlan.id,
        mpesaReceipt: cleanCode,
        phone: mpesaPhone.trim() || undefined,
        notes: `M-Pesa payment (${cleanCode})`,
      });
      toast.success('M-Pesa payment recorded', `Receipt ${res.invoiceNumber} issued for ${selectedPlan.name}`);
      setMpesaCode('');
      loadBillingData();
    } catch (err) {
      toast.error('M-Pesa payment failed', getErrorMessage(err));
    } finally {
      setIsPayingMpesa(false);
    }
  };

  const handleCashUpgrade = async () => {
    if (!activeSubscription || !upgradeTargetPlanId || isPayingCash) return;
    setIsPayingCash(true);
    try {
      await billingApi.upgradePlanWithCash(activeSubscription.id, {
        newPlanId: upgradeTargetPlanId,
        paymentMethod: 'CASH',
      });
      toast.success('Plan upgraded with cash', 'Your membership tier has been updated.');
      setIsUpgradeModalOpen(false);
      loadBillingData();
    } catch (err) {
      toast.error('Upgrade failed', getErrorMessage(err));
    } finally {
      setIsPayingCash(false);
    }
  };

  const handleMpesaCodeUpgrade = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSubscription || !upgradeTargetPlanId || isPayingMpesa) return;
    const cleanCode = upgradeMpesaCode.trim().toUpperCase();
    if (prorationPreview && prorationPreview.netChargeToday > 0 && !/^[A-Z0-9]{10}$/.test(cleanCode)) {
      toast.error('Invalid M-Pesa code', 'Enter the 10-character M-Pesa confirmation code (e.g. QKJ4ABC123).');
      return;
    }
    setIsPayingMpesa(true);
    try {
      await billingApi.upgradePlanWithCash(activeSubscription.id, {
        newPlanId: upgradeTargetPlanId,
        paymentMethod: 'MPESA',
        mpesaReceipt: cleanCode,
      });
      toast.success('Plan upgraded via M-Pesa', 'Your membership tier has been updated.');
      setUpgradeMpesaCode('');
      setIsUpgradeModalOpen(false);
      loadBillingData();
    } catch (err) {
      toast.error('M-Pesa upgrade failed', getErrorMessage(err));
    } finally {
      setIsPayingMpesa(false);
    }
  };

  const handleFreeze = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSubscription) return;
    try {
      const resumeDate = new Date();
      resumeDate.setDate(resumeDate.getDate() + freezeDays);
      await billingApi.freezeSubscription(activeSubscription.id, {
        freezeStartDate: new Date().toISOString().split('T')[0],
        expectedResumeDate: resumeDate.toISOString().split('T')[0],
        reason: freezeReason,
      });
      setIsFreezeModalOpen(false);
      toast.success('Membership frozen', 'Your active membership days are preserved.');
      loadBillingData();
    } catch (err: any) {
      toast.error('Failed to freeze pass', getErrorMessage(err));
    }
  };

  const handleUnfreeze = async () => {
    if (!activeSubscription) return;
    try {
      await billingApi.unfreezeSubscription(activeSubscription.id);
      toast.success('Membership restored', 'Your membership pass is now ACTIVE.');
      loadBillingData();
    } catch (err: any) {
      toast.error('Failed to unfreeze pass', getErrorMessage(err));
    }
  };

  const handleCancel = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSubscription) return;
    try {
      await billingApi.cancelSubscription(activeSubscription.id, {
        immediately: cancelImmediately,
        reason: cancelReason,
      });
      setIsCancelModalOpen(false);
      toast.success('Subscription updated', 'Your cancellation request has been processed.');
      loadBillingData();
    } catch (err: any) {
      toast.error('Failed to cancel pass', getErrorMessage(err));
    }
  };

  const handleOpenUpgrade = async () => {
    if (!activeSubscription) return;
    const target = plans.find((p) => p.id !== activeSubscription.planId) || plans[0];
    if (target) {
      setUpgradeTargetPlanId(target.id);
      setIsUpgradeModalOpen(true);
      setIsProrationLoading(true);
      try {
        const prev = await billingApi.previewProration(activeSubscription.id, target.id);
        setProrationPreview(prev);
      } catch (err) {
        toast.error('Failed to preview proration', getErrorMessage(err));
      } finally {
        setIsProrationLoading(false);
      }
    }
  };

  const handleTargetPlanChange = async (newPlanId: string) => {
    setUpgradeTargetPlanId(newPlanId);
    if (!activeSubscription) return;
    setIsProrationLoading(true);
    try {
      const prev = await billingApi.previewProration(activeSubscription.id, newPlanId);
      setProrationPreview(prev);
    } catch (err) {
      toast.error('Failed to preview proration', getErrorMessage(err));
    } finally {
      setIsProrationLoading(false);
    }
  };

  const handleUpgradeConfirmed = (res: MpesaPaymentStatusResponse) => {
    toast.success('Membership upgraded', res.message);
    loadBillingData();
    window.setTimeout(() => setIsUpgradeModalOpen(false), 1500);
  };

  const selectedPlan = plans.find((p) => p.id === selectedPlanId);

  const latestMetric = metrics.length > 0 ? metrics[metrics.length - 1] : null;
  const firstMetric = metrics.length > 0 ? metrics[0] : null;
  const weightChange =
    latestMetric?.weightKg && firstMetric?.weightKg
      ? (latestMetric.weightKg - firstMetric.weightKg).toFixed(1)
      : null;

  const activeSubscription = mySubscriptions.find(
    (s) => s.status === 'ACTIVE' || s.status === 'FROZEN' || s.status === 'PAST_DUE'
  ) || mySubscriptions[0];

  return (
    <div className="space-y-8">
      {/* Top Header & Tab Navigation */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">Member Portal</h1>
          <p className="text-slate-400 text-sm mt-1">
            Track workouts, log measurements, manage subscription passes, and download tax receipts
          </p>
        </div>

        {/* Tab Buttons */}
        <div className="flex items-center space-x-2 bg-slate-900 p-1.5 rounded-2xl border border-slate-800 self-start md:self-auto">
          <button
            onClick={() => setActiveTab('fitness')}
            className={`px-4 py-2 rounded-xl text-xs font-semibold flex items-center space-x-2 transition-all ${
              activeTab === 'fitness'
                ? 'bg-blue-600 text-white shadow-lg shadow-blue-600/25'
                : 'text-slate-400 hover:text-white'
            }`}
          >
            <Activity className="w-4 h-4" />
            <span>Fitness & Workouts</span>
          </button>
          <button
            onClick={() => setActiveTab('billing')}
            className={`px-4 py-2 rounded-xl text-xs font-semibold flex items-center space-x-2 transition-all ${
              activeTab === 'billing'
                ? 'bg-emerald-600 text-white shadow-lg shadow-emerald-600/25'
                : 'text-slate-400 hover:text-white'
            }`}
          >
            <CreditCard className="w-4 h-4" />
            <span>Membership & Billing</span>
          </button>
        </div>
      </div>

      {/* TAB 1: FITNESS & WORKOUTS */}
      {activeTab === 'fitness' && (
        <div className="space-y-8">
          <MemberPassAndWaiver memberProfile={memberProfile} onProfileUpdated={loadMemberData} />

          <div className="flex justify-end">
            <button
              onClick={() => setIsLogModalOpen(true)}
              className="px-4 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center space-x-2 shadow-lg shadow-blue-600/25 transition-all"
            >
              <Plus className="w-4 h-4" />
              <span>Log New Measurement</span>
            </button>
          </div>

          {/* Overview Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
              <div className="flex items-center justify-between text-slate-400 mb-2">
                <span className="text-xs font-semibold uppercase tracking-wider">Current Weight</span>
                <Scale className="w-5 h-5 text-blue-400" />
              </div>
              <p className="text-3xl font-black text-white">
                {latestMetric?.weightKg ? `${latestMetric.weightKg} kg` : '--'}
              </p>
              <div className="flex items-center space-x-1 text-[11px] text-emerald-400 mt-1 font-semibold">
                {weightChange && (
                  <>
                    <TrendingDown className="w-3.5 h-3.5" />
                    <span>{weightChange} kg overall change</span>
                  </>
                )}
              </div>
            </div>

            <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
              <div className="flex items-center justify-between text-slate-400 mb-2">
                <span className="text-xs font-semibold uppercase tracking-wider">Body Fat</span>
                <Activity className="w-5 h-5 text-emerald-400" />
              </div>
              <p className="text-3xl font-black text-emerald-400">
                {latestMetric?.bodyFatPercentage ? `${latestMetric.bodyFatPercentage}%` : '--'}
              </p>
              <p className="text-[11px] text-slate-500 mt-1">Bio-impedance scan</p>
            </div>

            <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
              <div className="flex items-center justify-between text-slate-400 mb-2">
                <span className="text-xs font-semibold uppercase tracking-wider">Waistline</span>
                <Scale className="w-5 h-5 text-indigo-400" />
              </div>
              <p className="text-3xl font-black text-white">
                {latestMetric?.waistCm ? `${latestMetric.waistCm} cm` : '--'}
              </p>
              <p className="text-[11px] text-slate-500 mt-1">Circumference metric</p>
            </div>

            <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
              <div className="flex items-center justify-between text-slate-400 mb-2">
                <span className="text-xs font-semibold uppercase tracking-wider">Gym Check-ins</span>
                <CalendarCheck className="w-5 h-5 text-cyan-400" />
              </div>
              <p className="text-3xl font-black text-cyan-400">
                {memberProfile?.totalCheckIns ?? 0}
              </p>
              <p className="text-[11px] text-slate-500 mt-1">Total verified visits</p>
            </div>
          </div>

          {/* Progress Trend Graph (Recharts) */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800/80 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-bold text-white">Weight & Body Fat Progression</h2>
                <p className="text-xs text-slate-400">Time-series tracking of physical body composition</p>
              </div>
            </div>

            <div className="h-72 w-full pt-4">
              <ResponsiveContainer width="100%" height="100%">
                <AreaChart data={metrics} margin={{ top: 10, right: 30, left: 0, bottom: 0 }}>
                  <defs>
                    <linearGradient id="weightGrad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="#3b82f6" stopOpacity={0.4} />
                      <stop offset="95%" stopColor="#3b82f6" stopOpacity={0.0} />
                    </linearGradient>
                    <linearGradient id="fatGrad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="#10b981" stopOpacity={0.3} />
                      <stop offset="95%" stopColor="#10b981" stopOpacity={0.0} />
                    </linearGradient>
                  </defs>
                  <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                  <XAxis dataKey="recordedDate" stroke="#64748b" textAnchor="end" fontSize={11} />
                  <YAxis stroke="#64748b" fontSize={11} domain={['dataMin - 2', 'dataMax + 2']} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#0f172a',
                      borderColor: '#334155',
                      borderRadius: '12px',
                      fontSize: '12px',
                    }}
                  />
                  <Area
                    type="monotone"
                    dataKey="weightKg"
                    name="Weight (kg)"
                    stroke="#3b82f6"
                    strokeWidth={3}
                    fillOpacity={1}
                    fill="url(#weightGrad)"
                  />
                  <Line
                    type="monotone"
                    dataKey="bodyFatPercentage"
                    name="Body Fat %"
                    stroke="#10b981"
                    strokeWidth={2}
                    dot={{ r: 4 }}
                  />
                </AreaChart>
              </ResponsiveContainer>
            </div>
          </div>

          {/* Member Assigned Workout Plans */}
          <div className="space-y-4">
            <h2 className="text-lg font-bold text-white flex items-center space-x-2">
              <Dumbbell className="w-5 h-5 text-indigo-400" />
              <span>My Training Routines</span>
            </h2>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              {routines.map((routine) => (
                <div key={routine.id} className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-4">
                  <div className="flex items-center justify-between">
                    <div>
                      <h3 className="text-base font-bold text-white">{routine.title}</h3>
                      <span className="text-xs text-blue-400 font-medium">Assigned by {routine.trainerName}</span>
                    </div>
                    <span className="text-xs font-semibold px-2.5 py-1 rounded-lg bg-blue-500/10 text-blue-400">
                      {routine.dayOfWeek}
                    </span>
                  </div>

                  {routine.notes && (
                    <p className="text-xs text-slate-400 italic bg-slate-900/50 p-2.5 rounded-xl border border-slate-800">
                      "{routine.notes}"
                    </p>
                  )}

                  <div className="space-y-2 pt-2 border-t border-slate-800">
                    {routine.items.map((item, idx) => (
                      <div
                        key={idx}
                        className="flex items-center justify-between text-xs py-2 px-3 rounded-xl bg-slate-900/60 border border-slate-800/60"
                      >
                        <span className="font-bold text-slate-200">{item.exerciseName}</span>
                        <span className="text-slate-400 font-mono">
                          {item.sets} sets × {item.targetReps} reps ({item.targetWeightKg ?? 0} kg)
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>

          {memberProfile?.memberProfileId && (
            <WorkoutLoggerSection memberProfileId={memberProfile.memberProfileId} routines={routines} />
          )}
        </div>
      )}

      {/* TAB 2: MY MEMBERSHIP & BILLING (PHASE 2 ENGINE) */}
      {activeTab === 'billing' && (
        <div className="space-y-8">
          {/* Active Membership Status Card */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800/80 bg-gradient-to-br from-slate-900/90 to-slate-950/90">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
              <div className="space-y-2">
                <div className="flex items-center space-x-3">
                  <span className="text-xs font-semibold uppercase tracking-wider text-slate-400">Active Pass</span>
                  {activeSubscription ? (
                    <span
                      className={`px-3 py-1 rounded-full text-xs font-bold border ${
                        activeSubscription.status === 'ACTIVE'
                          ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                          : activeSubscription.status === 'FROZEN'
                          ? 'bg-sky-500/10 text-sky-400 border-sky-500/30'
                          : activeSubscription.status === 'PAST_DUE'
                          ? 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                          : 'bg-red-500/10 text-red-400 border-red-500/30'
                      }`}
                    >
                      {activeSubscription.status}
                    </span>
                  ) : (
                    <span className="px-3 py-1 rounded-full text-xs font-bold bg-slate-800 text-slate-400">
                      NO ACTIVE PASS
                    </span>
                  )}
                </div>

                <h2 className="text-2xl font-black text-white">
                  {activeSubscription?.planName || 'Standard Membership'}
                </h2>

                <p className="text-xs text-slate-400">
                  {activeSubscription ? (
                    <>
                      Billing Period: <span className="text-slate-200">{activeSubscription.startDate}</span> to{' '}
                      <span className="text-slate-200">{activeSubscription.endDate}</span> ·{' '}
                      <strong className="text-emerald-400">{activeSubscription.daysRemaining} days remaining</strong>
                    </>
                  ) : (
                    'Purchase or renew your gym membership pass below.'
                  )}
                </p>

                {activeSubscription?.status === 'FROZEN' && (
                  <div className="p-3 bg-sky-950/40 border border-sky-800/50 rounded-xl text-xs text-sky-300">
                    Pass paused: {activeSubscription.freezeReason || 'Vacation/Injury pause'}. Expiry date is frozen until you resume.
                  </div>
                )}
              </div>

              {/* Lifecycle Actions */}
              {activeSubscription && (
                <div className="flex flex-wrap items-center gap-2">
                  {activeSubscription.status === 'FROZEN' ? (
                    <button
                      onClick={handleUnfreeze}
                      className="px-4 py-2.5 rounded-xl bg-sky-600 hover:bg-sky-500 text-white text-xs font-semibold flex items-center space-x-1.5 shadow-lg shadow-sky-600/25 transition-all"
                    >
                      <PlayCircle className="w-4 h-4" />
                      <span>Resume Membership Pass</span>
                    </button>
                  ) : activeSubscription.status === 'ACTIVE' ? (
                    <>
                      <button
                        onClick={() => setIsFreezeModalOpen(true)}
                        className="px-3.5 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-sky-400 border border-sky-500/30 text-xs font-semibold flex items-center space-x-1.5 transition-all"
                      >
                        <PauseCircle className="w-4 h-4" />
                        <span>Freeze Pass</span>
                      </button>
                      <button
                        onClick={handleOpenUpgrade}
                        className="px-3.5 py-2 rounded-xl bg-purple-600/20 hover:bg-purple-600/30 text-purple-300 border border-purple-500/30 text-xs font-semibold flex items-center space-x-1.5 transition-all"
                      >
                        <TrendingUp className="w-4 h-4" />
                        <span>Upgrade / Change Tier</span>
                      </button>
                      <button
                        onClick={() => setIsCancelModalOpen(true)}
                        className="px-3 py-2 rounded-xl bg-slate-800 hover:bg-red-950/40 text-slate-400 hover:text-red-400 border border-slate-700 text-xs font-semibold flex items-center space-x-1.5 transition-all"
                      >
                        <XCircle className="w-4 h-4" />
                        <span>Cancel Pass</span>
                      </button>
                    </>
                  ) : null}
                </div>
              )}
            </div>
          </div>

          {/* Buy or renew with M-Pesa or Cash */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div>
                <div className="flex items-center space-x-2 text-emerald-400 mb-1">
                  <CreditCard className="w-5 h-5" aria-hidden />
                  <h3 className="text-lg font-bold text-white">Choose Your Favourable Membership Plan</h3>
                </div>
                <p className="text-xs text-slate-400">
                  Select a gym membership plan below (prices set by the Super Admin) and pay via M-Pesa or Cash.
                </p>
              </div>

              <div className="flex items-center space-x-1.5 bg-slate-900 p-1.5 rounded-xl border border-slate-800 self-start">
                <button
                  type="button"
                  onClick={() => setMemberPaymentMethod('MPESA')}
                  className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 ${
                    memberPaymentMethod === 'MPESA'
                      ? 'bg-emerald-600 text-white shadow'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  <Smartphone className="w-3.5 h-3.5" />
                  <span>M-Pesa Payment</span>
                </button>
                <button
                  type="button"
                  onClick={() => setMemberPaymentMethod('CASH')}
                  className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 ${
                    memberPaymentMethod === 'CASH'
                      ? 'bg-blue-600 text-white shadow'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  <CreditCard className="w-3.5 h-3.5" />
                  <span>Cash Payment</span>
                </button>
              </div>
            </div>

            {plans.length === 0 ? (
              <div className="p-8 rounded-2xl bg-slate-900/60 border border-slate-800 text-center space-y-2">
                <p className="text-sm font-bold text-white">No membership plans available yet</p>
                <p className="text-xs text-slate-400">
                  The Super Admin has not published gym membership plans and prices yet. Please check back shortly.
                </p>
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-3 gap-4" role="radiogroup" aria-label="Membership plan">
                {plans.map((p) => (
                  <button
                    type="button"
                    role="radio"
                    aria-checked={selectedPlanId === p.id}
                    key={p.id}
                    onClick={() => setSelectedPlanId(p.id)}
                    className={`text-left p-5 rounded-2xl border transition-all focus-ring ${
                      selectedPlanId === p.id
                        ? 'border-emerald-500 bg-emerald-500/10 shadow-lg shadow-emerald-500/10'
                        : 'border-slate-800 bg-slate-900/60 hover:border-slate-700'
                    }`}
                  >
                    <div className="flex justify-between items-start mb-2">
                      <h4 className="font-bold text-white text-sm">{p.name}</h4>
                      {p.isPopular && (
                        <span className="px-2 py-0.5 rounded-full bg-blue-500/20 text-blue-400 text-[10px] font-bold">
                          Best Value
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-slate-400 line-clamp-2 mb-4">{p.description}</p>
                    <div className="flex items-baseline space-x-1">
                      <span className="text-2xl font-black text-white">{formatCurrency(p.price)}</span>
                      <span className="text-xs text-slate-400">/ {p.durationDays} days</span>
                    </div>
                  </button>
                ))}
              </div>
            )}

            {selectedPlan && memberPaymentMethod === 'CASH' && (
              <div className="max-w-md p-5 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-4">
                <div className="flex items-center justify-between text-sm">
                  <span className="text-slate-400">Selected Plan</span>
                  <span className="font-bold text-white">
                    {selectedPlan.name} ({selectedPlan.durationDays} days)
                  </span>
                </div>
                <div className="flex items-center justify-between text-sm">
                  <span className="text-slate-400">Cash Amount</span>
                  <span className="text-lg font-extrabold text-emerald-400">{formatCurrency(selectedPlan.price)}</span>
                </div>
                <button
                  type="button"
                  disabled={isPayingCash}
                  onClick={handleCashCheckout}
                  className="w-full py-3 px-4 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold shadow-lg shadow-blue-600/25 disabled:opacity-50 transition-all"
                >
                  {isPayingCash ? 'Recording Cash Payment...' : `Pay ${formatCurrency(selectedPlan.price)} in Cash`}
                </button>
              </div>
            )}

            {selectedPlan && memberPaymentMethod === 'MPESA' && (
              <div className="max-w-md space-y-4">
                {paymentOptions?.mpesa && !useMpesaCodeMode ? (
                  <div className="p-5 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-4">
                    <MpesaPayment
                      key={`${selectedPlan.id}-${checkoutKey}`}
                      purpose="MEMBERSHIP"
                      planId={selectedPlan.id}
                      amount={selectedPlan.price}
                      defaultPhone={user?.phone ?? ''}
                      payerLabel="you"
                      onSuccess={handlePaymentConfirmed}
                    />
                    <button
                      type="button"
                      onClick={() => setUseMpesaCodeMode(true)}
                      className="w-full text-center text-xs text-emerald-400 hover:text-emerald-300 font-semibold"
                    >
                      Already paid via M-Pesa? Enter confirmation code instead
                    </button>
                  </div>
                ) : (
                  <form
                    onSubmit={handleMpesaCodeCheckout}
                    className="p-5 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-4"
                  >
                    <div className="flex items-center justify-between text-sm">
                      <span className="text-slate-400">Selected Plan</span>
                      <span className="font-bold text-white">
                        {selectedPlan.name} ({selectedPlan.durationDays} days)
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-sm">
                      <span className="text-slate-400">M-Pesa Amount</span>
                      <span className="text-lg font-extrabold text-emerald-400">
                        {formatCurrency(selectedPlan.price)}
                      </span>
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1">
                        M-Pesa Phone Number
                      </label>
                      <input
                        type="tel"
                        value={mpesaPhone}
                        onChange={(e) => setMpesaPhone(e.target.value)}
                        placeholder="e.g. 0712 345 678"
                        className="w-full px-3 py-2.5 bg-slate-950 border border-slate-700 rounded-xl text-white text-sm font-mono focus:outline-none focus:border-emerald-500"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1">
                        M-Pesa Confirmation Code (10 characters)
                      </label>
                      <input
                        type="text"
                        required
                        maxLength={10}
                        pattern="[A-Za-z0-9]{10}"
                        value={mpesaCode}
                        onChange={(e) => setMpesaCode(e.target.value.toUpperCase())}
                        placeholder="e.g. QKJ4ABC123"
                        className="w-full px-3 py-2.5 bg-slate-950 border border-slate-700 rounded-xl text-white text-sm font-mono tracking-widest focus:outline-none focus:border-emerald-500"
                      />
                    </div>
                    <button
                      type="submit"
                      disabled={isPayingMpesa}
                      className="w-full py-3 px-4 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold shadow-lg shadow-emerald-600/25 disabled:opacity-50 transition-all flex items-center justify-center gap-2"
                    >
                      <Smartphone className="w-4 h-4" />
                      <span>
                        {isPayingMpesa
                          ? 'Confirming M-Pesa Payment...'
                          : `Complete M-Pesa Payment (${formatCurrency(selectedPlan.price)})`}
                      </span>
                    </button>
                    {paymentOptions?.mpesa && (
                      <button
                        type="button"
                        onClick={() => setUseMpesaCodeMode(false)}
                        className="w-full text-center text-xs text-slate-400 hover:text-white font-semibold"
                      >
                        Send M-Pesa STK prompt to phone instead
                      </button>
                    )}
                  </form>
                )}
              </div>
            )}
          </div>

          {/* Tax Invoices & Downloadable PDF Receipts */}
          <div className="glass-panel rounded-3xl border border-slate-800 overflow-hidden space-y-4 p-6">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-lg font-bold text-white flex items-center space-x-2">
                  <Receipt className="w-5 h-5 text-cyan-400" />
                  <span>My Tax Invoices & Receipts</span>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Download official PDF receipts for your membership payments
                </p>
              </div>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-slate-300">
                <thead className="bg-slate-900/80 text-xs font-semibold uppercase text-slate-400 border-b border-slate-800">
                  <tr>
                    <th className="p-3.5">Invoice #</th>
                    <th className="p-3.5">Date</th>
                    <th className="p-3.5">Plan / Description</th>
                    <th className="p-3.5">Amount</th>
                    <th className="p-3.5">Payment Method</th>
                    <th className="p-3.5">Status</th>
                    <th className="p-3.5 text-right">PDF Receipt</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60 font-medium text-xs">
                  {myInvoices.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="p-6 text-center text-slate-500">
                        No previous invoices on record.
                      </td>
                    </tr>
                  ) : (
                    myInvoices.map((inv) => (
                      <tr key={inv.id} className="hover:bg-slate-900/40">
                        <td className="p-3.5 font-mono font-bold text-cyan-400">{inv.invoiceNumber}</td>
                        <td className="p-3.5 text-slate-400">
                          {new Date(inv.issueDate || inv.paidAt || Date.now()).toLocaleDateString()}
                        </td>
                        <td className="p-3.5 text-slate-200">{inv.planName}</td>
                        <td className="p-3.5 font-bold text-emerald-400">{formatCurrency(inv.totalAmount)}</td>
                        <td className="p-3.5">
                          <span className="px-2 py-0.5 rounded-md bg-slate-800 text-slate-300 text-[10px] font-semibold">
                            {inv.paymentMethod}
                          </span>
                        </td>
                        <td className="p-3.5">
                          <span
                            className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                              inv.status === 'PAID'
                                ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/30'
                                : 'bg-amber-500/10 text-amber-400 border border-amber-500/30'
                            }`}
                          >
                            {inv.status}
                          </span>
                        </td>
                        <td className="p-3.5 text-right">
                          <button
                            onClick={() => handleDownloadInvoicePdf(inv.id, inv.invoiceNumber)}
                            className="px-3 py-1.5 bg-blue-600/10 hover:bg-blue-600/20 text-blue-400 border border-blue-500/30 rounded-lg text-xs font-semibold inline-flex items-center space-x-1.5 transition-colors"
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
          </div>

          {memberProfile?.memberProfileId && (
            <WorkoutLoggerSection memberProfileId={memberProfile.memberProfileId} routines={routines} />
          )}
        </div>
      )}

      {/* Log Measurement Modal */}
      {isLogModalOpen && (
        <div className="fixed inset-0 !mt-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <h3 className="text-lg font-bold text-white mb-1">Record Body Metric</h3>
            <p className="text-xs text-slate-400 mb-4">Log today's weigh-in and body measurements</p>

            <form onSubmit={handleRecordMetric} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 mb-1">Weight (kg)</label>
                <input
                  type="number"
                  step="0.1"
                  value={weightKg}
                  onChange={(e) => setWeightKg(e.target.value)}
                  required
                  className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 mb-1">Body Fat %</label>
                <input
                  type="number"
                  step="0.1"
                  value={bodyFat}
                  onChange={(e) => setBodyFat(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 mb-1">Waist (cm)</label>
                <input
                  type="number"
                  step="0.5"
                  value={waistCm}
                  onChange={(e) => setWaistCm(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 mb-1">Notes</label>
                <input
                  type="text"
                  value={metricNotes}
                  onChange={(e) => setMetricNotes(e.target.value)}
                  placeholder="e.g. morning weigh-in, feeling energized"
                  className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
                />
              </div>

              <div className="flex items-center space-x-3 pt-4 border-t border-slate-800">
                <button
                  type="button"
                  onClick={() => setIsLogModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white text-xs font-semibold"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/25"
                >
                  Save Entry
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* FREEZE MODAL */}
      {isFreezeModalOpen && activeSubscription && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-sky-400 mb-3">
              <PauseCircle className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Freeze My Membership Pass</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Pausing membership saves your remaining active days. You can resume at any time.
            </p>
            <form onSubmit={handleFreeze} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Days to Pause</label>
                <input
                  type="number"
                  min="7"
                  max="90"
                  required
                  value={freezeDays}
                  onChange={(e) => setFreezeDays(parseInt(e.target.value) || 14)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Reason</label>
                <select
                  value={freezeReason}
                  onChange={(e) => setFreezeReason(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  <option value="Vacation / Travel">Vacation / Travel</option>
                  <option value="Medical injury or recovery">Medical injury or recovery</option>
                  <option value="Work travel / Study">Work travel / Study</option>
                  <option value="Personal pause">Personal pause</option>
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

      {/* UPGRADE MODAL */}
      <Modal
        open={isUpgradeModalOpen && !!activeSubscription}
        title="Change plan"
        description="Your remaining days are credited toward the new plan. You only pay the difference."
        onClose={() => setIsUpgradeModalOpen(false)}
      >
        {activeSubscription && (
          <div className="space-y-4">
            <div>
              <label htmlFor="upgrade-plan" className="block text-xs font-semibold text-slate-300 uppercase mb-1">
                New plan
              </label>
              <select
                id="upgrade-plan"
                value={upgradeTargetPlanId}
                onChange={(e) => handleTargetPlanChange(e.target.value)}
                className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm"
              >
                {plans
                  .filter((p) => p.id !== activeSubscription.planId)
                  .map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} — {formatCurrency(p.price)} ({p.durationDays} days)
                    </option>
                  ))}
              </select>
            </div>

            {isProrationLoading ? (
              <div className="p-3 bg-slate-900/60 rounded-xl border border-slate-800 text-center text-xs text-slate-400">
                Calculating your credit…
              </div>
            ) : prorationPreview ? (
              <>
                <div className="p-3 bg-slate-900/60 rounded-xl border border-slate-800 space-y-1.5 text-xs">
                  <div className="flex justify-between text-slate-400">
                    <span>Credit for {prorationPreview.remainingDays} unused days</span>
                    <span className="text-emerald-400 font-semibold">−{formatCurrency(prorationPreview.unusedCredit)}</span>
                  </div>
                  <div className="flex justify-between text-slate-400">
                    <span>New plan price</span>
                    <span className="text-white font-semibold">{formatCurrency(prorationPreview.newPlanPrice)}</span>
                  </div>
                  <div className="pt-1.5 border-t border-slate-800 flex justify-between font-bold">
                    <span className="text-white">To pay today</span>
                    <span className="text-purple-400">{formatCurrency(prorationPreview.netChargeToday)}</span>
                  </div>
                </div>
                <div className="space-y-3">
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => setUpgradePaymentMethod('MPESA')}
                      className={`py-2 rounded-xl text-xs font-semibold border ${
                        upgradePaymentMethod === 'MPESA'
                          ? 'bg-emerald-600 border-emerald-500 text-white'
                          : 'bg-slate-900 border-slate-700 text-slate-400 hover:text-white'
                      }`}
                    >
                      M-Pesa Payment
                    </button>
                    <button
                      type="button"
                      onClick={() => setUpgradePaymentMethod('CASH')}
                      className={`py-2 rounded-xl text-xs font-semibold border ${
                        upgradePaymentMethod === 'CASH'
                          ? 'bg-blue-600 border-blue-500 text-white'
                          : 'bg-slate-900 border-slate-700 text-slate-400 hover:text-white'
                      }`}
                    >
                      Cash Payment
                    </button>
                  </div>

                  {upgradePaymentMethod === 'CASH' ? (
                    <button
                      type="button"
                      disabled={isPayingCash}
                      onClick={handleCashUpgrade}
                      className="w-full py-2.5 px-4 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold shadow-lg shadow-blue-600/25 disabled:opacity-50"
                    >
                      {isPayingCash ? 'Upgrading...' : `Pay ${formatCurrency(prorationPreview.netChargeToday)} in Cash & Upgrade`}
                    </button>
                  ) : paymentOptions?.mpesa && prorationPreview.netChargeToday > 0 ? (
                    <MpesaPayment
                      key={upgradeTargetPlanId}
                      purpose="UPGRADE"
                      planId={upgradeTargetPlanId}
                      subscriptionId={activeSubscription.id}
                      amount={prorationPreview.netChargeToday}
                      defaultPhone={user?.phone ?? ''}
                      payerLabel="you"
                      onSuccess={handleUpgradeConfirmed}
                      onCancel={() => setIsUpgradeModalOpen(false)}
                    />
                  ) : (
                    <form onSubmit={handleMpesaCodeUpgrade} className="space-y-3">
                      {prorationPreview.netChargeToday > 0 && (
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
                      <button
                        type="submit"
                        disabled={isPayingMpesa}
                        className="w-full py-2.5 px-4 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold shadow-lg shadow-emerald-600/25 disabled:opacity-50"
                      >
                        {isPayingMpesa
                          ? 'Upgrading...'
                          : `Pay ${formatCurrency(prorationPreview.netChargeToday)} via M-Pesa & Upgrade`}
                      </button>
                    </form>
                  )}
                </div>
              </>
            ) : null}
          </div>
        )}
      </Modal>

      {/* CANCEL MODAL */}
      {isCancelModalOpen && activeSubscription && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-red-400 mb-3">
              <XCircle className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Cancel Pass</h3>
            </div>
            <form onSubmit={handleCancel} className="space-y-4">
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
                        ? 'Revokes access immediately.'
                        : `Retains access until current period end date (${activeSubscription.endDate}).`}
                    </span>
                  </div>
                </label>
              </div>
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Reason</label>
                <input
                  type="text"
                  required
                  value={cancelReason}
                  onChange={(e) => setCancelReason(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                />
              </div>
              <div className="flex space-x-3 pt-2">
                <button
                  type="button"
                  onClick={() => setIsCancelModalOpen(false)}
                  className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 text-xs font-semibold hover:bg-slate-800"
                >
                  Keep Pass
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
    </div>
  );
};
