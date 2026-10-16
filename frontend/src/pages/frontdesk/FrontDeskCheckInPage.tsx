import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { checkInApi, billingApi, parseApiError, getErrorMessage } from '../../api/client';
import { MemberSearchResponse, CheckInResponse, MembershipPlan, CheckInDeniedDetails } from '../../types';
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
import { Search, UserCheck, CreditCard, Clock, ShieldAlert, ShieldCheck, User as UserIcon, X } from 'lucide-react';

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
  const isAdmin = hasRole(['ROLE_SUPER_ADMIN', 'ROLE_ADMIN']);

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
    if (isAdmin) {
      billingApi
        .getPlans()
        .then((data) => {
          setPlans(data);
          if (data.length > 0) setSelectedPlanId(data[0].id);
        })
        .catch((err) => toast.error("Couldn't load membership plans", getErrorMessage(err)));
    }
  }, [isAdmin, loadTodayCheckIns, toast]);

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
    runSearch(searchQuery.trim());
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
    setPaymentMethod(paymentOptions?.mpesa ? 'MPESA_PROMPT' : 'CASH');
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
      e.key === 'Enter' &&
      !isSearching &&
      resultsFor === searchQuery.trim() &&
      searchResults.length === 1
    ) {
      e.preventDefault();
      handleCheckIn(searchResults[0]);
    }
  };

  const overrideCount = todayCheckIns.filter((c) => c.accessOverride).length;

  return (
    <div className="space-y-6 lg:space-y-8">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">Front-Desk Check-in</h1>
          <p className="text-slate-400 text-sm mt-1">Find a member, confirm their membership, and log the visit.</p>
        </div>
        <div className="flex items-center gap-3">
          <div className="flex items-center space-x-3 bg-slate-900/80 border border-slate-800 px-4 py-2.5 rounded-2xl">
            <Clock className="w-5 h-5 text-blue-400" aria-hidden />
            <div>
              <p className="text-xs text-slate-400 font-medium">Today's visits</p>
              <p className="text-lg font-bold text-white leading-tight tabular-nums">{todayCheckIns.length}</p>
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

      {/* Search */}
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
                          <span className="text-xs text-slate-400">
                            {member.planName}
                            {member.planEndDate && member.accessGranted && ` · ${member.daysRemaining} days left`}
                            {member.planEndDate && !member.accessGranted && ` · ended ${member.planEndDate}`}
                          </span>
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-2.5 sm:self-center">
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

                      {isAdmin && (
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
                    </p>
                    <p className="text-slate-400 text-[10px] mt-0.5">by {ci.checkedInBy}</p>
                  </div>
                </div>
              ))
            )}
          </div>
        </section>
      </div>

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
