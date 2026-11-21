import { HttpErrorResponse } from '@angular/common/http';
import { ApiError } from './api.types';

/** Holt die deutsche Fehlermeldung aus einer Backend-Antwort. */
export function errorMessage(err: unknown, fallback = 'Etwas ist schiefgelaufen. Bitte versuch es noch einmal.'): string {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) return 'Der Server ist nicht erreichbar. Läuft das Backend?';
    if (err.status === 502 || err.status === 504) return 'Der Server startet gerade oder ist nicht erreichbar. Versuch es in ein paar Sekunden noch einmal.';
    const body = err.error as Partial<ApiError> | null;
    if (body && typeof body.message === 'string') return body.message;
  }
  return fallback;
}

export function errorCode(err: unknown): string | null {
  if (err instanceof HttpErrorResponse) {
    const body = err.error as Partial<ApiError> | null;
    return body?.code ?? null;
  }
  return null;
}
