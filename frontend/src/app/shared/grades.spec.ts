import { describe, expect, it } from 'vitest';
import { average, parseGrade, requiredGrade, suggestion } from './grades';

const CATS = [{ id: 1, weight: 50 }, { id: 2, weight: 30 }, { id: 3, weight: 20 }];

describe('Notenberechnung', () => {
  it('rechnet wie das Backend', () => {
    expect(average(CATS, [
      { categoryId: 1, grade: 3, weight: 1 }, { categoryId: 2, grade: 2, weight: 1 },
      { categoryId: 2, grade: 1, weight: 1 }, { categoryId: 3, grade: 2, weight: 1 },
    ])).toBe(2.35);
    expect(average(CATS, [])).toBeNull();
  });

  it('rundet zugunsten', () => {
    expect(suggestion(2.5)).toBe(2);
    expect(suggestion(2.51)).toBe(3);
  });

  it('berechnet die nötige Note', () => {
    const now = [{ categoryId: 2, grade: 2, weight: 1 }, { categoryId: 3, grade: 2, weight: 1 }];
    expect(requiredGrade(CATS, now, 1, 1, 2)).toBe(3);
    expect(requiredGrade(CATS, now, 1, 1, 1)).toBe(1);
    expect(requiredGrade([{ id: 1, weight: 50 }, { id: 2, weight: 50 }], [{ categoryId: 2, grade: 5, weight: 1 }], 1, 1, 1)).toBeNull();
  });

  it('liest Eingaben', () => {
    expect(parseGrade('2,5')).toBe(2.5);
    expect(parseGrade(' ')).toBeNull();
    expect(parseGrade('6')).toBeNaN();
    expect(parseGrade('abc')).toBeNaN();
  });
});
