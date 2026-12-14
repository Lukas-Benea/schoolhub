export type Role = 'SCHUELER' | 'LEHRER' | 'ADMIN';
export type LoginType = 'PASSWORD' | 'SECRET';
export type LessonStatus = 'NORMAL' | 'SUBSTITUTION' | 'ROOM_CHANGE' | 'CANCELLED' | 'EXAM';

export interface User {
  id: number;
  username: string;
  displayName: string;
  role: Role;
  klasse: string | null;
  school: string;
  authSource: 'LOCAL' | 'UNTIS';
  untisConnected: boolean;
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: User;
}

export interface DemoPersona {
  key: string;
  label: string;
  description: string;
  role: Role;
}

export interface AuthConfig {
  mockMode: boolean;
  schoolName: string;
  server: string;
  school: string;
  loginTypes: LoginType[];
  demoPersonas: DemoPersona[];
  demoSecret: string | null;
}

export interface PlacedRef {
  code: string;
  name: string;
  originalCode: string | null;
}

export interface Lesson {
  key: string;
  untisId: number;
  date: string; // yyyy-MM-dd
  start: string; // HH:mm[:ss]
  end: string;
  unit: string | null;
  subject: { code: string; name: string };
  teachers: PlacedRef[];
  rooms: PlacedRef[];
  klassen: string[];
  status: LessonStatus;
  statusLabel: string;
  lessonText: string | null;
  substText: string | null;
  info: string | null;
  color: string;
  note: string | null;
  eventTitle: string | null;
  eventKind: EventKind | null;
}

export interface TimetableResponse {
  from: string;
  to: string;
  lessons: Lesson[];
  fetchedAt: string;
  nextRefreshAt: string;
  stale: boolean;
  source: 'mock' | 'untis';
}

export interface RefreshResponse {
  refreshed: boolean;
  fetchedAt: string;
  nextRefreshAt: string;
  message: string;
}

export interface MetaSubject {
  code: string;
  name: string;
  color: string;
  customColor: boolean;
}

export interface MetaElement {
  code: string;
  name: string;
}

export interface MetaUnit {
  name: string;
  start: string;
  end: string;
}

export interface TimetableMeta {
  subjects: MetaSubject[];
  teachers: MetaElement[];
  rooms: MetaElement[];
  klassen: MetaElement[];
  timegrid: MetaUnit[];
  source: string;
}

export interface TodayResponse {
  zone: string;
  now: string;
  date: string;
  isToday: boolean;
  schoolOverToday: boolean;
  current: Lesson | null;
  next: Lesson | null;
  lessons: Lesson[];
  changes: Lesson[];
  summary: {
    lessonCount: number;
    cancelledCount: number;
    changeCount: number;
    firstStart: string | null;
    lastEnd: string | null;
  };
  untisConnected: boolean;
  fetchedAt: string | null;
  stale: boolean;
}

export interface SearchHit {
  type: 'SUBJECT' | 'TEACHER' | 'ROOM';
  code: string;
  title: string;
  subtitle: string;
  color: string | null;
  nextDate: string | null;
  nextTime: string | null;
  nextLessonKey: string | null;
}

export interface Settings {
  theme: 'system' | 'light' | 'dark';
  defaultView: 'WEEK' | 'DAY';
  showWeekend: boolean;
  reminderDays: number[];
  excuseDeadlineDays: number;
  push: PushPrefs;
}

export interface PushPrefs {
  exams: boolean;
  excuses: boolean;
  moodle: boolean;
  timetable: boolean;
  chat: boolean;
  hour: number;
}

export interface AdminStatus {
  untisMode: string;
  untisServer: string;
  untisSchool: string;
  cacheMinutes: number;
  users: number;
  usersByRole: Record<string, number>;
  cacheEntries: number;
  lastUntisFetch: string | null;
}

export interface ApiError {
  code: string;
  message: string;
}

// ── Klassenräume (Stufe 2) ──────────────────────────────────

export type ClassRole = 'TEACHER' | 'CLASS_REP' | 'STUDENT';

export interface ClassroomSummary {
  id: number;
  name: string;
  longName: string | null;
  myRole: ClassRole | 'ADMIN';
  memberCount: number;
  teacherCount: number;
  headTeacher: string | null;
  unreadCount: number;
  latest: { id: number; authorName: string; excerpt: string; createdAt: string } | null;
}

