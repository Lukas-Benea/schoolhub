import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminStatus, AuthConfig, LoginResponse, LoginType, RefreshResponse, SearchHit, Settings,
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
}
