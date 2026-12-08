import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildPokerPrompt,
  computePokerMetrics,
  GAME_FORMATS,
  MOVE_SCHEMA,
  normalizeGameFormat,
  normalizePlayStyle,
  OPENAI_SCHEMA,
  PLAY_STYLES,
} from '../src/poker.js';
import { parseAdvice } from '../src/parser.js';

test('normalizeGameFormat y normalizePlayStyle manejan valores válidos e inválidos', () => {
  for (const format of GAME_FORMATS) {
    assert.equal(normalizeGameFormat(format), format);
  }
  for (const style of PLAY_STYLES) {
    assert.equal(normalizePlayStyle(style), style);
  }
  assert.equal(normalizeGameFormat('desconocido'), 'auto');
  assert.equal(normalizePlayStyle('invalido'), 'gto');
});

test('buildPokerPrompt diferencia Cash vs Torneo y estilos GTO + fundamentos', () => {
  const cashPrompt = buildPokerPrompt('cash_6max', 'gto');
  assert.match(cashPrompt, /Cash 6-max/);
  assert.match(cashPrompt, /Sin ICM; ajusta por rake/);
  assert.match(cashPrompt, /GTO Equilibrado/);
  assert.match(cashPrompt, /Push\/Fold/);
  assert.match(cashPrompt, /SPR, Pot Odds vs Equity, MDF y blockers/);

  const icmPrompt = buildPokerPrompt('mtt_icm', 'exploit');
  assert.match(icmPrompt, /Torneo con presión ICM/);
  assert.match(icmPrompt, /GTO \+ Explotativo/);

  const pkoPrompt = buildPokerPrompt('mtt_pko', 'gto');
  assert.match(pkoPrompt, /Torneo PKO \/ Bounty/);

  const autoPrompt = buildPokerPrompt('auto', 'gto');
  assert.match(autoPrompt, /Detecta visualmente si es Cash/);
});

test('OPENAI_SCHEMA incluye todas las propiedades requeridas y additionalProperties=false', () => {
  assert.equal(OPENAI_SCHEMA.additionalProperties, false);
  const propKeys = Object.keys(MOVE_SCHEMA.properties).sort();
  const reqKeys = [...OPENAI_SCHEMA.required].sort();
  assert.deepEqual(reqKeys, propKeys);
});

test('computePokerMetrics calcula pot odds, SPR y régimen de stack exactos', () => {
  const shortSpot = computePokerMetrics({ potBB: 6, toCallBB: 2, stackBB: 12 });
  assert.equal(shortSpot.stackRegime, 'Push/Fold (<=15bb)');
  assert.equal(shortSpot.potOddsPct, 25);
  assert.equal(shortSpot.potOddsRatio, '3.0:1');
  assert.equal(shortSpot.spr, 2);

  const deepSpot = computePokerMetrics({ potBB: 5, toCallBB: 0, stackBB: 100 });
  assert.equal(deepSpot.stackRegime, 'Deep (80bb+)');
  assert.equal(deepSpot.potOddsPct, null);
  assert.equal(deepSpot.spr, 20);

  const empty = computePokerMetrics({ potBB: 0, toCallBB: 0, stackBB: 0 });
  assert.deepEqual(empty, {
    stackRegime: null,
    potOddsPct: null,
    potOddsRatio: null,
    spr: null,
  });
});

test('parseAdvice extrae JSON estructurado, limpia formato y detecta no-mesa', () => {
  const notTable = parseAdvice('{"isPoker":false,"isHeroTurn":false,"format":"","cards":"","spot":"","gtoMode":"","potBB":0,"toCallBB":0,"stackBB":0,"action":"Fold","reason":""}');
  assert.deepEqual(notTable, { notTable: true });

  const fenced = parseAdvice('```json\n{"isPoker":true,"isHeroTurn":true,"format":"Torneo ICM","cards":"AsKd | Qs7c2h","spot":"BTN 18bb HU Flop","gtoMode":"GTO Postflop IP","potBB":5,"toCallBB":2.5,"stackBB":18,"action":"**Subir** a 7bb","reason":"Ventaja de rango y blockers en board seco."}\n```');
  assert.equal(fenced.move, 'Subir a 7bb');
  assert.equal(fenced.isHeroTurn, true);
  assert.equal(fenced.format, 'Torneo ICM');
  assert.equal(fenced.cards, 'AsKd | Qs7c2h');
  assert.equal(fenced.gtoMode, 'GTO Postflop IP');
  assert.equal(fenced.metrics.potOddsPct, 33.3);
  assert.equal(fenced.metrics.spr, 3.6);

  assert.equal(parseAdvice('texto sin json'), null);
  assert.equal(parseAdvice('{"isPoker":true,"action":""}'), null);
});
