import React, { useEffect, useState } from 'react';
import {
  Calendar,
  Clock,
  Users,
  MapPin,
  CheckCircle2,
  Plus,
  X,
  UserCheck,
  ListOrdered,
  Sparkles,
} from 'lucide-react';
import { classApi, staffApi } from '../../api/client';
import {
  GymClass,
  ClassSchedule,
  ClassBooking,
  ClassRoster,
  StaffResponse,
} from '../../types';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../components/ui/Toast';
import { Modal } from '../../components/ui/Modal';
import { Spinner } from '../../components/ui/Spinner';

export const ClassSchedulePage: React.FC = () => {
  const { user } = useAuth();
  const toast = useToast();

  const isMember = user?.role === 'ROLE_MEMBER';
  const isTrainer = user?.role === 'ROLE_TRAINER';
  const isAdmin = user?.role === 'ROLE_ADMIN' || user?.role === 'ROLE_SUPER_ADMIN';
  const canManage = isAdmin || isTrainer;

  const [activeTab, setActiveTab] = useState<'schedule' | 'my-bookings' | 'classes'>('schedule');
  const [loading, setLoading] = useState(true);
  const [schedules, setSchedules] = useState<ClassSchedule[]>([]);
  const [myBookings, setMyBookings] = useState<ClassBooking[]>([]);
  const [classes, setClasses] = useState<GymClass[]>([]);
  const [trainers, setTrainers] = useState<StaffResponse[]>([]);

  // Action states
  const [actionScheduleId, setActionScheduleId] = useState<string | null>(null);
  const [bookingLoading, setBookingLoading] = useState(false);

  // Roster modal
  const [rosterScheduleId, setRosterScheduleId] = useState<string | null>(null);
  const [rosterData, setRosterData] = useState<ClassRoster | null>(null);
  const [rosterLoading, setRosterLoading] = useState(false);

  // Create class modal
  const [showCreateClassModal, setShowCreateClassModal] = useState(false);
  const [newClassName, setNewClassName] = useState('');
  const [newClassCategory, setNewClassCategory] = useState('Cardio');
  const [newClassDescription, setNewClassDescription] = useState('');
  const [newClassCapacity, setNewClassCapacity] = useState(20);
  const [newClassDuration, setNewClassDuration] = useState(60);
  const [creatingClass, setCreatingClass] = useState(false);

  // Schedule class modal
  const [showScheduleModal, setShowScheduleModal] = useState(false);
  const [schedClassId, setSchedClassId] = useState('');
  const [schedTrainerId, setSchedTrainerId] = useState('');
  const [schedRoom, setSchedRoom] = useState('Main Studio');
  const [schedStartTime, setSchedStartTime] = useState('');
  const [schedDuration, setSchedDuration] = useState(60);
  const [schedCapacity, setSchedCapacity] = useState(20);
  const [schedRepeatWeeks, setSchedRepeatWeeks] = useState(1);
  const [schedulingClass, setSchedulingClass] = useState(false);

  const loadData = async () => {
    setLoading(true);
    try {
      const [schedList, classList] = await Promise.all([
        classApi.getUpcomingSchedules(),
        classApi.getAllClasses(),
      ]);
      setSchedules(schedList);
      setClasses(classList);

      if (isMember) {
        const bookings = await classApi.getMyBookings();
        setMyBookings(bookings);
      }

      if (canManage) {
        try {
          const staffList = await staffApi.getAll();
          setTrainers(staffList.filter((s: StaffResponse) => s.role === 'ROLE_TRAINER' && s.status === 'ACTIVE'));
        } catch {
          // If staffApi fails or non-admin, ignore
        }
      }
    } catch (err: any) {
      toast.error('Failed to load class schedules', err.response?.data?.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [user]);

  const handleBook = async (scheduleId: string) => {
    setBookingLoading(true);
    setActionScheduleId(scheduleId);
    try {
      const res = await classApi.bookClass(scheduleId);
      toast.success(res.message);
      await loadData();
    } catch (err: any) {
      toast.error('Booking failed', err.response?.data?.message || 'Failed to book class');
    } finally {
      setBookingLoading(false);
      setActionScheduleId(null);
    }
  };

  const handleCancelBooking = async (bookingId: string) => {
    setBookingLoading(true);
    try {
      await classApi.cancelBooking(bookingId);
      toast.success('Booking cancelled successfully.');
      await loadData();
    } catch (err: any) {
      toast.error('Cancellation failed', err.response?.data?.message || 'Failed to cancel booking');
    } finally {
      setBookingLoading(false);
    }
  };

  const openRoster = async (scheduleId: string) => {
    setRosterScheduleId(scheduleId);
    setRosterLoading(true);
    try {
      const data = await classApi.getScheduleRoster(scheduleId);
      setRosterData(data);
    } catch (err: any) {
      toast.error('Roster error', err.response?.data?.message || 'Failed to load roster');
      setRosterScheduleId(null);
    } finally {
      setRosterLoading(false);
    }
  };

  const handleCreateClass = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newClassName.trim()) return;
    setCreatingClass(true);
    try {
      await classApi.createClass({
        name: newClassName.trim(),
        category: newClassCategory.trim(),
        description: newClassDescription.trim(),
        defaultCapacity: Number(newClassCapacity),
        defaultDurationMinutes: Number(newClassDuration),
      });
      toast.success(`Class "${newClassName}" created successfully!`);
      setShowCreateClassModal(false);
      setNewClassName('');
      setNewClassDescription('');
      await loadData();
    } catch (err: any) {
      toast.error('Create class failed', err.response?.data?.message || 'Failed to create class');
    } finally {
      setCreatingClass(false);
    }
  };

  const handleScheduleClass = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!schedClassId || !schedTrainerId || !schedStartTime) return;
    setSchedulingClass(true);
    try {
      const start = new Date(schedStartTime);
      const end = new Date(start.getTime() + Number(schedDuration) * 60000);

      await classApi.createSchedule({
        gymClassId: schedClassId,
        trainerId: schedTrainerId,
        room: schedRoom,
        startTime: start.toISOString().slice(0, 19),
        endTime: end.toISOString().slice(0, 19),
        capacity: Number(schedCapacity),
        repeatWeeks: Number(schedRepeatWeeks),
      });
      toast.success(
        schedRepeatWeeks > 1
          ? `Scheduled ${schedRepeatWeeks} weekly class sessions!`
          : 'Class session scheduled successfully!'
      );
      setShowScheduleModal(false);
      setSchedRepeatWeeks(1);
      await loadData();
    } catch (err: any) {
      toast.error('Scheduling failed', err.response?.data?.message || 'Failed to schedule class session');
    } finally {
      setSchedulingClass(false);
    }
  };

  const handleCancelSchedule = async (scheduleId: string, className: string) => {
    try {
      await classApi.cancelSchedule(scheduleId);
      toast.success('Session cancelled', `${className} has been cancelled and booked members notified.`);
      await loadData();
    } catch (err: any) {
      toast.error('Failed to cancel session', err.response?.data?.message || 'Unable to cancel session');
    }
  };

  const handleToggleAttendance = async (bookingId: string, currentlyAttended: boolean) => {
    try {
      await classApi.markAttendance(bookingId, !currentlyAttended);
      if (rosterScheduleId) {
        setRosterData(await classApi.getScheduleRoster(rosterScheduleId));
      }
      await loadData();
    } catch (err: any) {
      toast.error('Attendance update failed', err.response?.data?.message || 'Failed to mark attendance');
    }
  };

  const formatScheduleTime = (startStr: string, endStr: string) => {
    const start = new Date(startStr);
    const end = new Date(endStr);
    const dateFormatted = start.toLocaleDateString(undefined, {
      weekday: 'short',
      month: 'short',
      day: 'numeric',
    });
    const startTimeFormatted = start.toLocaleTimeString(undefined, {
      hour: '2-digit',
      minute: '2-digit',
    });
    const endTimeFormatted = end.toLocaleTimeString(undefined, {
      hour: '2-digit',
      minute: '2-digit',
    });
    return { dateFormatted, timeRange: `${startTimeFormatted} - ${endTimeFormatted}` };
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-white tracking-tight flex items-center gap-2">
            <Users className="w-7 h-7 text-amber-400" />
            Class Schedules & Bookings
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Browse upcoming gym group workouts, book reservations, or manage waitlists.
          </p>
        </div>

        {/* Action Buttons for Staff */}
        <div className="flex items-center gap-2">
          {isAdmin && (
            <button
              onClick={() => setShowCreateClassModal(true)}
              className="px-3.5 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-white font-medium text-sm flex items-center gap-2 border border-slate-700 transition"
            >
              <Plus className="w-4 h-4 text-blue-400" />
              Add Class Type
            </button>
          )}
          {canManage && (
            <button
              onClick={() => {
                if (classes.length > 0 && !schedClassId) {
                  setSchedClassId(classes[0].id);
                  setSchedCapacity(classes[0].defaultCapacity);
                  setSchedDuration(classes[0].defaultDurationMinutes);
                }
                if (isTrainer && user?.id) {
                  setSchedTrainerId(user.id);
                } else if (trainers.length > 0 && !schedTrainerId) {
                  setSchedTrainerId(trainers[0].id);
                }
                setShowScheduleModal(true);
              }}
              className="px-4 py-2 rounded-xl bg-amber-500 hover:bg-amber-400 text-slate-950 font-semibold text-sm flex items-center gap-2 shadow-lg shadow-amber-500/20 transition"
            >
              <Calendar className="w-4 h-4" />
              Schedule Session
            </button>
          )}
        </div>
      </div>

      {/* Navigation Tabs */}
      <div className="flex gap-2 border-b border-slate-800 pb-2">
        <button
          onClick={() => setActiveTab('schedule')}
          className={`px-4 py-2 rounded-lg text-sm font-semibold transition flex items-center gap-2 ${
            activeTab === 'schedule'
              ? 'bg-amber-500/10 text-amber-400 border border-amber-500/30'
              : 'text-slate-400 hover:text-white hover:bg-slate-800/40'
          }`}
        >
          <Calendar className="w-4 h-4" />
          Upcoming Sessions ({schedules.length})
        </button>

        {isMember && (
          <button
            onClick={() => setActiveTab('my-bookings')}
            className={`px-4 py-2 rounded-lg text-sm font-semibold transition flex items-center gap-2 ${
              activeTab === 'my-bookings'
                ? 'bg-amber-500/10 text-amber-400 border border-amber-500/30'
                : 'text-slate-400 hover:text-white hover:bg-slate-800/40'
            }`}
          >
            <CheckCircle2 className="w-4 h-4" />
            My Bookings ({myBookings.length})
          </button>
        )}

        {isAdmin && (
          <button
            onClick={() => setActiveTab('classes')}
            className={`px-4 py-2 rounded-lg text-sm font-semibold transition flex items-center gap-2 ${
              activeTab === 'classes'
                ? 'bg-amber-500/10 text-amber-400 border border-amber-500/30'
                : 'text-slate-400 hover:text-white hover:bg-slate-800/40'
            }`}
          >
            <Sparkles className="w-4 h-4" />
            Class Catalog ({classes.length})
          </button>
        )}
      </div>

      {/* Main Tab Views */}
      {loading ? (
        <div className="py-20 flex justify-center">
          <Spinner className="w-8 h-8 text-amber-400" label="Loading classes…" />
        </div>
      ) : (
        <>
          {activeTab === 'schedule' && (
            schedules.length === 0 ? (
              <div className="glass-panel p-12 text-center rounded-2xl border border-slate-800">
                <Calendar className="w-12 h-12 text-slate-600 mx-auto mb-3" />
                <h3 className="text-lg font-semibold text-white">No upcoming sessions</h3>
                <p className="text-sm text-slate-400 max-w-md mx-auto mt-1">
                  There are no group workout sessions scheduled for the next 14 days. Check back soon or contact gym staff.
                </p>
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                {schedules.map((sched) => {
                  const { dateFormatted, timeRange } = formatScheduleTime(sched.startTime, sched.endTime);
                  const isFull = sched.availableSpots <= 0;
                  const isBooked = sched.userBookingStatus === 'CONFIRMED';
                  const isWaitlisted = sched.userBookingStatus === 'WAITLISTED';

                  return (
                    <div
                      key={sched.id}
                      className="glass-panel rounded-2xl border border-slate-800 p-5 flex flex-col justify-between hover:border-slate-700 transition"
                    >
                      <div className="space-y-3">
                        <div className="flex items-start justify-between gap-2">
                          <div>
                            <span className="text-xs font-semibold px-2.5 py-1 rounded-full bg-slate-800 text-amber-400 border border-slate-700">
                              {sched.classCategory}
                            </span>
                            <h3 className="text-lg font-bold text-white mt-2">{sched.className}</h3>
                          </div>
                          {isBooked && (
                            <span className="inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                              Booked
                            </span>
                          )}
                          {isWaitlisted && (
                            <span className="inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-400 border border-amber-500/20">
                              Waitlist #{sched.userWaitlistPosition}
                            </span>
                          )}
                        </div>

                        <div className="space-y-2 text-xs text-slate-300 pt-1">
                          <div className="flex items-center gap-2">
                            <Calendar className="w-4 h-4 text-slate-400" />
                            <span className="font-medium text-white">{dateFormatted}</span>
                          </div>
                          <div className="flex items-center gap-2">
                            <Clock className="w-4 h-4 text-slate-400" />
                            <span>{timeRange}</span>
                          </div>
                          <div className="flex items-center gap-2">
                            <MapPin className="w-4 h-4 text-slate-400" />
                            <span>{sched.room}</span>
                          </div>
                          <div className="flex items-center gap-2">
                            <UserCheck className="w-4 h-4 text-slate-400" />
                            <span>Trainer: {sched.trainerName}</span>
                          </div>
                        </div>

                        {/* Capacity Indicator */}
                        <div className="pt-2">
                          <div className="flex justify-between text-xs mb-1.5">
                            <span className="text-slate-400">Capacity</span>
                            <span className={isFull ? 'text-amber-400 font-semibold' : 'text-slate-300'}>
                              {sched.confirmedCount} / {sched.capacity} booked
                            </span>
                          </div>
                          <div className="w-full bg-slate-800 h-2 rounded-full overflow-hidden">
                            <div
                              className={`h-full rounded-full transition-all duration-300 ${
                                isFull ? 'bg-amber-500' : 'bg-blue-500'
                              }`}
                              style={{
                                width: `${Math.min(100, (sched.confirmedCount / sched.capacity) * 100)}%`,
                              }}
                            />
                          </div>
                          {sched.waitlistCount > 0 && (
                            <p className="text-[11px] text-amber-400/90 mt-1 flex items-center gap-1">
                              <ListOrdered className="w-3 h-3" />
                              {sched.waitlistCount} member{sched.waitlistCount === 1 ? '' : 's'} on waitlist
                            </p>
                          )}
                        </div>
                      </div>

                      {/* Footer actions */}
                      <div className="pt-4 mt-3 border-t border-slate-800/80 flex items-center justify-between gap-2">
                        {canManage && (
                          <div className="flex items-center gap-2">
                            <button
                              onClick={() => openRoster(sched.id)}
                              className="text-xs text-slate-300 hover:text-white font-medium flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-slate-800/70 hover:bg-slate-800 border border-slate-700/60 transition"
                            >
                              <Users className="w-3.5 h-3.5 text-blue-400" />
                              View Roster
                            </button>
                            <button
                              onClick={() => handleCancelSchedule(sched.id, sched.className)}
                              className="text-xs text-rose-400 hover:text-rose-300 font-medium px-2.5 py-1.5 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/20 transition"
                            >
                              Cancel
                            </button>
                          </div>
                        )}

                        {isMember && (
                          <div className="ml-auto">
                            {isBooked || isWaitlisted ? (
                              <span className="text-xs text-emerald-400 font-medium">
                                {isBooked ? 'Spot Reserved' : `On Waitlist (#${sched.userWaitlistPosition})`}
                              </span>
                            ) : (
                              <button
                                onClick={() => handleBook(sched.id)}
                                disabled={bookingLoading && actionScheduleId === sched.id}
                                className={`px-3.5 py-1.5 rounded-xl text-xs font-semibold flex items-center gap-1.5 transition ${
                                  isFull
                                    ? 'bg-amber-500/20 hover:bg-amber-500/30 text-amber-300 border border-amber-500/30'
                                    : 'bg-blue-600 hover:bg-blue-500 text-white shadow-md shadow-blue-600/20'
                                }`}
                              >
                                {bookingLoading && actionScheduleId === sched.id ? (
                                  <Spinner className="w-3.5 h-3.5" />
                                ) : isFull ? (
                                  <>
                                    <ListOrdered className="w-3.5 h-3.5" />
                                    Join Waitlist
                                  </>
                                ) : (
                                  <>
                                    <Plus className="w-3.5 h-3.5" />
                                    Book Spot
                                  </>
                                )}
                              </button>
                            )}
                          </div>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            )
          )}

          {activeTab === 'my-bookings' && (
            myBookings.length === 0 ? (
              <div className="glass-panel p-12 text-center rounded-2xl border border-slate-800">
                <CheckCircle2 className="w-12 h-12 text-slate-600 mx-auto mb-3" />
                <h3 className="text-lg font-semibold text-white">No active class bookings</h3>
                <p className="text-sm text-slate-400 max-w-md mx-auto mt-1">
                  You haven't reserved any spots for upcoming classes. Switch to the Upcoming Sessions tab to reserve a spot.
                </p>
              </div>
            ) : (
              <div className="space-y-3">
                {myBookings.map((b) => {
                  const { dateFormatted, timeRange } = formatScheduleTime(b.startTime, b.endTime);
                  const isConfirmed = b.status === 'CONFIRMED';

                  return (
                    <div
                      key={b.bookingId}
                      className="glass-panel rounded-2xl border border-slate-800 p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
                    >
                      <div className="space-y-1">
                        <div className="flex items-center gap-2">
                          <h4 className="font-bold text-white text-base">{b.className}</h4>
                          <span
                            className={`inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold ${
                              isConfirmed
                                ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                                : 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                            }`}
                          >
                            {isConfirmed ? 'Confirmed' : `Waitlist #${b.waitlistPosition}`}
                          </span>
                        </div>
                        <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-400">
                          <span>{dateFormatted}</span>
                          <span>•</span>
                          <span>{timeRange}</span>
                          <span>•</span>
                          <span>Studio: {b.room}</span>
                          <span>•</span>
                          <span>Trainer: {b.trainerName}</span>
                        </div>
                      </div>

                      <button
                        onClick={() => handleCancelBooking(b.bookingId)}
                        disabled={bookingLoading}
                        className="self-start sm:self-center px-3.5 py-1.5 rounded-xl border border-red-500/30 text-xs font-semibold text-red-400 hover:bg-red-500/10 transition flex items-center gap-1.5"
                      >
                        <X className="w-3.5 h-3.5" />
                        Cancel Booking
                      </button>
                    </div>
                  );
                })}
              </div>
            )
          )}

          {activeTab === 'classes' && (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
              {classes.map((c) => (
                <div key={c.id} className="glass-panel rounded-2xl border border-slate-800 p-5 space-y-3">
                  <div className="flex justify-between items-start">
                    <div>
                      <span className="text-xs font-semibold px-2.5 py-1 rounded-full bg-slate-800 text-blue-400 border border-slate-700">
                        {c.category}
                      </span>
                      <h3 className="text-lg font-bold text-white mt-2">{c.name}</h3>
                    </div>
                    <span
                      className={`inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold ${
                        c.active
                          ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                          : 'bg-slate-500/10 text-slate-400 border border-slate-500/20'
                      }`}
                    >
                      {c.active ? 'Active' : 'Archived'}
                    </span>
                  </div>

                  {c.description && (
                    <p className="text-xs text-slate-400 line-clamp-2">{c.description}</p>
                  )}

                  <div className="flex justify-between text-xs text-slate-300 pt-2 border-t border-slate-800/80">
                    <span>Default Capacity: {c.defaultCapacity}</span>
                    <span>Duration: {c.defaultDurationMinutes} mins</span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}

      {/* Roster Modal */}
      {rosterScheduleId && (
        <Modal
          open={!!rosterScheduleId}
          onClose={() => {
            setRosterScheduleId(null);
            setRosterData(null);
          }}
          title={rosterData ? `${rosterData.className} - Roster` : 'Class Roster'}
        >
          {rosterLoading ? (
            <div className="py-12 flex justify-center">
              <Spinner className="w-6 h-6 text-blue-400" />
            </div>
          ) : rosterData ? (
            <div className="space-y-5">
              <div className="glass-panel p-4 rounded-xl border border-slate-800 text-xs space-y-1">
                <p className="text-slate-300">
                  <strong className="text-white">Trainer:</strong> {rosterData.trainerName} |{' '}
                  <strong className="text-white">Studio:</strong> {rosterData.room}
                </p>
                <p className="text-slate-400">
                  Capacity: {rosterData.confirmedAttendees.length} / {rosterData.capacity}
                </p>
              </div>

              {/* Confirmed Attendees */}
              <div>
                <h4 className="text-sm font-semibold text-white mb-2 flex items-center gap-1.5">
                  <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                  Confirmed Attendees ({rosterData.confirmedAttendees.length})
                </h4>
                {rosterData.confirmedAttendees.length === 0 ? (
                  <p className="text-xs text-slate-500 py-3 text-center">No confirmed bookings yet</p>
                ) : (
                  <div className="space-y-2 max-h-52 overflow-y-auto pr-1">
                    {rosterData.confirmedAttendees.map((a) => {
                      const attended = a.status === 'ATTENDED';
                      return (
                        <div
                          key={a.bookingId}
                          className="flex items-center justify-between p-2.5 rounded-lg bg-slate-900 border border-slate-800 text-xs"
                        >
                          <div>
                            <p className="font-semibold text-white">{a.memberName}</p>
                            <p className="text-slate-400 text-[11px]">{a.memberCode} • {a.phone || 'No phone'}</p>
                          </div>
                          <button
                            type="button"
                            onClick={() => handleToggleAttendance(a.bookingId, attended)}
                            className={`inline-flex items-center px-2.5 py-1 rounded-full text-xs font-semibold border transition ${
                              attended
                                ? 'bg-cyan-500/15 text-cyan-300 border-cyan-500/30 hover:bg-cyan-500/25'
                                : 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20 hover:bg-emerald-500/20'
                            }`}
                          >
                            {attended ? 'Attended ✓' : 'Mark Attended'}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              {/* Waitlist Attendees */}
              <div>
                <h4 className="text-sm font-semibold text-white mb-2 flex items-center gap-1.5">
                  <ListOrdered className="w-4 h-4 text-amber-400" />
                  Waitlist ({rosterData.waitlistAttendees.length})
                </h4>
                {rosterData.waitlistAttendees.length === 0 ? (
                  <p className="text-xs text-slate-500 py-3 text-center">No members on waitlist</p>
                ) : (
                  <div className="space-y-2 max-h-40 overflow-y-auto pr-1">
                    {rosterData.waitlistAttendees.map((a) => (
                      <div
                        key={a.bookingId}
                        className="flex items-center justify-between p-2.5 rounded-lg bg-slate-900 border border-slate-800 text-xs"
                      >
                        <div>
                          <p className="font-semibold text-white">
                            #{a.waitlistPosition} {a.memberName}
                          </p>
                          <p className="text-slate-400 text-[11px]">{a.memberCode} • {a.phone || 'No phone'}</p>
                        </div>
                        <span className="inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-400 border border-amber-500/20">
                          Position #{a.waitlistPosition}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          ) : null}
        </Modal>
      )}

      {/* Create Class Template Modal (Admin) */}
      {showCreateClassModal && (
        <Modal
          open={showCreateClassModal}
          onClose={() => setShowCreateClassModal(false)}
          title="Create Class Type"
        >
          <form onSubmit={handleCreateClass} className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Class Name</label>
              <input
                type="text"
                required
                value={newClassName}
                onChange={(e) => setNewClassName(e.target.value)}
                placeholder="e.g. Spin & HIIT, Power Yoga"
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Category</label>
              <select
                value={newClassCategory}
                onChange={(e) => setNewClassCategory(e.target.value)}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              >
                <option value="Cardio">Cardio</option>
                <option value="Strength">Strength</option>
                <option value="HIIT">HIIT</option>
                <option value="Flexibility">Flexibility</option>
                <option value="Martial Arts">Martial Arts</option>
                <option value="General">General</option>
              </select>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Description</label>
              <textarea
                value={newClassDescription}
                onChange={(e) => setNewClassDescription(e.target.value)}
                placeholder="Brief summary of class intensity, goals, and equipment required"
                rows={2}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">Default Capacity</label>
                <input
                  type="number"
                  min={1}
                  required
                  value={newClassCapacity}
                  onChange={(e) => setNewClassCapacity(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">Duration (minutes)</label>
                <input
                  type="number"
                  min={15}
                  required
                  value={newClassDuration}
                  onChange={(e) => setNewClassDuration(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                />
              </div>
            </div>

            <div className="pt-2 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowCreateClassModal(false)}
                className="px-4 py-2 rounded-xl text-slate-400 hover:text-white text-xs font-medium"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={creatingClass}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold flex items-center gap-1.5"
              >
                {creatingClass && <Spinner className="w-3.5 h-3.5" />}
                Save Class
              </button>
            </div>
          </form>
        </Modal>
      )}

      {/* Schedule Session Modal */}
      {showScheduleModal && (
        <Modal
          open={showScheduleModal}
          onClose={() => setShowScheduleModal(false)}
          title="Schedule Group Class Session"
        >
          <form onSubmit={handleScheduleClass} className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Class Type</label>
              <select
                required
                value={schedClassId}
                onChange={(e) => {
                  setSchedClassId(e.target.value);
                  const selected = classes.find((c) => c.id === e.target.value);
                  if (selected) {
                    setSchedCapacity(selected.defaultCapacity);
                    setSchedDuration(selected.defaultDurationMinutes);
                  }
                }}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              >
                {classes.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name} ({c.category})
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Assigned Trainer</label>
              {isTrainer ? (
                <input
                  type="text"
                  disabled
                  value={user?.fullName || 'Current Trainer'}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900/60 border border-slate-800 text-slate-400 text-sm"
                />
              ) : (
                <select
                  required
                  value={schedTrainerId}
                  onChange={(e) => setSchedTrainerId(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                >
                  <option value="">Select Trainer</option>
                  {trainers.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.fullName}
                    </option>
                  ))}
                </select>
              )}
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Room / Studio</label>
              <input
                type="text"
                required
                value={schedRoom}
                onChange={(e) => setSchedRoom(e.target.value)}
                placeholder="e.g. Studio A, Functional Area"
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Start Date & Time</label>
              <input
                type="datetime-local"
                required
                value={schedStartTime}
                onChange={(e) => setSchedStartTime(e.target.value)}
                className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
              />
            </div>

            <div className="grid grid-cols-3 gap-3">
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">Duration (min)</label>
                <input
                  type="number"
                  min={15}
                  required
                  value={schedDuration}
                  onChange={(e) => setSchedDuration(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">Max Capacity</label>
                <input
                  type="number"
                  min={1}
                  required
                  value={schedCapacity}
                  onChange={(e) => setSchedCapacity(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">Repeat Weeks</label>
                <input
                  type="number"
                  min={1}
                  max={12}
                  value={schedRepeatWeeks}
                  onChange={(e) => setSchedRepeatWeeks(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl bg-slate-900 border border-slate-700 text-white text-sm focus:border-blue-500"
                />
              </div>
            </div>

            <div className="pt-2 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowScheduleModal(false)}
                className="px-4 py-2 rounded-xl text-slate-400 hover:text-white text-xs font-medium"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={schedulingClass}
                className="px-4 py-2 rounded-xl bg-amber-500 hover:bg-amber-400 text-slate-950 text-xs font-semibold flex items-center gap-1.5"
              >
                {schedulingClass && <Spinner className="w-3.5 h-3.5" />}
                Schedule Session
              </button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  );
};
