import { describe, expect, it } from 'vitest';
import { reminderText, untilText } from './event-kinds';

describe('Erinnerungstexte', () => {
  it('beschreibt Erinnerungen lesbar', () => {
    expect(reminderText([7, 3, 1])).toBe('1 Woche, 3 Tage, 1 Tag vorher');
    expect(reminderText([1, 0])).toBe('1 Tag vorher und am Tag');
    expect(reminderText([0])).toBe('Am Tag selbst');
    expect(reminderText([])).toBe('Keine Erinnerung');
  });

  it('beschreibt Abstände', () => {
    expect(untilText(0)).toBe('Heute');
    expect(untilText(1)).toBe('Morgen');
    expect(untilText(4)).toBe('In 4 Tagen');
    expect(untilText(7)).toBe('In einer Woche');
    expect(untilText(21)).toBe('In 3 Wochen');
  });
});
