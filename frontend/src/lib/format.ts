export function formatBudget(budget: number): string {
  if (budget >= 100_000_000) return `${(budget / 100_000_000).toFixed(1)}억`;
  if (budget >= 10_000) return `${(budget / 10_000).toFixed(0)}만`;
  return `${budget.toLocaleString()}원`;
}

export function formatDate(iso: string): string {
  return iso.slice(0, 10);
}

export function formatDateTime(iso: string): string {
  return iso.slice(0, 16).replace('T', ' ');
}

/**
 * 서버의 Instant(UTC, 예: 2026-12-19T06:05:30Z)를 지정한 시간대의 "2026-12-19 15:05"로 바꾼다.
 * formatDateTime은 시간대 없는 LocalDateTime 문자열을 잘라 쓰므로 Instant에는 쓰지 않는다.
 * timeZone을 생략하면 브라우저 시간대를 쓴다.
 */
export function formatInstant(iso: string, timeZone?: string): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date(iso));
  const get = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? '';
  return `${get('year')}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}`;
}
