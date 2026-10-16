import React, { useState, useEffect } from 'react';
import { useAuth } from '../../context/AuthContext';
import { monitoringApi, workoutApi, memberApi, billingApi, getErrorMessage } from '../../api/client';
import { useToast } from '../../components/ui/Toast';
import {
  BodyMetric,
  WorkoutRoutine,
  SubscriptionResponse,
  InvoiceResponse,
  MembershipPlan,
  ProrationPreviewResponse,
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
  ShieldCheck,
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
  const [feedback, setFeedback] = useState<string | null>(null);

  // Billing & Subscriptions State (Phase 2)
  const [mySubscriptions, setMySubscriptions] = useState<SubscriptionResponse[]>([]);
  const [myInvoices, setMyInvoices] = useState<InvoiceResponse[]>([]);
  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState<string>('');
  const [checkoutGateway, setCheckoutGateway] = useState<'STRIPE' | 'MPESA'>('STRIPE');
  const [mpesaPhone, setMpesaPhone] = useState(user?.phone ?? '');
  const [isCheckoutLoading, setIsCheckoutLoading] = useState(false);
  const [checkoutResult, setCheckoutResult] = useState<string | null>(null);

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

      setFeedback('New measurement recorded successfully!');
      setIsLogModalOpen(false);
      loadMemberData();
      setTimeout(() => setFeedback(null), 3500);
    } catch (err) {
      toast.error('Failed to record metric', getErrorMessage(err));
    }
  };

  const handleDownloadInvoicePdf = async (invoiceId: string, invoiceNumber: string) => {
    try {
      await billingApi.downloadInvoicePdf(invoiceId, invoiceNumber);
      setFeedback(`Downloaded official PDF for Invoice ${invoiceNumber}`);
      setTimeout(() => setFeedback(null), 3500);
    } catch (err) {
      toast.error('Failed to download invoice PDF', getErrorMessage(err));
    }
  };

  const handleInitiateCheckout = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedPlanId) return;
    setIsCheckoutLoading(true);
    setCheckoutResult(null);
    try {
      const res = await billingApi.createHostedCheckout({
        planId: selectedPlanId,
        gateway: checkoutGateway,
        phone: checkoutGateway === 'MPESA' ? mpesaPhone : undefined,
      });

      if (checkoutGateway === 'STRIPE') {
        setCheckoutResult(`Hosted Checkout Session initialized! Redirecting to secure gateway... (URL: ${res.checkoutUrl})`);
      } else {
        setCheckoutResult(`M-Pesa STK push dispatched to ${mpesaPhone}! Enter your PIN on your mobile device to complete payment.`);
      }
      loadBillingData();
    } catch (err: any) {
      toast.error('Checkout failed', getErrorMessage(err));
      setFeedback(null);
    } finally {
      setIsCheckoutLoading(false);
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
      setFeedback('Your membership pass has been frozen. Active days are preserved.');
      setTimeout(() => setFeedback(null), 3500);
      loadBillingData();
    } catch (err: any) {
      toast.error('Failed to freeze pass', getErrorMessage(err));
    }
  };

  const handleUnfreeze = async () => {
    if (!activeSubscription) return;
    try {
      await billingApi.unfreezeSubscription(activeSubscription.id);
      setFeedback('Your membership pass has been restored to ACTIVE!');
      setTimeout(() => setFeedback(null), 3500);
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
      setFeedback('Your subscription cancellation request has been processed.');
      setTimeout(() => setFeedback(null), 3500);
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

  const handleConfirmUpgrade = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSubscription || !upgradeTargetPlanId) return;
    try {
      await billingApi.upgradePlan(activeSubscription.id, {
        newPlanId: upgradeTargetPlanId,
      });
      setIsUpgradeModalOpen(false);
      setFeedback('Membership successfully upgraded with unused credit applied!');
      setTimeout(() => setFeedback(null), 3500);
      loadBillingData();
    } catch (err: any) {
      toast.error('Failed to apply upgrade', getErrorMessage(err));
    }
  };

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

      {feedback && (
        <div className="p-4 rounded-2xl bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-sm font-semibold flex items-center space-x-2">
          <CheckCircle2 className="w-5 h-5 text-emerald-400" />
          <span>{feedback}</span>
        </div>
      )}

      {/* TAB 1: FITNESS & WORKOUTS */}
      {activeTab === 'fitness' && (
        <div className="space-y-8">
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

          {/* Online Hosted Checkout & Card Tokenization */}
          <div className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-6">
            <div>
              <div className="flex items-center space-x-2 text-emerald-400 mb-1">
                <ShieldCheck className="w-5 h-5" />
                <h3 className="text-lg font-bold text-white">Purchase or Renew Pass</h3>
              </div>
              <p className="text-xs text-slate-400">
                PCI-DSS Level 1 Compliant. Card data is tokenized securely and never touches our servers.
              </p>
            </div>

            <form onSubmit={handleInitiateCheckout} className="space-y-6">
              {/* Plan Picker Cards */}
              <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                {plans.map((p) => (
                  <div
                    key={p.id}
                    onClick={() => setSelectedPlanId(p.id)}
                    className={`p-5 rounded-2xl border cursor-pointer transition-all ${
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
                      <span className="text-2xl font-black text-white">${p.price.toFixed(2)}</span>
                      <span className="text-xs text-slate-400">/ {p.durationDays} days</span>
                    </div>
                  </div>
                ))}
              </div>

              {/* Gateway Selector */}
              <div className="space-y-3">
                <label className="block text-xs font-semibold text-slate-300 uppercase">
                  Select Secure Payment Method
                </label>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div
                    onClick={() => setCheckoutGateway('STRIPE')}
                    className={`p-4 rounded-2xl border cursor-pointer flex items-center space-x-3 transition-all ${
                      checkoutGateway === 'STRIPE'
                        ? 'border-blue-500 bg-blue-500/10'
                        : 'border-slate-800 bg-slate-900/60 hover:border-slate-700'
                    }`}
                  >
                    <CreditCard className="w-6 h-6 text-blue-400" />
                    <div>
                      <h5 className="font-bold text-white text-xs">Stripe Hosted Checkout / Card Tokenization</h5>
                      <p className="text-[11px] text-slate-400">Supports Visa, Mastercard, Apple Pay, Google Pay</p>
                    </div>
                  </div>

                  <div
                    onClick={() => setCheckoutGateway('MPESA')}
                    className={`p-4 rounded-2xl border cursor-pointer flex items-center space-x-3 transition-all ${
                      checkoutGateway === 'MPESA'
                        ? 'border-emerald-500 bg-emerald-500/10'
                        : 'border-slate-800 bg-slate-900/60 hover:border-slate-700'
                    }`}
                  >
                    <Smartphone className="w-6 h-6 text-emerald-400" />
                    <div>
                      <h5 className="font-bold text-white text-xs">M-Pesa Mobile Money (Daraja STK Push)</h5>
                      <p className="text-[11px] text-slate-400">Prompt directly sent to your phone</p>
                    </div>
                  </div>
                </div>
              </div>

              {checkoutGateway === 'MPESA' && (
                <div className="max-w-sm space-y-1">
                  <label className="block text-xs font-semibold text-slate-300">
                    M-Pesa Safaricom Phone Number
                  </label>
                  <input
                    type="tel"
                    required
                    value={mpesaPhone}
                    onChange={(e) => setMpesaPhone(e.target.value)}
                    placeholder="254712345678"
                    className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs focus:outline-none focus:border-emerald-500 font-mono"
                  />
                  <span className="text-[11px] text-slate-500 block">Format: 254XXXXXXXXX</span>
                </div>
              )}

              {checkoutResult && (
                <div className="p-4 rounded-2xl bg-blue-500/15 border border-blue-500/30 text-blue-300 text-xs">
                  {checkoutResult}
                </div>
              )}

              <button
                type="submit"
                disabled={isCheckoutLoading}
                className="px-6 py-3 rounded-xl bg-gradient-to-r from-emerald-600 to-teal-600 hover:from-emerald-500 hover:to-teal-500 text-white text-xs font-bold shadow-lg shadow-emerald-600/25 flex items-center space-x-2 transition-all disabled:opacity-50"
              >
                {isCheckoutLoading ? (
                  <span>Processing Checkout...</span>
                ) : (
                  <>
                    <CreditCard className="w-4 h-4" />
                    <span>Proceed to Secure Checkout</span>
                  </>
                )}
              </button>
            </form>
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
                        <td className="p-3.5 font-bold text-emerald-400">${inv.totalAmount.toFixed(2)}</td>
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
      {isUpgradeModalOpen && activeSubscription && (
        <div className="fixed inset-0 !mt-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="glass-panel w-full max-w-md p-6 rounded-3xl border border-slate-800 shadow-2xl">
            <div className="flex items-center space-x-2 text-purple-400 mb-3">
              <TrendingUp className="w-5 h-5" />
              <h3 className="text-lg font-bold text-white">Upgrade Pass with Proration</h3>
            </div>
            <p className="text-xs text-slate-400 mb-4">
              Your remaining active days will be automatically credited toward the price of your new plan.
            </p>
            <form onSubmit={handleConfirmUpgrade} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase mb-1">Select New Tier</label>
                <select
                  value={upgradeTargetPlanId}
                  onChange={(e) => handleTargetPlanChange(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-xl text-white text-xs"
                >
                  {plans.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} — ${p.price.toFixed(2)} ({p.durationDays} days)
                    </option>
                  ))}
                </select>
              </div>

              {isProrationLoading ? (
                <div className="p-3 bg-slate-900/60 rounded-xl border border-slate-800 text-center text-xs text-slate-400">
                  Calculating proration credit...
                </div>
              ) : prorationPreview ? (
                <div className="p-3 bg-slate-900/60 rounded-xl border border-slate-800 space-y-1.5 text-xs">
                  <div className="flex justify-between text-slate-400">
                    <span>Unused Credit ({prorationPreview.remainingDays} days):</span>
                    <span className="text-emerald-400 font-semibold">-${prorationPreview.unusedCredit.toFixed(2)}</span>
                  </div>
                  <div className="flex justify-between text-slate-400">
                    <span>New Tier Price:</span>
                    <span className="text-white font-semibold">${prorationPreview.newPlanPrice.toFixed(2)}</span>
                  </div>
                  <div className="pt-1.5 border-t border-slate-800 flex justify-between font-bold">
                    <span className="text-white">Amount Due Today:</span>
                    <span className="text-purple-400">${prorationPreview.netChargeToday.toFixed(2)}</span>
                  </div>
                </div>
              ) : null}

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
                  Confirm & Switch Tier
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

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
