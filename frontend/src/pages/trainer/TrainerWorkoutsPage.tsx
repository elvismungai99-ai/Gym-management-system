import React, { useState, useEffect } from 'react';
import { memberApi, workoutApi, getErrorMessage } from '../../api/client';
import { useToast } from '../../components/ui/Toast';
import { Exercise, WorkoutRoutine, RoutineItem } from '../../types';
import { Dumbbell, Plus, Trash2, Calendar, Target, CheckCircle } from 'lucide-react';

export const TrainerWorkoutsPage: React.FC = () => {
  const toast = useToast();
  const [members, setMembers] = useState<any[]>([]);
  const [selectedMemberId, setSelectedMemberId] = useState<string>('');
  const [exercises, setExercises] = useState<Exercise[]>([]);
  const [routines, setRoutines] = useState<WorkoutRoutine[]>([]);
  const [isCreatingRoutine, setIsCreatingRoutine] = useState(false);

  // Routine Form State
  const [routineTitle, setRoutineTitle] = useState('');
  const [dayOfWeek, setDayOfWeek] = useState('MONDAY');
  const [routineNotes, setRoutineNotes] = useState('');
  const [routineItems, setRoutineItems] = useState<RoutineItem[]>([]);
  const [feedback, setFeedback] = useState<string | null>(null);

  useEffect(() => {
    loadInitialData();
  }, []);

  useEffect(() => {
    if (selectedMemberId) {
      loadMemberRoutines(selectedMemberId);
    }
  }, [selectedMemberId]);

  const loadInitialData = async () => {
    try {
      const [membersData, exercisesData] = await Promise.all([
        memberApi.getAllList(),
        workoutApi.getExercises(),
      ]);
      setMembers(membersData);
      setExercises(exercisesData);
      if (membersData.length > 0) {
        setSelectedMemberId(membersData[0].memberProfileId);
      }
    } catch (err) {
      toast.error('Failed to load trainer data', getErrorMessage(err));
    }
  };

  const loadMemberRoutines = async (memberProfileId: string) => {
    try {
      const data = await workoutApi.getRoutines(memberProfileId);
      setRoutines(data);
    } catch (err) {
      toast.error('Failed to load routines', getErrorMessage(err));
    }
  };

  const handleAddExerciseToRoutine = (exercise: Exercise) => {
    const newItem: RoutineItem = {
      exerciseId: exercise.id,
      exerciseName: exercise.name,
      muscleGroup: exercise.muscleGroup,
      sets: 3,
      targetReps: 10,
      targetWeightKg: 40,
      restSeconds: 60,
    };
    setRoutineItems([...routineItems, newItem]);
  };

  const handleUpdateItem = (index: number, field: keyof RoutineItem, value: any) => {
    const updated = [...routineItems];
    updated[index] = { ...updated[index], [field]: value };
    setRoutineItems(updated);
  };

  const handleRemoveItem = (index: number) => {
    setRoutineItems(routineItems.filter((_, i) => i !== index));
  };

  const handleSaveRoutine = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedMemberId || routineItems.length === 0) return;

    try {
      await workoutApi.createRoutine({
        memberProfileId: selectedMemberId,
        title: routineTitle,
        dayOfWeek,
        notes: routineNotes,
        items: routineItems,
      });
      setFeedback('Workout routine assigned successfully!');
      setIsCreatingRoutine(false);
      setRoutineTitle('');
      setRoutineNotes('');
      setRoutineItems([]);
      loadMemberRoutines(selectedMemberId);
      setTimeout(() => setFeedback(null), 3500);
    } catch (err) {
      toast.error('Failed to save routine', getErrorMessage(err));
    }
  };

  return (
    <div className="space-y-8">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">Trainer Workout Builder</h1>
          <p className="text-slate-400 text-sm mt-1">
            Assign custom exercises, sets, reps, and target weights to your clients
          </p>
        </div>

        {/* Member Selector */}
        <div className="flex items-center space-x-3 bg-slate-900 border border-slate-800 p-2 rounded-2xl">
          <label className="text-xs font-semibold text-slate-400 pl-2">Client:</label>
          <select
            value={selectedMemberId}
            onChange={(e) => setSelectedMemberId(e.target.value)}
            className="bg-slate-950 border border-slate-700 text-white text-xs font-semibold rounded-xl px-3 py-2 focus:outline-none focus:border-blue-500"
          >
            {members.map((m) => (
              <option key={m.memberProfileId} value={m.memberProfileId}>
                {m.fullName} ({m.memberCode})
              </option>
            ))}
          </select>
        </div>
      </div>

      {feedback && (
        <div className="p-4 rounded-2xl bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-sm font-semibold flex items-center space-x-2">
          <CheckCircle className="w-5 h-5 text-emerald-400" />
          <span>{feedback}</span>
        </div>
      )}

      {/* Routine Assignment Actions */}
      <div className="flex justify-between items-center">
        <h2 className="text-lg font-bold text-white flex items-center space-x-2">
          <span>Assigned Routines</span>
          <span className="text-xs bg-slate-800 text-slate-400 px-2.5 py-0.5 rounded-full font-normal">
            {routines.length} Active
          </span>
        </h2>
        <button
          onClick={() => setIsCreatingRoutine(!isCreatingRoutine)}
          className="px-4 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center space-x-2 shadow-lg shadow-blue-600/25 transition-all"
        >
          <Plus className="w-4 h-4" />
          <span>{isCreatingRoutine ? 'Cancel Builder' : 'Create New Routine'}</span>
        </button>
      </div>

      {/* Routine Builder Drawer/Section */}
      {isCreatingRoutine && (
        <div className="glass-panel p-6 rounded-3xl border border-blue-500/30 shadow-2xl space-y-6 animate-fadeIn">
          <h3 className="text-base font-bold text-white flex items-center space-x-2">
            <Target className="w-5 h-5 text-blue-400" />
            <span>Design Client Workout Plan</span>
          </h3>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div>
              <label className="block text-xs font-semibold text-slate-400 mb-1">Routine Title</label>
              <input
                type="text"
                value={routineTitle}
                onChange={(e) => setRoutineTitle(e.target.value)}
                placeholder="e.g. Upper Body Hypertrophy"
                className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-400 mb-1">Scheduled Day</label>
              <select
                value={dayOfWeek}
                onChange={(e) => setDayOfWeek(e.target.value)}
                className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
              >
                {['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'].map((d) => (
                  <option key={d} value={d}>
                    {d}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-400 mb-1">Trainer Coach Notes</label>
              <input
                type="text"
                value={routineNotes}
                onChange={(e) => setRoutineNotes(e.target.value)}
                placeholder="e.g. 2 min rest on compounds"
                className="w-full px-3.5 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-sm focus:outline-none focus:border-blue-500"
              />
            </div>
          </div>

          {/* Exercise Selector Buttons */}
          <div>
            <label className="block text-xs font-semibold text-slate-400 mb-2">
              Select Exercises to Add to Routine:
            </label>
            <div className="flex flex-wrap gap-2">
              {exercises.map((ex) => (
                <button
                  key={ex.id}
                  type="button"
                  onClick={() => handleAddExerciseToRoutine(ex)}
                  className="px-3 py-1.5 rounded-lg bg-slate-900 hover:bg-slate-800 border border-slate-700/80 text-slate-300 text-xs font-medium flex items-center space-x-1.5 transition-colors"
                >
                  <Plus className="w-3.5 h-3.5 text-blue-400" />
                  <span>{ex.name}</span>
                  <span className="text-[10px] text-slate-500 font-mono">({ex.muscleGroup})</span>
                </button>
              ))}
            </div>
          </div>

          {/* Routine Exercise Items Table */}
          {routineItems.length > 0 && (
            <div className="space-y-3 pt-4 border-t border-slate-800">
              <h4 className="text-xs font-bold text-slate-300 uppercase tracking-wider">Planned Exercises</h4>
              <div className="space-y-2">
                {routineItems.map((item, idx) => (
                  <div
                    key={idx}
                    className="p-3 bg-slate-900/90 border border-slate-800 rounded-xl flex flex-wrap items-center justify-between gap-3 text-xs"
                  >
                    <div className="font-bold text-white flex-1 min-w-[150px]">
                      {idx + 1}. {item.exerciseName}
                    </div>
                    <div className="flex items-center space-x-4">
                      <div>
                        <span className="text-slate-500 text-[10px] block">Sets</span>
                        <input
                          type="number"
                          value={item.sets}
                          onChange={(e) => handleUpdateItem(idx, 'sets', parseInt(e.target.value) || 1)}
                          className="w-14 px-2 py-1 bg-slate-950 border border-slate-700 rounded text-center text-white"
                        />
                      </div>
                      <div>
                        <span className="text-slate-500 text-[10px] block">Reps</span>
                        <input
                          type="number"
                          value={item.targetReps}
                          onChange={(e) => handleUpdateItem(idx, 'targetReps', parseInt(e.target.value) || 1)}
                          className="w-14 px-2 py-1 bg-slate-950 border border-slate-700 rounded text-center text-white"
                        />
                      </div>
                      <div>
                        <span className="text-slate-500 text-[10px] block">Weight (kg)</span>
                        <input
                          type="number"
                          value={item.targetWeightKg || ''}
                          onChange={(e) =>
                            handleUpdateItem(idx, 'targetWeightKg', parseFloat(e.target.value) || 0)
                          }
                          className="w-16 px-2 py-1 bg-slate-950 border border-slate-700 rounded text-center text-white"
                        />
                      </div>
                      <button
                        onClick={() => handleRemoveItem(idx)}
                        className="p-1.5 text-rose-400 hover:bg-rose-500/10 rounded-lg transition-colors"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>

              <div className="pt-4 flex justify-end">
                <button
                  onClick={handleSaveRoutine}
                  className="px-6 py-2.5 bg-emerald-600 hover:bg-emerald-500 text-white font-semibold rounded-xl text-xs shadow-lg shadow-emerald-600/25"
                >
                  Save & Assign Routine
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Routine Cards Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {routines.length === 0 ? (
          <div className="col-span-2 p-12 glass-panel rounded-3xl text-center border border-slate-800">
            <Dumbbell className="w-12 h-12 text-slate-600 mx-auto mb-3" />
            <p className="text-slate-300 font-bold">No routines assigned yet for this client</p>
            <p className="text-xs text-slate-500 mt-1">Click "Create New Routine" to build their training plan</p>
          </div>
        ) : (
          routines.map((routine) => (
            <div key={routine.id} className="glass-panel p-6 rounded-3xl border border-slate-800 space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-lg font-bold text-white">{routine.title}</h3>
                  <div className="flex items-center space-x-2 mt-1">
                    <span className="inline-flex items-center text-[11px] font-semibold text-blue-400 bg-blue-500/10 px-2 py-0.5 rounded-md">
                      <Calendar className="w-3 h-3 mr-1" />
                      {routine.dayOfWeek}
                    </span>
                    <span className="text-xs text-slate-500">Coach: {routine.trainerName}</span>
                  </div>
                </div>
              </div>

              {routine.notes && (
                <p className="text-xs text-slate-400 italic bg-slate-900/50 p-2.5 rounded-xl border border-slate-800">
                  "{routine.notes}"
                </p>
              )}

              <div className="space-y-2 pt-2 border-t border-slate-800/80">
                {routine.items.map((item, i) => (
                  <div
                    key={i}
                    className="flex items-center justify-between text-xs py-1.5 px-2.5 rounded-lg bg-slate-900/40 border border-slate-800/40"
                  >
                    <span className="font-semibold text-slate-200">{item.exerciseName}</span>
                    <span className="font-mono text-slate-400 font-medium">
                      {item.sets} sets × {item.targetReps} reps @ {item.targetWeightKg ?? 0} kg
                    </span>
                  </div>
                ))}
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
};
