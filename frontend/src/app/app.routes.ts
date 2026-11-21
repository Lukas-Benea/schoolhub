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
