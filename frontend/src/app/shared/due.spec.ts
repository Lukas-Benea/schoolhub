import { describe, expect, it } from 'vitest';
import { checkUpload, dueRelative } from './due';

describe('dueRelative', () => {
  const now = new Date(2026, 10, 23, 10, 0);
  it('zählt Kalendertage', () => {
    expect(dueRelative(new Date(2026, 10, 24, 8, 0).toISOString(), now)).toBe('morgen');
    expect(dueRelative(new Date(2026, 10, 26, 23, 59).toISOString(), now)).toBe('in 3 Tagen');
    expect(dueRelative(new Date(2026, 10, 23, 10, 30).toISOString(), now)).toBe('in 30 Min.');
  });
  it('erkennt überfällig', () => {
    expect(dueRelative(new Date(2026, 10, 22, 23, 59).toISOString(), now)).toBe('seit gestern überfällig');
    expect(dueRelative(new Date(2026, 10, 20, 23, 59).toISOString(), now)).toBe('seit 3 Tagen überfällig');
  });
});

describe('checkUpload', () => {
  const file = (name: string, size = 10) => new File([new Uint8Array(size)], name);
  it('prüft Typ, Größe und Anzahl', () => {
    expect(checkUpload([], [], 10)).toContain('mindestens');
    expect(checkUpload([file('a.txt')], ['zip'], 10)).toContain('falschen Dateityp');
    expect(checkUpload([file('A.ZIP')], ['zip'], 10)).toBeNull();
    expect(checkUpload([file('a.zip', 2 * 1024 * 1024)], ['zip'], 1)).toContain('größer als 1 MB');
    expect(checkUpload(Array.from({ length: 11 }, (_, i) => file(i + '.zip')), [], 10)).toContain('Höchstens');
  });
});