export interface ClassroomPerms {
  canPost: boolean;
  canModerate: boolean;
  canManageFolders: boolean;
}

export interface ClassroomDetail {
  id: number;
  name: string;
  longName: string | null;
  school: string;
  myRole: ClassRole | 'ADMIN';
  myRoleLabel: string;
  perms: ClassroomPerms;
  studentCount: number;
  teacherCount: number;
  fileCount: number;
  headTeacher: string | null;
}

export interface Member {
  userId: number;
  displayName: string;
  role: ClassRole;
  roleLabel: string;
  head: boolean;
  registered: boolean;
  me: boolean;
}

export interface Person {
  id: number;
  name: string;
  role: string | null;
}

export interface Attachment {
  id: number;
  name: string;
  contentType: string;
  size: number;
  previewable: boolean;
}

export interface AnnouncementComment {
  id: number;
  author: Person;
  body: string;
  createdAt: string;
  canDelete: boolean;
}

export interface Announcement {
  id: number;
  author: Person;
  body: string;
  pinned: boolean;
  createdAt: string;
  editedAt: string | null;
  unread: boolean;
  attachments: Attachment[];
  comments: AnnouncementComment[];
  canEdit: boolean;
  canDelete: boolean;
  canPin: boolean;
}

export interface AnnouncementPage {
  pinned: Announcement[];
  items: Announcement[];
  nextBefore: number | null;
}

export interface FeedItem {
  id: number;
  classroomId: number;
  classroomName: string;
  author: Person;
  excerpt: string;
  createdAt: string;
  unread: boolean;
  attachmentCount: number;
  commentCount: number;
}

export interface FolderEntry {
  id: number;
  name: string;
  fileCount: number;
  canDelete: boolean;
}

export interface FileEntry {
  id: number;
  name: string;
  contentType: string;
  size: number;
  uploaderName: string;
  createdAt: string;
  previewable: boolean;
  canDelete: boolean;
  announcementId: number | null;
}

export interface FileListing {
  folderId: number | null;
  view: 'folder' | 'attachments';
  path: { id: number | null; name: string }[];
  folders: FolderEntry[];
  files: FileEntry[];
  attachmentCount: number;
  canUpload: boolean;
  canManageFolders: boolean;
  maxBytes: number;
}

// ── Chats (Stufe 3) ─────────────────────────────────────────

export interface UserRef {
  id: number;
  name: string;
  label: string | null;
}

export interface ChatSummary {
  id: number;
  type: 'GROUP' | 'DIRECT';
  title: string;
  subtitle: string;
  classroomId: number | null;
  other: UserRef | null;
  lastMessage: { id: number; senderName: string; mine: boolean; preview: string; createdAt: string } | null;
  unreadCount: number;
  memberCount: number;
  otherOnline: boolean;
}

export interface ChatMessage {
  id: number;
  chatId: number;
  sender: UserRef;
  body: string | null;
  createdAt: string;
  deleted: boolean;
  attachments: Attachment[];
  poll: Poll | null;
}

export interface ReadState {
  userId: number;
  name: string;
  lastReadId: number;
}

export interface MessagePage {
  messages: ChatMessage[];
  hasMore: boolean;
  reads: ReadState[];
  memberCount: number;
}

export interface Contact {
  id: number;
  name: string;
  label: string;
  group: 'TEACHER' | 'STUDENT';
}

export interface ChatSearchHit {
  chatId: number;
  chatTitle: string;
  messageId: number;
  senderName: string;
  excerpt: string;
  createdAt: string;
}

export type ChatEvent =
  | { type: 'hello' }
  | { type: 'message'; chatId: number; message: ChatMessage }
  | { type: 'message-deleted'; chatId: number; messageId: number }
  | { type: 'read'; chatId: number; userId: number; lastReadId: number }
  | { type: 'typing'; chatId: number; userId: number; name: string }
  | { type: 'chat'; chatId: number }
  | { type: 'poll'; chatId: number; messageId: number; poll: Poll };

// ── Kalender (Stufe 4) ──────────────────────────────────────

export type EventKind = 'SCHULARBEIT' | 'TEST' | 'ABGABE' | 'TERMIN';

