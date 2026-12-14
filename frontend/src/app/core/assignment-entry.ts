import { AssignmentState, CourseUpcoming, MoodleAssignment } from './api.types';

export type LocalAssignment = Omit<CourseUpcoming, 'dueAt'> & { dueAt: string | null };
export interface AssignmentEntry {
  key: string;
  courseKey: string;
  id: number;
  courseId: number;
  source: 'SchoolHub' | 'Moodle';
  courseName: string;
  code: string;
  title: string;
  due: string | null;
  state: AssignmentState | 'LATE';
  label: string;
}

const labels: Record<AssignmentEntry['state'], string> = {
  OPEN: 'Offen', OVERDUE: 'Überfällig', DRAFT: 'Entwurf', NOT_OPEN: 'Noch gesperrt', CLOSED: 'Ohne Abgabe geschlossen',
  SUBMITTED: 'Abgegeben', GRADED: 'Bewertet', LATE: 'Verspätet abgegeben',
};

export function isSubmitted(entry: AssignmentEntry): boolean {
  return ['SUBMITTED', 'LATE', 'GRADED'].includes(entry.state);
}

export function assignmentEntries(local: LocalAssignment[], moodle: MoodleAssignment[]): AssignmentEntry[] {
  const rows: AssignmentEntry[] = [
    ...local.map(a => ({
      key: 's-' + a.itemId, courseKey: 's-' + a.courseId, id: a.itemId, courseId: a.courseId, source: 'SchoolHub' as const,
      courseName: a.courseName, code: a.subjectCode || a.courseName.slice(0, 3), title: a.title, due: a.dueAt,
      state: a.state, label: labels[a.state],
    })),
    ...moodle.map(a => ({
      key: 'm-' + a.id, courseKey: 'm-' + a.courseId, id: a.id, courseId: a.courseId, source: 'Moodle' as const,
      courseName: a.courseName, code: a.courseShort, title: a.name, due: a.dueDate, state: a.state,
      label: a.state === 'GRADED' && a.grade ? 'Bewertet · ' + a.grade : labels[a.state],
    })),
  ];
  const unique = new Map(rows.map(row => [row.key, row]));
  return [...unique.values()].sort((a, b) =>
    (a.due ? Date.parse(a.due) : Infinity) - (b.due ? Date.parse(b.due) : Infinity) || a.title.localeCompare(b.title, 'de'));
}
