import { Routes } from '@angular/router';
import { adminGuard, authGuard, guestGuard } from './core/auth.guard';

export const routes: Routes = [
  {
    path: 'login',
    canActivate: [guestGuard],
    title: 'Anmelden – SchoolHub',
    loadComponent: () => import('./features/login/login').then((m) => m.LoginPage),
  },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./layout/shell').then((m) => m.Shell),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'heute' },
      {
        path: 'heute',
        title: 'Heute – SchoolHub',
        loadComponent: () => import('./features/today/today').then((m) => m.TodayPage),
      },
      {
        path: 'stundenplan',
        title: 'Stundenplan – SchoolHub',
        loadComponent: () => import('./features/timetable/timetable').then((m) => m.TimetablePage),
      },
      {
        path: 'kalender',
        title: 'Kalender – SchoolHub',
        loadComponent: () => import('./features/calendar/calendar').then((m) => m.CalendarPage),
      },
      {
        path: 'abgaben',
        title: 'Abgaben – SchoolHub',
        loadComponent: () => import('./features/moodle/assignments').then((m) => m.AssignmentsPage),
      },
      {
        path: 'abwesenheiten',
        title: 'Abwesenheiten – SchoolHub',
        loadComponent: () => import('./features/absences/absences').then((m) => m.AbsencesPage),
      },
      {
        path: 'noten',
        title: 'Noten – SchoolHub',
        loadComponent: () => import('./features/grades/grades').then((m) => m.GradesPage),
      },
      {
        path: 'noten/:id',
        title: 'Notenbuch – SchoolHub',
        loadComponent: () => import('./features/grades/gradebook').then((m) => m.GradebookPage),
      },
      {
        path: 'hausuebungen',
        title: 'Hausübungen – SchoolHub',
        loadComponent: () => import('./features/homework/homework').then((m) => m.HomeworkPage),
      },
      {
        path: 'raeume',
        title: 'Freie Räume – SchoolHub',
        loadComponent: () => import('./features/rooms/rooms').then((m) => m.RoomsPage),
      },
      {
        path: 'mehr',
        title: 'Mehr – SchoolHub',
        loadComponent: () => import('./features/more/more').then((m) => m.MorePage),
      },
      {
        path: 'klassen',
        title: 'Klassen – SchoolHub',
        loadComponent: () => import('./features/classrooms/classrooms').then((m) => m.ClassroomsPage),
      },
      {
        path: 'klassen/:id',
        title: 'Klassenraum – SchoolHub',
        loadComponent: () => import('./features/classrooms/classroom').then((m) => m.ClassroomPage),
      },
      {
        path: 'kurse',
        title: 'Kurse – SchoolHub',
        loadComponent: () => import('./features/courses/courses').then((m) => m.CoursesPage),
      },
      {
        path: 'kurse/moodle/:id/inhalt/:cmid',
        title: 'Inhalt – SchoolHub',
        loadComponent: () => import('./features/courses/moodle-activity').then((m) => m.MoodleActivityPage),
      },
      {
        path: 'kurse/moodle/:id',
        title: 'Moodle-Kurs – SchoolHub',
        loadComponent: () => import('./features/courses/moodle-course').then((m) => m.MoodleCoursePage),
      },
      {
        path: 'kurse/:id',
        title: 'Kurs – SchoolHub',
        loadComponent: () => import('./features/courses/course').then((m) => m.CoursePage),
      },
      {
        path: 'chats',
        title: 'Chats – SchoolHub',
        loadComponent: () => import('./features/chats/chats').then((m) => m.ChatsPage),
      },
      {
        path: 'chats/:id',
        title: 'Chat – SchoolHub',
        loadComponent: () => import('./features/chats/chats').then((m) => m.ChatsPage),
      },
      {
        path: 'einstellungen',
        title: 'Einstellungen – SchoolHub',
        loadComponent: () => import('./features/settings/settings').then((m) => m.SettingsPage),
      },
      {
        path: 'admin',
        title: 'System – SchoolHub',
        canActivate: [adminGuard],
        loadComponent: () => import('./features/admin/admin').then((m) => m.AdminPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
