import { computePokerMetrics } from './poker.js';

export function cleanField(value, maxWords) {
  const text = String(value || '')
    .replace(/[→\r\n]+/g, ' ')
    .replace(/[*`#"]/g, '')
    .replace(/\s+/g, ' ')
    .trim();
  if (!text) return '';
  return text.split(' ').slice(0, maxWords).join(' ');
}

export function validMove(move) {
  return Boolean(move)
    && move.split(/\s+/).length <= 12
    && !/[*`#\r\n]/.test(move);
}

export function parseAdvice(raw) {
  const text = String(raw || '')
    .replace(/^```(?:json)?/i, '')
    .replace(/```$/i, '')
    .trim();

  let data = null;
  try {
    data = JSON.parse(text);
  } catch {
    const start = text.indexOf('{');
    const end = text.lastIndexOf('}');
    if (start >= 0 && end > start) {
      try {
        data = JSON.parse(text.slice(start, end + 1));
      } catch {
        return null;
      }
    }
  }
  if (!data || typeof data !== 'object') return null;
  if (data.isPoker === false) return { notTable: true };

  const action = cleanField(data.action, 8);
  if (!validMove(action)) return null;

  const potBB = Number(data.potBB);
  const toCallBB = Number(data.toCallBB);
  const stackBB = Number(data.stackBB);
  const metrics = computePokerMetrics({ potBB, toCallBB, stackBB });

  return {
    move: action,
    isHeroTurn: data.isHeroTurn !== false,
    format: cleanField(data.format, 5),
    cards: cleanField(data.cards, 6),
    spot: cleanField(data.spot, 7),
    gtoMode: cleanField(data.gtoMode, 6),
    reason: cleanField(data.reason, 16),
    metrics,
  };
}