export interface CalendarEvent {
  key: string;
  id: number | null;
  source: 'SCHOOLHUB' | 'UNTIS' | 'MOODLE';
  scope: 'CLASS' | 'PRIVATE';
  kind: EventKind;
  kindLabel: string;
  title: string;
  subjectCode: string | null;
  subjectName: string | null;
  description: string | null;
  date: string;
  startTime: string | null;
  endTime: string | null;
  classroomId: number | null;
  classroomName: string | null;
  createdBy: string;
  canEdit: boolean;
  reminders: number[];
  customReminders: boolean;
  /** Moodle-Aufgabe ist schon abgegeben. */
  done: boolean;
}

export interface CalendarResponse {
  from: string;
  to: string;
  events: CalendarEvent[];
  untisIncluded: boolean;
}

export interface UpcomingEvent {
  event: CalendarEvent;
  daysUntil: number;
  remindToday: boolean;
}

export interface EventInput {
  scope: 'CLASS' | 'PRIVATE';
  classroomId: number | null;
  kind: EventKind;
  title: string;
  subjectCode: string | null;
  description: string | null;
  date: string;
  startTime: string | null;
  endTime: string | null;
}

export interface CalendarOptions {
  classrooms: { id: number; name: string }[];
  subjects: { value: string; label: string }[];
  kinds: { value: EventKind; label: string }[];
  defaultReminders: number[];
}

// ── Abwesenheiten (Stufe 5) ─────────────────────────────────

export type AbsenceState = 'EXCUSED' | 'HANDED_IN' | 'ONGOING' | 'OPEN' | 'OVERDUE';

export interface Absence {
  id: number;
  startDate: string;
  endDate: string;
  startTime: string | null;
  endTime: string | null;
  fullDays: boolean;
  schoolDays: number;
  reason: string | null;
  text: string | null;
  excused: boolean;
  excuseStatus: string | null;
  returnDate: string;
  deadline: string;
  daysLeft: number;
  state: AbsenceState;
  handedInAt: string | null;
}

export interface AbsenceResponse {
  supported: boolean;
  message: string | null;
  from: string;
  to: string;
  deadlineDays: number;
  absences: Absence[];
  summary: { total: number; open: number; overdue: number; excused: number; handedIn: number; schoolDays: number };
  fetchedAt: string | null;
  stale: boolean;
}

// ── Moodle (Stufe 6) ────────────────────────────────────────

export interface MoodleStatus {
  mode: 'mock' | 'real';
  connected: boolean;
  baseUrl: string | null;
  defaultUrl: string;
  siteName: string | null;
  fullName: string | null;
  connectedAt: string | null;
}

export type AssignmentState = 'OPEN' | 'DRAFT' | 'OVERDUE' | 'SUBMITTED' | 'GRADED' | 'CLOSED' | 'NOT_OPEN';

export interface MoodleAssignment {
  id: number;
  cmid: number;
  courseId: number;
  courseShort: string;
  courseName: string;
  name: string;
  dueDate: string | null;
  cutoffDate: string | null;
  allowFrom: string | null;
  state: AssignmentState;
  daysLeft: number | null;
  status: string;
  fileCount: number;
  modified: string | null;
  grade: string | null;
  canSubmit: boolean;
  late: boolean;
  url: string;
}

export interface MoodleAssignmentList {
  assignments: MoodleAssignment[];
  fetchedAt: string;
  siteName: string | null;
}

export interface MoodleAssignmentDetail {
  assignment: MoodleAssignment;
  introHtml: string;
  files: { name: string; size: number; modified: string | null }[];
  maxFiles: number;
  maxBytes: number;
  fileTypes: string;
  canEdit: boolean;
  canSubmit: boolean;
  requiresStatement: boolean;
  statement: string | null;
}

// ── Noten (Stufe 8) ─────────────────────────────────────────

export type GradeKind = 'SCHULARBEIT' | 'TEST' | 'ABGABE' | 'MITARBEIT' | 'HAUSUEBUNG' | 'SONSTIGES';

export interface GradebookSummary {
  id: number;
  classroomId: number;
  className: string;
  subjectCode: string;
  title: string;
  students: number;
  columns: number;
}

export interface GradeCategory {
  id: number;
  name: string;
  weight: number;
  position: number;
}

