import React, { useEffect, useState } from 'react';
import { Flame, Trophy, Dumbbell, Plus, Trash2, Clock } from 'lucide-react';
import { monitoringApi, workoutApi, getErrorMessage } from '../../api/client';
import { Exercise, WorkoutLog, WorkoutLogItem, WorkoutRoutine, WorkoutStats } from '../../types';
import { useToast } from '../ui/Toast';
import { Modal } from '../ui/Modal';

interface Props {
  memberProfileId: string;
  routines: WorkoutRoutine[];
}

export const WorkoutLoggerSection: React.FC<Props> = ({ memberProfileId, routines }) => {
  const toast = useToast();
  const [logs, setLogs] = useState<WorkoutLog[]>([]);
  const [stats, setStats] = useState<WorkoutStats | null>(null);
  const [exercises, setExercises] = useState<Exercise[]>([]);

  const [isLogOpen, setIsLogOpen] = useState(false);
  const [selectedRoutineId, setSelectedRoutineId] = useState('');
  const [loggedDate, setLoggedDate] = useState(() => new Date().toISOString().split('T')[0]);
  const [durationMinutes, setDurationMinutes] = useState(45);
  const [notes, setNotes] = useState('');
  const [items, setItems] = useState<WorkoutLogItem[]>([]);
  const [saving, setSaving] = useState(false);

  const loadWorkoutData = async () => {
    try {
      const [logData, statData, exData] = await Promise.all([
        monitoringApi.getWorkoutLogs(memberProfileId),
        monitoringApi.getWorkoutStats(memberProfileId),
        workoutApi.getExercises(),
      ]);
      setLogs(logData);
      setStats(statData);
      setExercises(exData);
    } catch (err) {
      toast.error('Could not load workout history', getErrorMessage(err));
    }
  };

  useEffect(() => {
    if (memberProfileId) loadWorkoutData();
  }, [memberProfileId]);

  const handleSelectRoutine = (routineId: string) => {
    setSelectedRoutineId(routineId);
    const routine = routines.find((r) => r.id === routineId);
    if (!routine) {
      setItems([]);
      return;
    }
    const expanded: WorkoutLogItem[] = [];
    routine.items.forEach((ri) => {
      for (let s = 1; s <= Math.max(1, ri.sets); s++) {
        expanded.push({
          exerciseId: ri.exerciseId,
          exerciseName: ri.exerciseName,
          setNumber: s,
          completedReps: ri.targetReps,
          actualWeightKg: ri.targetWeightKg ?? 0,
        });
      }
    });
    setItems(expanded);
  };

  const handleAddCustomSet = () => {
    if (exercises.length === 0) return;
    const ex = exercises[0];
    setItems([
      ...items,
      {
        exerciseId: ex.id,
        exerciseName: ex.name,
        setNumber: items.length + 1,
        completedReps: 10,
        actualWeightKg: 20,
      },
    ]);
  };

  const handleSaveWorkout = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      await monitoringApi.logWorkout({
        memberProfileId,
        routineId: selectedRoutineId || undefined,
        loggedDate,
        durationMinutes,
        notes: notes || undefined,
        items: items.map((it) => ({
          exerciseId: it.exerciseId,
          setNumber: it.setNumber,
          completedReps: Number(it.completedReps) || 0,
          actualWeightKg: Number(it.actualWeightKg) || 0,
        })),
      });
      toast.success('Workout logged!', 'Great work — your streaks and PRs have been updated.');
      setIsLogOpen(false);
      setNotes('');
      setItems([]);
      setSelectedRoutineId('');
      loadWorkoutData();
    } catch (err) {
      toast.error('Failed to log workout', getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Streak, Volume & PR Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Workout Streak</span>
            <Flame className="w-5 h-5 text-amber-400" />
          </div>
          <p className="text-3xl font-black text-amber-400">{stats?.currentStreakDays ?? 0} days</p>
          <p className="text-[11px] text-slate-500 mt-1">Best streak: {stats?.longestStreakDays ?? 0} days</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Logged Workouts</span>
            <Dumbbell className="w-5 h-5 text-blue-400" />
          </div>
          <p className="text-3xl font-black text-white">{stats?.totalWorkouts ?? 0}</p>
          <p className="text-[11px] text-slate-500 mt-1">Completed training sessions</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80">
          <div className="flex items-center justify-between text-slate-400 mb-2">
            <span className="text-xs font-semibold uppercase tracking-wider">Total Volume</span>
            <Trophy className="w-5 h-5 text-emerald-400" />
          </div>
          <p className="text-3xl font-black text-emerald-400">
            {Math.round(stats?.totalVolumeKg ?? 0).toLocaleString()} kg
          </p>
          <p className="text-[11px] text-slate-500 mt-1">Cumulative weight × reps</p>
        </div>

        <div className="glass-panel p-5 rounded-2xl border border-slate-800/80 flex flex-col justify-between">
          <div>
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-400">Quick Log</span>
            <p className="text-xs text-slate-500 mt-1">Record today’s sets, reps & weights</p>
          </div>
          <button
            type="button"
            onClick={() => setIsLogOpen(true)}
            className="mt-3 w-full py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold flex items-center justify-center gap-1.5"
          >
            <Plus className="w-4 h-4" />
            <span>Log Workout Session</span>
          </button>
        </div>
      </div>

      {/* Personal Records + Recent Workout Logs */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="glass-panel p-5 rounded-3xl border border-slate-800 space-y-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <Trophy className="w-4 h-4 text-amber-400" />
            <span>Personal Records (PRs)</span>
          </h3>
          {stats?.personalRecords && stats.personalRecords.length > 0 ? (
            <div className="space-y-2">
              {stats.personalRecords.slice(0, 6).map((pr) => (
                <div key={pr.exerciseName} className="flex items-center justify-between p-2.5 rounded-xl bg-slate-900/60 border border-slate-800 text-xs">
                  <div>
                    <p className="font-bold text-white">{pr.exerciseName}</p>
                    <p className="text-[11px] text-slate-500">{pr.achievedDate}</p>
                  </div>
                  <span className="font-mono font-bold text-emerald-400">
                    {pr.maxWeightKg} kg × {pr.repsAtMax}
                  </span>
                </div>
              ))}
            </div>
          ) : (
            <p className="text-xs text-slate-500 py-4">Log workouts with weights to unlock your PR board.</p>
          )}
        </div>

        <div className="lg:col-span-2 glass-panel p-5 rounded-3xl border border-slate-800 space-y-3">
          <h3 className="text-base font-bold text-white flex items-center gap-2">
            <Clock className="w-4 h-4 text-blue-400" />
            <span>Recent Workout History</span>
          </h3>
          {logs.length > 0 ? (
            <div className="space-y-2.5 max-h-80 overflow-y-auto pr-1">
              {logs.map((wl) => (
                <div key={wl.id} className="p-3.5 rounded-2xl bg-slate-900/60 border border-slate-800 space-y-2">
                  <div className="flex items-center justify-between">
                    <div>
                      <p className="text-sm font-bold text-white">{wl.routineTitle}</p>
                      <p className="text-xs text-slate-400">
                        {wl.loggedDate} {wl.durationMinutes ? `· ${wl.durationMinutes} min` : ''}
                      </p>
                    </div>
                    <span className="text-xs font-mono text-indigo-400 font-semibold">{wl.items.length} sets</span>
                  </div>
                  {wl.notes && <p className="text-xs text-slate-400 italic">"{wl.notes}"</p>}
                  {wl.items.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {wl.items.slice(0, 6).map((it, idx) => (
                        <span key={idx} className="text-[11px] px-2 py-0.5 rounded-lg bg-slate-800 text-slate-300 font-mono">
                          {it.exerciseName} #{it.setNumber}: {it.completedReps}×{it.actualWeightKg ?? 0}kg
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          ) : (
            <p className="text-xs text-slate-500 py-4">No workouts logged yet. Click "Log Workout Session" to record your first session.</p>
          )}
        </div>
      </div>

      {/* Log Workout Modal */}
      <Modal open={isLogOpen} title="Log Completed Workout" onClose={() => setIsLogOpen(false)} size="lg">
        <form onSubmit={handleSaveWorkout} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">From Routine (optional)</label>
              <select
                value={selectedRoutineId}
                onChange={(e) => handleSelectRoutine(e.target.value)}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
              >
                <option value="">Custom Workout</option>
                {routines.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.title} ({r.dayOfWeek})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Date</label>
              <input
                type="date"
                required
                value={loggedDate}
                onChange={(e) => setLoggedDate(e.target.value)}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Duration (min)</label>
              <input
                type="number"
                min={5}
                value={durationMinutes}
                onChange={(e) => setDurationMinutes(Number(e.target.value))}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
              />
            </div>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-slate-300">Sets Logged ({items.length})</span>
              <button
                type="button"
                onClick={handleAddCustomSet}
                disabled={exercises.length === 0}
                className="text-xs font-semibold text-indigo-400 hover:text-indigo-300 flex items-center gap-1 disabled:opacity-40"
              >
                <Plus className="w-3.5 h-3.5" /> Add Exercise Set
              </button>
            </div>

            <div className="max-h-60 overflow-y-auto space-y-2 pr-1">
              {items.map((item, idx) => (
                <div key={idx} className="grid grid-cols-12 gap-2 items-center p-2 rounded-xl bg-slate-900/70 border border-slate-800">
                  <select
                    value={item.exerciseId}
                    onChange={(e) => {
                      const ex = exercises.find((x) => x.id === e.target.value);
                      const next = [...items];
                      next[idx] = { ...item, exerciseId: e.target.value, exerciseName: ex?.name };
                      setItems(next);
                    }}
                    className="col-span-5 px-2 py-1.5 rounded-lg bg-slate-950 border border-slate-700 text-white text-xs"
                  >
                    {exercises.map((ex) => (
                      <option key={ex.id} value={ex.id}>
                        {ex.name}
                      </option>
                    ))}
                  </select>
                  <input
                    type="number"
                    min={1}
                    value={item.setNumber}
                    onChange={(e) => {
                      const next = [...items];
                      next[idx] = { ...item, setNumber: Number(e.target.value) };
                      setItems(next);
                    }}
                    title="Set #"
                    className="col-span-2 px-2 py-1.5 rounded-lg bg-slate-950 border border-slate-700 text-white text-xs text-center"
                  />
                  <input
                    type="number"
                    min={0}
                    value={item.completedReps}
                    onChange={(e) => {
                      const next = [...items];
                      next[idx] = { ...item, completedReps: Number(e.target.value) };
                      setItems(next);
                    }}
                    placeholder="Reps"
                    title="Reps"
                    className="col-span-2 px-2 py-1.5 rounded-lg bg-slate-950 border border-slate-700 text-white text-xs text-center"
                  />
                  <input
                    type="number"
                    min={0}
                    step="0.5"
                    value={item.actualWeightKg ?? 0}
                    onChange={(e) => {
                      const next = [...items];
                      next[idx] = { ...item, actualWeightKg: Number(e.target.value) };
                      setItems(next);
                    }}
                    placeholder="kg"
                    title="Weight (kg)"
                    className="col-span-2 px-2 py-1.5 rounded-lg bg-slate-950 border border-slate-700 text-white text-xs text-center"
                  />
                  <button
                    type="button"
                    onClick={() => setItems(items.filter((_, i) => i !== idx))}
                    className="col-span-1 flex justify-center text-slate-400 hover:text-rose-400"
                    aria-label="Remove set"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              ))}
              {items.length === 0 && (
                <p className="text-xs text-slate-500 text-center py-3">Select a routine above or click "Add Exercise Set".</p>
              )}
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Session Notes</label>
            <input
              type="text"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="How did the session feel?"
              className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm"
            />
          </div>

          <button
            type="submit"
            disabled={saving}
            className="w-full py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold disabled:opacity-50"
          >
            {saving ? 'Saving Workout…' : 'Save Workout Log'}
          </button>
        </form>
      </Modal>
    </div>
  );
};
