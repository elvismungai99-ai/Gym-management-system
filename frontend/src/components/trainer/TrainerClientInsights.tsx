import React, { useEffect, useState } from 'react';
import { Flame, Trophy, Calendar, CheckCircle2, XCircle } from 'lucide-react';
import { monitoringApi, ptApi, getErrorMessage } from '../../api/client';
import { PtSession, WorkoutLog, WorkoutStats } from '../../types';
import { useToast } from '../ui/Toast';

export const TrainerClientInsights: React.FC<{ memberProfileId: string }> = ({ memberProfileId }) => {
  const toast = useToast();
  const [stats, setStats] = useState<WorkoutStats | null>(null);
  const [logs, setLogs] = useState<WorkoutLog[]>([]);
  const [ptSessions, setPtSessions] = useState<PtSession[]>([]);

  const loadData = async () => {
    try {
      const [s, l, pt] = await Promise.all([
        monitoringApi.getWorkoutStats(memberProfileId),
        monitoringApi.getWorkoutLogs(memberProfileId),
        ptApi.getMySessions(),
      ]);
      setStats(s);
      setLogs(l);
      setPtSessions(pt);
    } catch {
      // ignore if trainer has no logs yet
    }
  };

  useEffect(() => {
    if (memberProfileId) loadData();
  }, [memberProfileId]);

  const handlePtStatus = async (id: string, status: 'COMPLETED' | 'NO_SHOW') => {
    try {
      await ptApi.updateSessionStatus(id, status);
      toast.success('PT session updated', `Marked session as ${status}.`);
      loadData();
    } catch (err) {
      toast.error('Failed to update PT session', getErrorMessage(err));
    }
  };

  const upcomingPt = ptSessions.filter((s) => s.status === 'SCHEDULED');

  return (
    <div className="space-y-6">
      {/* Client Workout Summary */}
      <div className="glass-panel p-5 rounded-3xl border border-slate-800 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <Trophy className="w-4 h-4 text-amber-400" />
            <span>Client Progress & Adherence</span>
          </h3>
          <div className="flex flex-wrap items-center gap-4 text-xs">
            <span className="flex items-center gap-1 text-amber-400 font-semibold">
              <Flame className="w-4 h-4" />
              {stats?.currentStreakDays ?? 0}d streak
            </span>
            <span className="text-slate-300 font-semibold">{stats?.totalWorkouts ?? 0} logged workouts</span>
            <span className="text-emerald-400 font-semibold">{Math.round(stats?.totalVolumeKg ?? 0).toLocaleString()} kg volume</span>
            <span className="text-cyan-400 font-semibold">{stats?.totalCheckIns ?? 0} gym visits</span>
          </div>
        </div>

        {logs.length > 0 ? (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {logs.slice(0, 4).map((wl) => (
              <div key={wl.id} className="p-3 rounded-xl bg-slate-900/60 border border-slate-800 text-xs">
                <div className="flex justify-between font-bold text-white">
                  <span>{wl.routineTitle}</span>
                  <span className="text-slate-400 font-normal">{wl.loggedDate}</span>
                </div>
                <p className="text-slate-400 mt-1">
                  {wl.items.length} sets {wl.durationMinutes ? `· ${wl.durationMinutes} min` : ''}
                  {wl.notes ? ` — "${wl.notes}"` : ''}
                </p>
              </div>
            ))}
          </div>
        ) : (
          <p className="text-xs text-slate-500">This client has not logged any workouts yet.</p>
        )}
      </div>

      {/* Trainer's Scheduled 1-on-1 PT Sessions */}
      {upcomingPt.length > 0 && (
        <div className="glass-panel p-5 rounded-3xl border border-slate-800 space-y-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <Calendar className="w-4 h-4 text-indigo-400" />
            <span>My Upcoming 1-on-1 PT Sessions ({upcomingPt.length})</span>
          </h3>
          <div className="space-y-2">
            {upcomingPt.map((s) => (
              <div key={s.id} className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl bg-slate-900/60 border border-slate-800 text-xs">
                <div>
                  <p className="font-bold text-white">
                    {s.memberName} <span className="text-slate-400 font-mono">({s.memberCode})</span>
                  </p>
                  <p className="text-slate-400">
                    {new Date(s.scheduledAt).toLocaleString()} · {s.packageName} ({s.durationMinutes}m)
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => handlePtStatus(s.id, 'COMPLETED')}
                    className="px-2.5 py-1.5 rounded-lg bg-emerald-600/20 text-emerald-300 hover:bg-emerald-600/30 font-semibold flex items-center gap-1"
                  >
                    <CheckCircle2 className="w-3.5 h-3.5" /> Complete
                  </button>
                  <button
                    type="button"
                    onClick={() => handlePtStatus(s.id, 'NO_SHOW')}
                    className="px-2.5 py-1.5 rounded-lg bg-rose-600/20 text-rose-300 hover:bg-rose-600/30 font-semibold flex items-center gap-1"
                  >
                    <XCircle className="w-3.5 h-3.5" /> No-Show
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
