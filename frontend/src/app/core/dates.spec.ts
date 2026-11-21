import { describe, expect, it } from 'vitest';
import { addDays, isoWeek, mondayOf, relativeMinutes } from './dates';

describe('dates', () => {
  it('findet den Montag einer Woche', () => {
    expect(mondayOf('2026-11-26')).toBe('2026-11-23');
    expect(mondayOf('2026-11-23')).toBe('2026-11-23');
    expect(mondayOf('2026-11-29')).toBe('2026-11-23');
  });

  it('rechnet über Monatsgrenzen', () => {
    expect(addDays('2026-11-30', 1)).toBe('2026-12-01');
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28');
  });

  it('berechnet ISO-Kalenderwochen', () => {
    expect(isoWeek('2026-11-23')).toBe(48);
    expect(isoWeek('2027-01-01')).toBe(53);
  });

  it('formatiert relative Zeiten', () => {
    expect(relativeMinutes(0)).toBe('jetzt');
    expect(relativeMinutes(12)).toBe('in 12 Min.');
    expect(relativeMinutes(65)).toBe('in 1 Std. 5 Min.');
    expect(relativeMinutes(120)).toBe('in 2 Std.');
  });
});