export interface GradeColumn {
  id: number;
  categoryId: number;
  name: string;
  kind: GradeKind;
  scale: 'GRADE' | 'POINTS';
  maxPoints: number | null;
  weight: number;
  date: string | null;
  calendarEventId: number | null;
  visibleToStudents: boolean;
  position: number;
  average: number | null;
}

export interface GradeEntry {
  grade: number | null;
  points: number | null;
  absent: boolean;
  comment: string | null;
  effective: number | null;
}

export interface GradeStudentRow {
  id: number;
  name: string;
  entries: Record<string, GradeEntry>;
  categoryAverages: Record<string, number>;
  average: number | null;
  suggestion: number | null;
  finalGrade: number | null;
  finalComment: string | null;
}

export interface Gradebook {
  id: number;
  classroomId: number;
  className: string;
  subjectCode: string;
  title: string;
  gradeKey: string;
  showAverage: boolean;
  categories: GradeCategory[];
  columns: GradeColumn[];
  students: GradeStudentRow[];
}

export interface GradeColumnInput {
  categoryId: number | null;
  name: string;
  kind: GradeKind;
  scale: 'GRADE' | 'POINTS';
  maxPoints: number | null;
  weight: number;
  date: string | null;
  calendarEventId: number | null;
  visibleToStudents: boolean;
}

export interface GradeEntryInput {
  columnId: number;
  studentId: number;
  grade: number | null;
  points: number | null;
  absent: boolean;
  comment: string | null;
}

export interface MyGradebook {
  id: number;
  subjectCode: string;
  title: string;
  teacher: string;
  gradeKey: string;
  categories: GradeCategory[];
  columns: {
    id: number;
    categoryId: number;
    name: string;
    kind: GradeKind;
    scale: 'GRADE' | 'POINTS';
    maxPoints: number | null;
    weight: number;
    date: string | null;
    entry: GradeEntry | null;
  }[];
  average: number | null;
  suggestion: number | null;
  showAverage: boolean;
}

// ── Extras (Stufe 8) ────────────────────────────────────────

export interface AbsenceStats {
  semester: string;
  from: string;
  to: string;
  subjects: { subjectCode: string; subjectName: string; held: number; missed: number; missedExcused: number; percent: number; level: 'GREEN' | 'YELLOW' | 'RED' }[];
  held: number;
  missed: number;
  percent: number;
  level: 'GREEN' | 'YELLOW' | 'RED';
  yellow: number;
  red: number;
  limit: number;
}

export interface HomeworkItem {
  id: number;
  title: string;
  subjectCode: string | null;
  dueDate: string | null;
  notes: string | null;
  done: boolean;
  doneAt: string | null;
  createdAt: string;
}

export interface FreeRooms {
  date: string;
  timegrid: MetaUnit[];
  rooms: { code: string; name: string; known: boolean; intervals: { start: string; end: string }[]; busyUnits: string[]; freeUnits: string[] }[];
  fetchedAt: string;
  stale: boolean;
  zone: string;
  source: 'mock' | 'untis';
}

export interface Poll {
  question: string;
  multiple: boolean;
  anonymous: boolean;
  closed: boolean;
  options: { id: number; text: string; votes: number; voters: string[] }[];
  totalVoters: number;
  myVotes: number[];
  canClose: boolean;
}

// ── Kurse ───────────────────────────────────────────────────

export type CourseItemKind = 'FILE' | 'ASSIGNMENT' | 'TEXT' | 'LINK' | 'ANNOUNCEMENT';
export type CourseAssignmentState = 'OPEN' | 'SUBMITTED' | 'LATE' | 'OVERDUE';

export interface CourseYearTab {
  year: number;
  label: string;
  schoolYear: string;
  current: boolean;
}

export interface CourseSummary {
  id: number;
  name: string;
  description: string | null;
  subjectCode: string | null;
  color: string | null;
  schoolYear: number;
  schoolYearLabel: string;
  teacher: string;
  classroom: string | null;
  openAssignments: number;
  role: 'TEACHER' | 'STUDENT' | 'ADMIN';
  /** SCHOOLHUB = eigener Kurs, MOODLE = live aus Moodle */
  source: 'SCHOOLHUB' | 'MOODLE';
}

export interface CourseList {
  currentYear: number;
  year: number;
  tabs: CourseYearTab[];
  courses: CourseSummary[];
  canCreate: boolean;
  moodle: 'CONNECTED' | 'NOT_CONNECTED' | 'ERROR';
  moodleError: string | null;
}

