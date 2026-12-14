import { describe, expect, it } from 'vitest';
import { availability } from './availability';

const room = {
  code: 'A', name: 'A', known: true, busyUnits: [], freeUnits: [],
  intervals: [{ start: '10:00', end: '10:30' }, { start: '08:00', end: '09:45' }],
};

describe('Raumverfügbarkeit', () => {
  it('erkennt die zweite Stunde eines durchgehenden Termins', () => {
    expect(availability(room, { start: 540, end: 570 }).status).toBe('Belegt');
  });
  it('findet die erste ausreichend lange Lücke bei unsortierten Terminen', () => {
    expect(availability(room, { start: 555, end: 585 }).next).toBe(630);
  });
  it('lässt exakt angrenzende Termine zu', () => {
    expect(availability(room, { start: 585, end: 600 }).status).toBe('Frei');
  });
  it('zeigt fehlende Raumpläne als unbekannt', () => {
    expect(availability({ ...room, known: false, intervals: [] }, { start: 540, end: 550 })).toEqual({ status: 'Unbekannt', next: null });
  });
});
