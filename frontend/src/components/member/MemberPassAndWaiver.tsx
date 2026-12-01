import React, { useEffect, useState } from 'react';
import { QrCode, ShieldCheck, AlertTriangle, RefreshCw, UserCog, Calendar, CheckCircle2, XCircle, Clock } from 'lucide-react';
import { memberApi, ptApi, getErrorMessage } from '../../api/client';
import { MemberDetailResponse, PtPackage, PtSession, QrPass, WaiverStatus } from '../../types';
import { useToast } from '../ui/Toast';
import { Modal } from '../ui/Modal';
import { QrCodeSvg } from '../QrCodeSvg';
import { formatCurrency } from '../../utils/format';

interface Props {
  memberProfile: MemberDetailResponse | null;
  onProfileUpdated: () => void;
}

export const MemberPassAndWaiver: React.FC<Props> = ({ memberProfile, onProfileUpdated }) => {
  const toast = useToast();
  const [waiver, setWaiver] = useState<WaiverStatus | null>(null);
  const [qrPass, setQrPass] = useState<QrPass | null>(null);
  const [ptPackages, setPtPackages] = useState<PtPackage[]>([]);
  const [ptSessions, setPtSessions] = useState<PtSession[]>([]);

  // Modals
  const [isQrOpen, setIsQrOpen] = useState(false);
  const [isWaiverOpen, setIsWaiverOpen] = useState(false);
  const [isProfileOpen, setIsProfileOpen] = useState(false);
  const [isPtBookOpen, setIsPtBookOpen] = useState(false);

  // Waiver form
  const [signedFullName, setSignedFullName] = useState('');
  const [emergencyName, setEmergencyName] = useState('');
  const [emergencyPhone, setEmergencyPhone] = useState('');
  const [medicalConditions, setMedicalConditions] = useState('');
  const [parqCleared, setParqCleared] = useState(true);
  const [acceptedTerms, setAcceptedTerms] = useState(false);
  const [savingWaiver, setSavingWaiver] = useState(false);

  // Profile form
  const [phone, setPhone] = useState('');
  const [dob, setDob] = useState('');
  const [gender, setGender] = useState('');
  const [profEmergName, setProfEmergName] = useState('');
  const [profEmergPhone, setProfEmergPhone] = useState('');
  const [savingProfile, setSavingProfile] = useState(false);

  // PT booking form
  const [selectedPkgId, setSelectedPkgId] = useState('');
  const [ptScheduledAt, setPtScheduledAt] = useState('');
  const [ptNotes, setPtNotes] = useState('');
  const [bookingPt, setBookingPt] = useState(false);

  const loadExtras = async () => {
    try {
      const [w, pkgs, sessions] = await Promise.all([
        memberApi.getMyWaiver(),
        ptApi.getMyPackages(),
        ptApi.getMySessions(),
      ]);
      setWaiver(w);
      setPtPackages(pkgs);
      setPtSessions(sessions);
      const activePkg = pkgs.find((p) => p.status === 'ACTIVE' && p.remainingSessions > 0);
      if (activePkg) setSelectedPkgId(activePkg.id);
    } catch {
      // Non-critical if user has no profile yet
    }
  };

  useEffect(() => {
    loadExtras();
  }, []);

  useEffect(() => {
    if (memberProfile) {
      setSignedFullName(memberProfile.fullName);
      setEmergencyName(memberProfile.emergencyContactName ?? '');
      setEmergencyPhone(memberProfile.emergencyContactPhone ?? '');
      setPhone(memberProfile.phone ?? '');
      setDob(memberProfile.dateOfBirth ?? '');
      setGender(memberProfile.gender ?? '');
      setProfEmergName(memberProfile.emergencyContactName ?? '');
      setProfEmergPhone(memberProfile.emergencyContactPhone ?? '');
    }
  }, [memberProfile]);

  const openQrPass = async () => {
    setIsQrOpen(true);
    try {
      setQrPass(await memberApi.getMyQrPass());
    } catch (err) {
      toast.error('Failed to load QR pass', getErrorMessage(err));
    }
  };

  const handleSignWaiver = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingWaiver(true);
    try {
      const res = await memberApi.signMyWaiver({
        signedFullName,
        emergencyContactName: emergencyName || undefined,
        emergencyContactPhone: emergencyPhone || undefined,
        medicalConditions: medicalConditions || undefined,
        parqCleared,
        acceptedTerms,
      });
      setWaiver(res);
      setIsWaiverOpen(false);
      toast.success('Liability waiver signed', 'Thank you! Your PAR-Q & digital waiver are on file.');
      onProfileUpdated();
    } catch (err) {
      toast.error('Failed to sign waiver', getErrorMessage(err));
    } finally {
      setSavingWaiver(false);
    }
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingProfile(true);
    try {
      await memberApi.updateMyProfile({
        phone: phone || undefined,
        dateOfBirth: dob || undefined,
        gender: gender || undefined,
        emergencyContactName: profEmergName || undefined,
        emergencyContactPhone: profEmergPhone || undefined,
      });
      setIsProfileOpen(false);
      toast.success('Profile updated', 'Your contact and emergency details have been saved.');
      onProfileUpdated();
    } catch (err) {
      toast.error('Failed to update profile', getErrorMessage(err));
    } finally {
      setSavingProfile(false);
    }
  };

  const handleBookPt = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedPkgId || !ptScheduledAt) return;
    setBookingPt(true);
    try {
      await ptApi.scheduleSession({
        ptPackageId: selectedPkgId,
        scheduledAt: ptScheduledAt,
        durationMinutes: 60,
        notes: ptNotes || undefined,
      });
      setIsPtBookOpen(false);
      setPtNotes('');
      toast.success('PT session scheduled', 'Your 1-on-1 personal training session is booked.');
      loadExtras();
    } catch (err) {
      toast.error('Booking failed', getErrorMessage(err));
    } finally {
      setBookingPt(false);
    }
  };

  const handleCancelPt = async (sessionId: string) => {
    try {
      await ptApi.updateSessionStatus(sessionId, 'CANCELLED');
      toast.success('PT session cancelled', 'Your session credit has been restored.');
      loadExtras();
    } catch (err) {
      toast.error('Cancellation failed', getErrorMessage(err));
    }
  };

  const activePtPackages = ptPackages.filter((p) => p.status === 'ACTIVE' && p.remainingSessions > 0);

  return (
    <div className="space-y-4">
      {/* Quick Actions Bar + Waiver Alert */}
      <div className="flex flex-wrap items-center justify-between gap-3 glass-panel p-4 rounded-2xl border border-slate-800/80">
        <div className="flex items-center gap-3">
          {waiver?.signed ? (
            <span className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-400 text-xs font-semibold">
              <ShieldCheck className="w-4 h-4" />
              Waiver Signed ({waiver.currentVersion})
            </span>
          ) : (
            <button
              type="button"
              onClick={() => setIsWaiverOpen(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-amber-500/15 border border-amber-500/30 text-amber-300 hover:bg-amber-500/25 text-xs font-semibold transition-colors"
            >
              <AlertTriangle className="w-4 h-4" />
              Action Needed: Sign Digital Waiver & PAR-Q
            </button>
          )}
          {memberProfile?.memberCode && (
            <span className="text-xs font-mono text-slate-400 bg-slate-900 px-2.5 py-1 rounded-lg border border-slate-800">
              {memberProfile.memberCode}
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={openQrPass}
            className="px-3.5 py-2 rounded-xl bg-cyan-600 hover:bg-cyan-500 text-white text-xs font-semibold flex items-center gap-1.5 shadow-lg shadow-cyan-600/20 transition-all"
          >
            <QrCode className="w-4 h-4" />
            <span>My QR Check-In Pass</span>
          </button>
          <button
            type="button"
            onClick={() => setIsProfileOpen(true)}
            className="px-3.5 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-semibold flex items-center gap-1.5 border border-slate-700 transition-colors"
          >
            <UserCog className="w-4 h-4" />
            <span>Edit Profile</span>
          </button>
        </div>
      </div>

      {/* Personal Training Packages & Upcoming Sessions (shown when member has PT packs) */}
      {(ptPackages.length > 0 || ptSessions.length > 0) && (
        <div className="glass-panel p-5 rounded-3xl border border-slate-800/80 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Calendar className="w-4 h-4 text-indigo-400" />
                <span>Personal Training (1-on-1)</span>
              </h3>
              <p className="text-xs text-slate-400">Your PT session packs and booked 1-on-1 slots</p>
            </div>
            {activePtPackages.length > 0 && (
              <button
                type="button"
                onClick={() => setIsPtBookOpen(true)}
                className="px-3.5 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold"
              >
                Book 1-on-1 Session
              </button>
            )}
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {ptPackages.map((pkg) => (
              <div key={pkg.id} className="p-3.5 rounded-2xl bg-slate-900/60 border border-slate-800 flex items-center justify-between">
                <div>
                  <p className="text-sm font-bold text-white">{pkg.packageName}</p>
                  <p className="text-xs text-slate-400">Coach: {pkg.trainerName} · {formatCurrency(pkg.pricePaid)}</p>
                </div>
                <div className="text-right">
                  <p className="text-lg font-black text-indigo-400">{pkg.remainingSessions}/{pkg.totalSessions}</p>
                  <p className="text-[10px] uppercase tracking-wider text-slate-500">Sessions Left</p>
                </div>
              </div>
            ))}
          </div>

          {ptSessions.length > 0 && (
            <div className="space-y-2 pt-2 border-t border-slate-800/80">
              {ptSessions.slice(0, 5).map((s) => (
                <div key={s.id} className="flex items-center justify-between text-xs py-2 px-3 rounded-xl bg-slate-900/40 border border-slate-800/60">
                  <div className="flex items-center gap-2">
                    {s.status === 'COMPLETED' ? (
                      <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                    ) : s.status === 'CANCELLED' ? (
                      <XCircle className="w-4 h-4 text-rose-400" />
                    ) : (
                      <Clock className="w-4 h-4 text-indigo-400" />
                    )}
                    <span className="text-white font-semibold">{new Date(s.scheduledAt).toLocaleString()}</span>
                    <span className="text-slate-400">with {s.trainerName} ({s.durationMinutes}m)</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <span className="px-2 py-0.5 rounded bg-slate-800 text-slate-300 font-semibold">{s.status}</span>
                    {s.status === 'SCHEDULED' && (
                      <button
                        type="button"
                        onClick={() => handleCancelPt(s.id)}
                        className="text-rose-400 hover:underline font-semibold"
                      >
                        Cancel
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* QR Check-in Pass Modal */}
      <Modal open={isQrOpen} title="Digital Gym Pass" description="Show this QR code at the front desk scanner for instant check-in." onClose={() => setIsQrOpen(false)} size="sm">
        {qrPass ? (
          <div className="flex flex-col items-center space-y-4 py-2">
            <QrCodeSvg value={qrPass.qrPayload} size={200} />
            <div className="text-center space-y-1">
              <p className="text-base font-bold text-white">{qrPass.fullName}</p>
              <p className="text-xs font-mono text-cyan-400">{qrPass.memberCode}</p>
              <p className="text-xs text-slate-400">
                Plan: <span className="text-slate-200 font-semibold">{qrPass.planName}</span> ({qrPass.subscriptionStatus})
              </p>
            </div>
            <button
              type="button"
              onClick={openQrPass}
              className="px-4 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-semibold flex items-center gap-1.5"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              <span>Refresh Pass Token</span>
            </button>
          </div>
        ) : (
          <p className="text-sm text-slate-400 text-center py-6">Generating signed pass…</p>
        )}
      </Modal>

      {/* Waiver Modal */}
      <Modal open={isWaiverOpen} title="Digital Liability Waiver & PAR-Q" onClose={() => setIsWaiverOpen(false)} size="md">
        <form onSubmit={handleSignWaiver} className="space-y-4">
          <div className="p-3.5 rounded-xl bg-slate-900/70 border border-slate-800 text-xs text-slate-300 space-y-2 max-h-40 overflow-y-auto">
            <p className="font-semibold text-white">ApexGym Assumption of Risk & PAR-Q Health Declaration (2026-v1)</p>
            <p>
              By signing below, I confirm that I am physically fit to participate in gym floor training and group classes,
              understand the inherent risks of physical exercise, and release ApexGym and its trainers from liability for
              injuries arising from voluntary participation or failure to disclose medical conditions.
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Emergency Contact Name</label>
              <input
                type="text"
                value={emergencyName}
                onChange={(e) => setEmergencyName(e.target.value)}
                placeholder="e.g. Jane Doe"
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Emergency Contact Phone</label>
              <input
                type="text"
                value={emergencyPhone}
                onChange={(e) => setEmergencyPhone(e.target.value)}
                placeholder="e.g. 0712 345 678"
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Medical Conditions / Injuries (optional)</label>
            <textarea
              rows={2}
              value={medicalConditions}
              onChange={(e) => setMedicalConditions(e.target.value)}
              placeholder="Asthma, knee injury, hypertension, or leave blank if none"
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            />
          </div>

          <label className="flex items-start gap-2.5 text-xs text-slate-300 cursor-pointer">
            <input type="checkbox" checked={parqCleared} onChange={(e) => setParqCleared(e.target.checked)} className="mt-0.5" />
            <span>I confirm I have no undisclosed heart condition, chest pain, or medical restriction preventing exercise (PAR-Q).</span>
          </label>

          <label className="flex items-start gap-2.5 text-xs text-slate-300 cursor-pointer">
            <input type="checkbox" required checked={acceptedTerms} onChange={(e) => setAcceptedTerms(e.target.checked)} className="mt-0.5" />
            <span>I have read and accept the ApexGym Liability Waiver and gym safety rules.</span>
          </label>

          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Type Full Legal Name as Signature *</label>
            <input
              type="text"
              required
              value={signedFullName}
              onChange={(e) => setSignedFullName(e.target.value)}
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            />
          </div>

          <button
            type="submit"
            disabled={savingWaiver}
            className="w-full py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold disabled:opacity-50"
          >
            {savingWaiver ? 'Signing…' : 'Sign & Submit Waiver'}
          </button>
        </form>
      </Modal>

      {/* Edit Profile Modal */}
      <Modal open={isProfileOpen} title="Edit My Profile" onClose={() => setIsProfileOpen(false)} size="sm">
        <form onSubmit={handleSaveProfile} className="space-y-3">
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Phone Number</label>
            <input type="text" value={phone} onChange={(e) => setPhone(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Date of Birth</label>
              <input type="date" value={dob} onChange={(e) => setDob(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Gender</label>
              <select value={gender} onChange={(e) => setGender(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm">
                <option value="">Prefer not to say</option>
                <option value="Male">Male</option>
                <option value="Female">Female</option>
                <option value="Other">Other</option>
              </select>
            </div>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Emergency Contact Name</label>
            <input type="text" value={profEmergName} onChange={(e) => setProfEmergName(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Emergency Contact Phone</label>
            <input type="text" value={profEmergPhone} onChange={(e) => setProfEmergPhone(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
          </div>
          <button
            type="submit"
            disabled={savingProfile}
            className="w-full py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold disabled:opacity-50"
          >
            {savingProfile ? 'Saving…' : 'Save Changes'}
          </button>
        </form>
      </Modal>

      {/* Book PT Session Modal */}
      <Modal open={isPtBookOpen} title="Book 1-on-1 PT Session" onClose={() => setIsPtBookOpen(false)} size="sm">
        <form onSubmit={handleBookPt} className="space-y-3">
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">PT Package</label>
            <select
              value={selectedPkgId}
              onChange={(e) => setSelectedPkgId(e.target.value)}
              required
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            >
              {activePtPackages.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.packageName} ({p.trainerName}) — {p.remainingSessions} left
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Date & Time</label>
            <input
              type="datetime-local"
              required
              value={ptScheduledAt}
              onChange={(e) => setPtScheduledAt(e.target.value)}
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Focus / Notes</label>
            <input
              type="text"
              value={ptNotes}
              onChange={(e) => setPtNotes(e.target.value)}
              placeholder="e.g. Squat technique & core"
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            />
          </div>
          <button
            type="submit"
            disabled={bookingPt}
            className="w-full py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold disabled:opacity-50"
          >
            {bookingPt ? 'Booking…' : 'Confirm PT Session'}
          </button>
        </form>
      </Modal>
    </div>
  );
};
