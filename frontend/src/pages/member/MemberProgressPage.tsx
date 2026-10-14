import React, { useState, useEffect } from 'react';
import { useAuth } from '../../context/AuthContext';
import { monitoringApi, workoutApi, memberApi } from '../../api/client';
import { BodyMetric, WorkoutRoutine } from '../../types';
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
} from 'lucide-react';

export const MemberProgressPage: React.FC = () => {
  const { user } = useAuth();
  const [metrics, setMetrics] = useState<BodyMetric[]>([]);
  const [routines, setRoutines] = useState<WorkoutRoutine[]>([]);
  const [memberProfile, setMemberProfile] = useState<any>(null);
  const [isLogModalOpen, setIsLogModalOpen] = useState(false);

  // New Metric Form State
  const [weightKg, setWeightKg] = useState('68.0');
  const [bodyFat, setBodyFat] = useState('22.8');
  const [waistCm, setWaistCm] = useState('73.0');
  const [metricNotes, setMetricNotes] = useState('');
  const [feedback, setFeedback] = useState<string | null>(null);

  useEffect(() => {
    loadMemberData();
  }, [user]);

  const loadMemberData = async () => {
    try {
      // Find current user's member profile ID or fallback to first member for demo
      const allMembers = await memberApi.getAllList();
      const currentMember =
        allMembers.find((m: any) => m.userId === user?.id) || allMembers[0];

      if (currentMember) {
        setMemberProfile(currentMember);
        const [metricData, routineData] = await Promise.all([
          monitoringApi.getBodyMetrics(currentMember.memberProfileId),
          workoutApi.getRoutines(currentMember.memberProfileId),
        ]);
        setMetrics(metricData);
        setRoutines(routineData);
      }
    } catch (err) {
      console.error('Failed to load member monitoring data', err);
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
      console.error('Failed to record metric', err);
    }
  };

  const latestMetric = metrics.length > 0 ? metrics[metrics.length - 1] : null;
  const firstMetric = metrics.length > 0 ? metrics[0] : null;
  const weightChange =
    latestMetric?.weightKg && firstMetric?.weightKg
      ? (latestMetric.weightKg - firstMetric.weightKg).toFixed(1)
      : null;

  return (
    <div className="space-y-8">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">Fitness Monitoring & Progress</h1>
          <p className="text-slate-400 text-sm mt-1">
            Tracking workouts, body composition milestones, and visit attendance
          </p>
        </div>

        <button
          onClick={() => setIsLogModalOpen(true)}
          className="px-4 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center space-x-2 shadow-lg shadow-blue-600/25 transition-all self-start md:self-auto"
        >
          <Plus className="w-4 h-4" />
          <span>Log New Measurement</span>
        </button>
      </div>

      {feedback && (
        <div className="p-4 rounded-2xl bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-sm font-semibold flex items-center space-x-2">
          <CheckCircle2 className="w-5 h-5 text-emerald-400" />
          <span>{feedback}</span>
        </div>
      )}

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

      {/* Log Measurement Modal */}
      {isLogModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm">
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
    </div>
  );
};
