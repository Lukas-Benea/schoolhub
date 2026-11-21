import { HttpClient, HttpEvent, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Absence, AbsenceResponse, AbsenceStats, FreeRooms, Gradebook, GradebookSummary, GradeColumnInput, GradeEntryInput,
  HomeworkItem, MyGradebook, Poll, MoodleAssignmentDetail, MoodleAssignmentList, MoodleStatus, AdminStatus, AnnouncementPage, AuthConfig, CalendarEvent, CalendarOptions, CalendarResponse, EventInput, UpcomingEvent, ChatMessage, ChatSearchHit, ChatSummary, Contact, MessagePage, ClassroomDetail, ClassroomSummary, FeedItem, FileEntry, FileListing,
  FolderEntry, Member, LoginResponse, LoginType, RefreshResponse, SearchHit, Settings,
  TimetableMeta, TimetableResponse, TodayResponse, User,
} from './api.types';

/** Dünne, typisierte Hülle um die REST-API des Backends. */
@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  authConfig(): Observable<AuthConfig> {
    return this.http.get<AuthConfig>('/api/auth/config');
  }

  loginUntis(body: { server?: string; school?: string; username: string; secret: string; type: LoginType }) {
    return this.http.post<LoginResponse>('/api/auth/login/untis', body);
  }

  loginLocal(username: string, password: string) {
    return this.http.post<LoginResponse>('/api/auth/login/local', { username, password });
  }

  loginDemo(persona: string) {
    return this.http.post<LoginResponse>('/api/auth/login/demo', { persona });
  }

  me() {
    return this.http.get<User>('/api/auth/me');
  }

  logout() {
    return this.http.post<void>('/api/auth/logout', {});
  }

  today() {
    return this.http.get<TodayResponse>('/api/today');
  }

  timetable(from: string, to: string) {
    return this.http.get<TimetableResponse>('/api/timetable', { params: new HttpParams().set('from', from).set('to', to) });
  }

  refresh(date: string) {
    return this.http.post<RefreshResponse>('/api/timetable/refresh', {}, { params: { date } });
  }

  meta() {
    return this.http.get<TimetableMeta>('/api/timetable/meta');
  }

  setColor(code: string, color: string) {
    return this.http.put<Record<string, string>>(`/api/subject-styles/${encodeURIComponent(code)}`, { color });
  }

  resetColor(code: string) {
    return this.http.delete<Record<string, string>>(`/api/subject-styles/${encodeURIComponent(code)}`);
  }

  setNote(key: string, text: string) {
    return this.http.put<{ text: string | null }>(`/api/lesson-notes/${encodeURIComponent(key)}`, { text });
  }

  search(q: string) {
    return this.http.get<SearchHit[]>('/api/search', { params: { q } });
  }

  settings() {
    return this.http.get<Settings>('/api/settings');
  }

  saveSettings(s: Settings) {
    return this.http.put<Settings>('/api/settings', s);
  }

  adminStatus() {
    return this.http.get<AdminStatus>('/api/admin/status');
  }

  // ── Klassenräume ──────────────────────────────────────────

  classrooms() {
    return this.http.get<ClassroomSummary[]>('/api/classrooms');
  }

  classroomFeed(limit = 5) {
    return this.http.get<FeedItem[]>('/api/classrooms/feed', { params: { limit } });
  }

  classroom(id: number) {
    return this.http.get<ClassroomDetail>(`/api/classrooms/${id}`);
  }

  members(id: number) {
    return this.http.get<Member[]>(`/api/classrooms/${id}/members`);
  }

  setMemberRole(id: number, userId: number, role: 'STUDENT' | 'CLASS_REP') {
    return this.http.put<Member[]>(`/api/classrooms/${id}/members/${userId}/role`, { role });
  }

  markSeen(id: number) {
    return this.http.post<void>(`/api/classrooms/${id}/seen`, {});
  }

  announcements(id: number, before?: number | null) {
    const params: Record<string, string> = before ? { before: String(before) } : {};
    return this.http.get<AnnouncementPage>(`/api/classrooms/${id}/announcements`, { params });
  }

  postAnnouncement(id: number, body: string, files: File[]): Observable<HttpEvent<{ id: number }>> {
    const form = new FormData();
    form.append('body', body);
    files.forEach((f) => form.append('files', f, f.name));
    return this.http.post<{ id: number }>(`/api/classrooms/${id}/announcements`, form, { reportProgress: true, observe: 'events' });
  }

  editAnnouncement(id: number, body: string) {
    return this.http.put<void>(`/api/announcements/${id}`, { body });
  }

  deleteAnnouncement(id: number) {
    return this.http.delete<void>(`/api/announcements/${id}`);
  }

  pinAnnouncement(id: number, pinned: boolean) {
    return this.http.put<void>(`/api/announcements/${id}/pin`, { pinned });
  }

  comment(announcementId: number, body: string) {
    return this.http.post<{ id: number }>(`/api/announcements/${announcementId}/comments`, { body });
  }

  deleteComment(id: number) {
    return this.http.delete<void>(`/api/comments/${id}`);
  }

  // ── Dateien ───────────────────────────────────────────────

  files(classroomId: number, folder: string | number | null) {
    const params: Record<string, string> = folder != null ? { folder: String(folder) } : {};
    return this.http.get<FileListing>(`/api/classrooms/${classroomId}/files`, { params });
  }

  createFolder(classroomId: number, name: string, parentId: number | null) {
    return this.http.post<FolderEntry>(`/api/classrooms/${classroomId}/folders`, { name, parentId });
  }

  deleteFolder(id: number) {
    return this.http.delete<void>(`/api/folders/${id}`);
  }

  uploadFile(classroomId: number, file: File, folderId: number | null): Observable<HttpEvent<FileEntry>> {
    const form = new FormData();
    if (folderId != null) form.append('folderId', String(folderId));
    form.append('file', file, file.name);
    return this.http.post<FileEntry>(`/api/classrooms/${classroomId}/files`, form, { reportProgress: true, observe: 'events' });
  }

  deleteFile(id: number) {
    return this.http.delete<void>(`/api/files/${id}`);
  }

  /** Dateiinhalt als Blob (der Aufruf braucht das JWT, daher kein direkter Link). */
  fileBlob(id: number) {
    return this.http.get(`/api/files/${id}/content`, { responseType: 'blob' });
  }

  // ── Chats ─────────────────────────────────────────────────

  wsTicket() {
    return this.http.post<{ ticket: string }>('/api/chats/ws-ticket', {});
  }

  chats() {
    return this.http.get<ChatSummary[]>('/api/chats');
  }

  chat(id: number) {
    return this.http.get<ChatSummary>(`/api/chats/${id}`);
  }

  chatContacts() {
    return this.http.get<Contact[]>('/api/chats/contacts');
  }

  openDirectChat(userId: number) {
    return this.http.post<ChatSummary>('/api/chats/direct', { userId });
  }

  chatMessages(id: number, before?: number | null) {
    const params: Record<string, string> = before ? { before: String(before) } : {};
    return this.http.get<MessagePage>(`/api/chats/${id}/messages`, { params });
  }

  sendChatMessage(id: number, body: string, files: File[]): Observable<HttpEvent<ChatMessage>> {
    const form = new FormData();
    form.append('body', body);
    files.forEach((f) => form.append('files', f, f.name));
    return this.http.post<ChatMessage>(`/api/chats/${id}/messages`, form, { reportProgress: true, observe: 'events' });
  }

  deleteChatMessage(id: number) {
    return this.http.delete<void>(`/api/chat-messages/${id}`);
  }

  markChatRead(id: number, lastReadId: number) {
    return this.http.post<{ lastReadId: number }>(`/api/chats/${id}/read`, { lastReadId });
  }

  searchChats(q: string) {
    return this.http.get<ChatSearchHit[]>('/api/chats/search', { params: { q } });
  }

  chatFileBlob(id: number) {
    return this.http.get(`/api/chat-files/${id}/content`, { responseType: 'blob' });
  }

  // ── Kalender ──────────────────────────────────────────────

  calendar(from: string, to: string) {
    return this.http.get<CalendarResponse>('/api/calendar', { params: { from, to } });
  }

  upcomingEvents(days = 21) {
    return this.http.get<UpcomingEvent[]>('/api/calendar/upcoming', { params: { days } });
  }

  calendarOptions() {
    return this.http.get<CalendarOptions>('/api/calendar/options');
  }

  createEvent(input: EventInput) {
    return this.http.post<CalendarEvent>('/api/calendar/events', input);
  }

  updateEvent(id: number, input: EventInput) {
    return this.http.put<CalendarEvent>(`/api/calendar/events/${id}`, input);
  }

  deleteEvent(id: number) {
    return this.http.delete<void>(`/api/calendar/events/${id}`);
  }

  setEventReminders(id: number, days: number[] | null) {
    return this.http.put<CalendarEvent>(`/api/calendar/events/${id}/reminders`, { days });
  }

  // ── Abwesenheiten ─────────────────────────────────────────

  absences() {
    return this.http.get<AbsenceResponse>('/api/absences');
  }

  absenceReminders() {
    return this.http.get<Absence[]>('/api/absences/reminders');
  }

  markHandedIn(id: number) {
    return this.http.post<void>(`/api/absences/${id}/handed-in`, {});
  }

  undoHandedIn(id: number) {
    return this.http.delete<void>(`/api/absences/${id}/handed-in`);
  }

  // ── Moodle ────────────────────────────────────────────────

  moodleStatus() {
    return this.http.get<MoodleStatus>('/api/moodle/status');
  }

  moodleConnect(body: { baseUrl?: string; username?: string; password?: string; token?: string }) {
    return this.http.post<MoodleStatus>('/api/moodle/connect', body);
  }

  moodleDisconnect() {
    return this.http.delete<void>('/api/moodle/connect');
  }

  moodleAssignments() {
    return this.http.get<MoodleAssignmentList>('/api/moodle/assignments');
  }

  moodleAssignment(id: number) {
    return this.http.get<MoodleAssignmentDetail>(`/api/moodle/assignments/${id}`);
  }

  moodleSaveDraft(id: number, files: File[]): Observable<HttpEvent<MoodleAssignmentDetail>> {
    const form = new FormData();
    files.forEach((f) => form.append('files', f, f.name));
    return this.http.post<MoodleAssignmentDetail>(`/api/moodle/assignments/${id}/draft`, form, { reportProgress: true, observe: 'events' });
  }

  moodleSubmit(id: number, acceptStatement: boolean) {
    return this.http.post<MoodleAssignmentDetail>(`/api/moodle/assignments/${id}/submit`, { confirmed: true, acceptStatement });
  }

  // ── Push ──────────────────────────────────────────────────

  pushConfig() {
    return this.http.get<{ enabled: boolean; publicKey: string | null; devices: number }>('/api/push/config');
  }

  pushSubscribe(subscription: PushSubscriptionJSON) {
    return this.http.post<void>('/api/push/subscriptions', { ...subscription, userAgent: navigator.userAgent });
  }

  pushUnsubscribe(endpoint: string) {
    return this.http.post<void>('/api/push/unsubscribe', { endpoint });
  }

  pushTest() {
    return this.http.post<{ sent: number; failed: number; removed: number }>('/api/push/test', {});
  }

  // ── Noten ─────────────────────────────────────────────────

  gradebooks() {
    return this.http.get<GradebookSummary[]>('/api/gradebooks');
  }

  gradebookOptions() {
    return this.http.get<{ classrooms: { id: number; name: string }[]; subjects: { id: null; name: string }[]; subjectCodes: string[] }>('/api/gradebooks/options');
  }

  createGradebook(classroomId: number, subjectCode: string, title?: string) {
    return this.http.post<Gradebook>('/api/gradebooks', { classroomId, subjectCode, title });
  }

  gradebook(id: number) {
    return this.http.get<Gradebook>(`/api/gradebooks/${id}`);
  }

  updateGradebook(id: number, body: { title?: string; gradeKey?: string; showAverage?: boolean }) {
    return this.http.put<Gradebook>(`/api/gradebooks/${id}`, body);
  }

  deleteGradebook(id: number) {
    return this.http.delete<void>(`/api/gradebooks/${id}`);
  }

  saveGradeCategory(id: number, categoryId: number | null, body: { name: string; weight: number }) {
    return categoryId
      ? this.http.put<Gradebook>(`/api/gradebooks/${id}/categories/${categoryId}`, body)
      : this.http.post<Gradebook>(`/api/gradebooks/${id}/categories`, body);
  }

  deleteGradeCategory(id: number, categoryId: number) {
    return this.http.delete<Gradebook>(`/api/gradebooks/${id}/categories/${categoryId}`);
  }

  saveGradeColumn(id: number, columnId: number | null, body: GradeColumnInput) {
    return columnId
      ? this.http.put<Gradebook>(`/api/gradebooks/${id}/columns/${columnId}`, body)
      : this.http.post<Gradebook>(`/api/gradebooks/${id}/columns`, body);
  }

  deleteGradeColumn(id: number, columnId: number) {
    return this.http.delete<Gradebook>(`/api/gradebooks/${id}/columns/${columnId}`);
  }

  saveGradeEntries(id: number, entries: GradeEntryInput[]) {
    return this.http.put<Gradebook>(`/api/gradebooks/${id}/entries`, entries);
  }

  saveFinalGrade(id: number, studentId: number, grade: number | null, comment: string | null) {
    return this.http.put<Gradebook>(`/api/gradebooks/${id}/final/${studentId}`, { grade, comment });
  }

  gradebookEvents(id: number) {
    return this.http.get<{ id: number; title: string; kind: string; date: string; subjectCode: string | null }[]>(`/api/gradebooks/${id}/events`);
  }

  gradebookCsv(id: number) {
    return this.http.get(`/api/gradebooks/${id}/export.csv`, { responseType: 'blob' });
  }

  myGrades() {
    return this.http.get<MyGradebook[]>('/api/grades/me');
  }

  // ── Extras ────────────────────────────────────────────────

  absenceStats() {
    return this.http.get<AbsenceStats>('/api/absences/stats');
  }

  homework(all = false) {
    return this.http.get<HomeworkItem[]>('/api/homework', { params: all ? { all: 'true' } : {} });
  }

  createHomework(body: { title: string; subjectCode: string | null; dueDate: string | null; notes: string | null }) {
    return this.http.post<HomeworkItem>('/api/homework', body);
  }

  updateHomework(id: number, body: Partial<{ title: string; subjectCode: string | null; dueDate: string | null; notes: string | null; done: boolean }>) {
    return this.http.put<HomeworkItem>(`/api/homework/${id}`, body);
  }

  deleteHomework(id: number) {
    return this.http.delete<void>(`/api/homework/${id}`);
  }

  freeRooms(date: string) {
    return this.http.get<FreeRooms>('/api/rooms/free', { params: { date } });
  }

  createPoll(chatId: number, body: { question: string; options: string[]; multiple: boolean; anonymous: boolean }) {
    return this.http.post<ChatMessage>(`/api/chats/${chatId}/polls`, body);
  }

  votePoll(messageId: number, optionIds: number[]) {
    return this.http.post<Poll>(`/api/polls/${messageId}/vote`, { optionIds });
  }

  closePoll(messageId: number) {
    return this.http.post<Poll>(`/api/polls/${messageId}/close`, {});
  }

  icalLink() {
    return this.http.get<{ link?: { url: string; webcal: string } }>('/api/ical');
  }

  createIcalLink() {
    return this.http.post<{ link: { url: string; webcal: string } }>('/api/ical', {});
  }

  deleteIcalLink() {
    return this.http.delete<void>('/api/ical');
  }
}
