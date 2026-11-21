import { describe, expect, it } from 'vitest';
import { fileSize, relativeTime } from '../core/dates';
import { fileIcon, initials, linkify } from './files';

describe('linkify', () => {
  it('erkennt Links und lässt Satzzeichen am Ende weg', () => {
    expect(linkify('Infos: https://example.com/projekt. Danke')).toEqual([
      { text: 'Infos: ' },
      { text: 'https://example.com/projekt', href: 'https://example.com/projekt' },
      { text: '. Danke' },
    ]);
  });

  it('macht aus javascript:-Text keinen Link', () => {
    expect(linkify('javascript:alert(1)').every((p) => !p.href)).toBe(true);
  });
});

describe('Datei-Hilfen', () => {
  it('formatiert Größen', () => {
    expect(fileSize(500)).toBe('500 B');
    expect(fileSize(2048)).toBe('2 KB');
    expect(fileSize(1.5 * 1024 * 1024)).toBe('1,5 MB');
  });

  it('wählt Icons nach Typ', () => {
    expect(fileIcon('image/png')).toBe('image');
    expect(fileIcon('application/pdf')).toBe('file-text');
    expect(fileIcon('application/zip')).toBe('archive');
  });

  it('bildet Initialen', () => {
    expect(initials('Mia Gruber')).toBe('MG');
    expect(initials('')).toBe('?');
  });
});

describe('relativeTime', () => {
  const now = new Date(2026, 10, 24, 12, 0);
  it('beschreibt vergangene Zeitpunkte', () => {
    expect(relativeTime(new Date(2026, 10, 24, 11, 59, 40).toISOString(), now)).toBe('gerade eben');
    expect(relativeTime(new Date(2026, 10, 24, 11, 30).toISOString(), now)).toBe('vor 30 Min.');
    expect(relativeTime(new Date(2026, 10, 24, 8, 0).toISOString(), now)).toBe('vor 4 Std.');
    expect(relativeTime(new Date(2026, 10, 23, 20, 0).toISOString(), now)).toBe('gestern');
    expect(relativeTime(new Date(2026, 10, 20, 9, 0).toISOString(), now)).toBe('vor 4 Tagen');
  });
});