export interface CourseFileInfo {
  id: number;
  name: string;
  contentType: string;
  size: number;
}

export interface CourseItem {
  completed: boolean;
  id: number;
  sectionId: number;
  kind: CourseItemKind;
  title: string;
  description: string | null;
  url: string | null;
  position: number;
  visible: boolean;
  visibleFrom: string | null;
  released: boolean;
  dueAt: string | null;
  allowedTypes: string[];
  maxMb: number | null;
  file: CourseFileInfo | null;
  state: CourseAssignmentState | null;
  mySubmission: { submittedAt: string; status: 'SUBMITTED' | 'LATE'; files: CourseFileInfo[] } | null;
  submissionCount: number | null;
  createdAt: string;
}

export interface CourseSection {
  id: number;
  title: string;
  position: number;
  visible: boolean;
  items: CourseItem[];
}

export interface CourseDetail {
  id: number;
  name: string;
  description: string | null;
  subjectCode: string | null;
  color: string | null;
  schoolYear: number;
  schoolYearLabel: string;
  teacher: string;
  classroom: string | null;
  classroomId: number | null;
  canEdit: boolean;
  students: number;
  maxUploadMb: number;
  sections: CourseSection[];
}

export interface CourseInput {
  name: string;
  description: string | null;
  subjectCode: string | null;
  color: string | null;
  classroomId: number | null;
  schoolYear?: number | null;
}

export interface CourseItemInput {
  kind?: CourseItemKind;
  title?: string;
  description?: string | null;
  url?: string | null;
  visible?: boolean;
  visibleFrom?: string | null;
  dueAt?: string | null;
  allowedTypes?: string | null;
  maxMb?: number | null;
}

export interface CourseSubmissionOverview {
  itemId: number;
  title: string;
  dueAt: string | null;
  submitted: number;
  total: number;
  rows: { studentId: number; studentName: string; submittedAt: string | null; status: CourseAssignmentState; files: CourseFileInfo[] }[];
}

export interface CourseUpcoming {
  courseId: number;
  courseName: string;
  subjectCode: string | null;
  color: string | null;
  itemId: number;
  title: string;
  dueAt: string;
  state: CourseAssignmentState;
}

export interface CourseRecentFile {
  courseId: number;
  courseName: string;
  subjectCode: string | null;
  color: string | null;
  itemId: number;
  title: string;
  fileName: string;
  contentType: string;
  size: number;
  createdAt: string;
}

export type TimetableElementType = 'klasse' | 'lehrer' | 'raum';

// ── Kurse aus Moodle ────────────────────────────────────────

export interface MoodleModuleFile {
  index: number;
  name: string;
  path: string;
  size: number;
  mimeType: string | null;
  modified: string | null;
}

export interface MoodleModule {
  completionState: number | null;
  cmid: number;
  modName: string;
  name: string;
  descriptionHtml: string | null;
  moodleUrl: string | null;
  externalUrl: string | null;
  files: MoodleModuleFile[];
  assignmentId: number | null;
  assignment: MoodleAssignment | null;
}

export interface MoodleSection {
  id: number;
  number: number;
  name: string;
  summaryHtml: string | null;
  modules: MoodleModule[];
}

export interface MoodleCourse {
  id: number;
  shortName: string;
  fullName: string;
  summaryHtml: string | null;
  teachers: string[];
  schoolYear: number;
  schoolYearLabel: string;
  moodleUrl: string;
  siteName: string;
  sections: MoodleSection[];
  fetchedAt: string;
}

export interface MoodleNavItem {
  cmid: number;
  name: string;
  modName: string;
}

export interface MoodleDiscussion {
  id: number;
  subject: string;
  author: string;
  created: string | null;
  modified: string | null;
  replies: number;
  messageHtml: string | null;
  pinned: boolean;
}

export interface MoodlePost {
  id: number;
  parentId: number;
  subject: string;
  author: string;
  created: string | null;
  messageHtml: string | null;
}

export interface MoodleActivity {
  courseId: number;
  courseName: string;
  schoolYear: number;
  sectionId: number;
  sectionName: string;
  module: MoodleModule;
  previous: MoodleNavItem | null;
  next: MoodleNavItem | null;
  pageHtml: string | null;
  discussions: MoodleDiscussion[] | null;
}
