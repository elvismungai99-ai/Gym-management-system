import React, { useEffect, useState } from 'react';
import { Plus, Dumbbell } from 'lucide-react';
import { ptApi, memberApi, staffApi, getErrorMessage } from '../../api/client';
import { MemberDetailResponse, PtPackage, StaffResponse } from '../../types';
import { useToast } from '../ui/Toast';
import { Modal } from '../ui/Modal';
import { formatCurrency } from '../../utils/format';

export const PtPackagesTab: React.FC = () => {
  const toast = useToast();
  const [ptPackages, setPtPackages] = useState<PtPackage[]>([]);
  const [members, setMembers] = useState<MemberDetailResponse[]>([]);
  const [trainers, setTrainers] = useState<StaffResponse[]>([]);

  const [isPtOpen, setIsPtOpen] = useState(false);
  const [ptMemberId, setPtMemberId] = useState('');
  const [ptTrainerId, setPtTrainerId] = useState('');
  const [ptName, setPtName] = useState('10-Session Personal Training Pack');
  const [ptSessions, setPtSessions] = useState(10);
  const [ptPrice, setPtPrice] = useState('15000');
  const [ptMethod, setPtMethod] = useState<'CASH' | 'MPESA'>('CASH');
  const [ptMpesaCode, setPtMpesaCode] = useState('');
  const [creatingPt, setCreatingPt] = useState(false);

  const loadAll = async () => {
    try {
      const [pkgsRes, memList, staffList] = await Promise.all([
        ptApi.getPackages({ page: 0, size: 20 }),
        memberApi.getAllList(),
        staffApi.getAll(),
      ]);
      setPtPackages(pkgsRes.content);
      setMembers(memList);
      const activeTrainers = staffList.filter((s) => s.role === 'ROLE_TRAINER' && s.status === 'ACTIVE');
      setTrainers(activeTrainers);
      if (memList.length > 0 && !ptMemberId) setPtMemberId(memList[0].memberProfileId);
      if (activeTrainers.length > 0 && !ptTrainerId) setPtTrainerId(activeTrainers[0].id);
    } catch (err) {
      toast.error('Failed to load PT packages', getErrorMessage(err));
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const handleCreatePtPackage = async (e: React.FormEvent) => {
    e.preventDefault();
    setCreatingPt(true);
    try {
      await ptApi.createPackage({
        memberProfileId: ptMemberId,
        trainerId: ptTrainerId,
        packageName: ptName,
        totalSessions: Number(ptSessions),
        pricePaid: Number(ptPrice),
        paymentMethod: ptMethod,
        mpesaReceipt: ptMethod === 'MPESA' ? ptMpesaCode : undefined,
      });
      toast.success('PT package assigned', `${ptSessions} sessions added.`);
      setIsPtOpen(false);
      setPtMpesaCode('');
      loadAll();
    } catch (err) {
      toast.error('Failed to create PT package', getErrorMessage(err));
    } finally {
      setCreatingPt(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-4">
        <div className="flex items-center justify-between">
          <div>
            <h3 className="text-lg font-bold text-white flex items-center gap-2">
              <Dumbbell className="w-5 h-5 text-indigo-400" />
              <span>Personal Training (1-on-1) Packages</span>
            </h3>
            <p className="text-xs text-slate-400">Assign session bundles to members and track remaining trainer sessions</p>
          </div>
          <button
            type="button"
            onClick={() => setIsPtOpen(true)}
            className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold flex items-center gap-1.5"
          >
            <Plus className="w-4 h-4" /> Sell PT Package
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs text-slate-300">
            <thead className="bg-slate-900/80 uppercase text-slate-400 border-b border-slate-800">
              <tr>
                <th className="p-3">Member</th>
                <th className="p-3">Package</th>
                <th className="p-3">Trainer</th>
                <th className="p-3">Sessions</th>
                <th className="p-3">Amount</th>
                <th className="p-3">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/60">
              {ptPackages.length === 0 ? (
                <tr>
                  <td colSpan={6} className="p-6 text-center text-slate-500">
                    No PT packages sold yet.
                  </td>
                </tr>
              ) : (
                ptPackages.map((p) => (
                  <tr key={p.id}>
                    <td className="p-3 font-bold text-white">{p.memberName} ({p.memberCode})</td>
                    <td className="p-3">{p.packageName}</td>
                    <td className="p-3">{p.trainerName}</td>
                    <td className="p-3 font-mono text-indigo-400 font-bold">{p.remainingSessions} / {p.totalSessions}</td>
                    <td className="p-3">{formatCurrency(p.pricePaid)} ({p.paymentMethod})</td>
                    <td className="p-3">
                      <span className="px-2 py-0.5 rounded bg-slate-800 text-slate-200 font-semibold">{p.status}</span>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Modal open={isPtOpen} title="Sell 1-on-1 PT Package" onClose={() => setIsPtOpen(false)} size="sm">
        <form onSubmit={handleCreatePtPackage} className="space-y-3">
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Member *</label>
            <select required value={ptMemberId} onChange={(e) => setPtMemberId(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm">
              {members.map((m) => (
                <option key={m.memberProfileId} value={m.memberProfileId}>{m.fullName} ({m.memberCode})</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Trainer *</label>
            <select required value={ptTrainerId} onChange={(e) => setPtTrainerId(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm">
              {trainers.map((t) => (
                <option key={t.id} value={t.id}>{t.fullName}</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Package Name *</label>
            <input type="text" required value={ptName} onChange={(e) => setPtName(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Sessions *</label>
              <input type="number" min={1} required value={ptSessions} onChange={(e) => setPtSessions(Number(e.target.value))} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Price (KES) *</label>
              <input type="number" min={0} required value={ptPrice} onChange={(e) => setPtPrice(e.target.value)} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm" />
            </div>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Payment Method</label>
            <select value={ptMethod} onChange={(e) => setPtMethod(e.target.value as 'CASH' | 'MPESA')} className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm">
              <option value="CASH">Cash</option>
              <option value="MPESA">M-Pesa Code</option>
            </select>
          </div>
          {ptMethod === 'MPESA' && (
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">M-Pesa Code *</label>
              <input type="text" required value={ptMpesaCode} onChange={(e) => setPtMpesaCode(e.target.value.toUpperCase())} placeholder="QKJ4ABC123" className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm font-mono uppercase" />
            </div>
          )}
          <button type="submit" disabled={creatingPt} className="w-full py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold disabled:opacity-50">
            {creatingPt ? 'Assigning…' : 'Assign PT Package'}
          </button>
        </form>
      </Modal>
    </div>
  );
};
