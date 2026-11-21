/** Hilfen rund um Dateien im Browser. */

export function downloadFile(blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Passendes Icon für einen Dateityp. */
export function fileIcon(contentType: string): string {
  if (contentType.startsWith('image/')) return 'image';
  if (contentType === 'application/pdf' || contentType.startsWith('text/')) return 'file-text';
  if (contentType === 'application/zip') return 'archive';
  return 'file';
}

/** Teilt Text in Stücke mit erkannten Links – zum sicheren Rendern ohne innerHTML. */
export interface TextPart {
  text: string;
  href?: string;
}

const URL_RE = /(https?:\/\/[^\s<>"]+[^\s<>".,;:!?)\]])/g;

export function linkify(text: string): TextPart[] {
  const parts: TextPart[] = [];
  let last = 0;
  for (const m of text.matchAll(URL_RE)) {
    const i = m.index ?? 0;
    if (i > last) parts.push({ text: text.slice(last, i) });
    parts.push({ text: m[0], href: m[0] });
    last = i + m[0].length;
  }
  if (last < text.length) parts.push({ text: text.slice(last) });
  return parts;
}

/** Initialen für Avatare. */
export function initials(name: string): string {
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toUpperCase()).join('') || '?';
}

/** Stabile Avatarfarbe pro Person. */
const AVATAR = ['#4F7CFF', '#30A46C', '#E5484D', '#8E4EC6', '#F76B15', '#12A594', '#D6409F', '#0090FF', '#978365'];
export function avatarColor(seed: number | string): string {
  const s = String(seed);
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0;
  return AVATAR[Math.abs(h) % AVATAR.length];
}
