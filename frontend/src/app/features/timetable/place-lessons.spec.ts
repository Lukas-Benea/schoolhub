import { describe, expect, it } from 'vitest';
import { Lesson, MetaUnit } from '../../core/api.types';
import { placeLessons } from './timetable';

const grid: MetaUnit[] = ['1', '2', '3', '4'].map((name, i) => ({
  name,
  start: `0${8 + i}:00:00`,
  end: `0${8 + i}:50:00`,
}));

function lesson(unit: string, subject: string, status: Lesson['status'] = 'NORMAL'): Lesson {
  return {
    key: `2026-11-23_${unit}_${subject}`,
    untisId: Number(unit),
    date: '2026-11-23',
    start: '08:00:00',
    end: '08:50:00',
    unit,
    subject: { code: subject, name: subject },
    teachers: [{ code: 'HUB', name: 'Huber', originalCode: null }],
    rooms: [{ code: 'E58', name: 'E58', originalCode: null }],
    klassen: ['4BHITM'],
    status,
    statusLabel: status,
    lessonText: null,
    substText: null,
    info: null,
    color: '#000000',
    note: null,
    eventTitle: null,
    eventKind: null,
  };
}

describe('placeLessons', () => {
  it('fasst gleiche Folgestunden zu einer Doppelstunde zusammen', () => {
    const placed = placeLessons([lesson('1', 'POS'), lesson('2', 'POS'), lesson('3', 'D')], grid);
    expect(placed).toHaveLength(2);
    expect(placed[0]).toMatchObject({ row: 0, span: 2 });
    expect(placed[1]).toMatchObject({ row: 2, span: 1 });
  });

  it('trennt Stunden mit unterschiedlichem Status', () => {
    const placed = placeLessons([lesson('1', 'POS'), lesson('2', 'POS', 'CANCELLED')], grid);
    expect(placed).toHaveLength(2);
  });

  it('verbindet keine Stunden mit Lücke dazwischen', () => {
    const placed = placeLessons([lesson('1', 'POS'), lesson('3', 'POS')], grid);
    expect(placed.map((p) => p.span)).toEqual([1, 1]);
  });
});
