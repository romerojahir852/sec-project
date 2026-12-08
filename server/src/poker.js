export const GAME_FORMATS = ['auto', 'cash_6max', 'cash_fr', 'mtt_cev', 'mtt_icm', 'mtt_pko'];
export const PLAY_STYLES = ['gto', 'exploit'];

const FORMAT_RULES = {
  auto: 'Detecta visualmente si es Cash ($, €, sin nivel ni jugadores restantes) o Torneo (Nivel, Ante, Restantes, Bounty/KO, Mesa Final) y aplica sus reglas.',
  cash_6max: 'Modalidad fija: Cash 6-max. Sin ICM; ajusta por rake (menos cold-calls marginales OOP, 3-bet por valor/blockers) y valora implied odds en stacks profundos (80bb+).',
  cash_fr: 'Modalidad fija: Cash 9-max (Full Ring). Sin ICM; rangos más cerrados en posiciones tempranas (UTG/MP), respeta opens tempranos y ajusta por rake.',
  mtt_cev: 'Modalidad fija: Torneo Chip EV (fase temprana/media). Considera antes en el bote (opens 2-2.3bb, defensa amplia en BB) y tabla Push/Fold Nash con stack efectivo <= 15-20bb.',
  mtt_icm: 'Modalidad fija: Torneo con presión ICM (burbuja, saltos de premios o mesa final). Prioriza supervivencia: evita flips marginales con stack medio/corto y presiona stacks medios si cubres.',
  mtt_pko: 'Modalidad fija: Torneo PKO / Bounty. Si cubres al rival con recompensa visible, suma el valor del bounty al bote efectivo para reducir la equity requerida de call/all-in.',
};

const STYLE_RULES = {
  gto: 'Enfoque GTO Equilibrado: prioriza rangos balanceados, protección de check/call, tamaños óptimos por ventaja de rango/nuts y blockers.',
  exploit: 'Enfoque GTO + Explotativo: parte de GTO pero explota pistas visibles (aislar limpers, apostar por valor contra botes pasivos/multiway, over-foldear ante líneas muy fuertes).',
};

export const MOVE_SCHEMA = {
  type: 'object',
  properties: {
    isPoker: {
      type: 'boolean',
      description: 'true solo si la imagen muestra una mesa de póker.',
    },
    isHeroTurn: {
      type: 'boolean',
      description: 'true si los botones de acción del héroe están activos o visibles.',
    },
    format: {
      type: 'string',
      description: 'Modalidad detectada: ej. Cash 6-max, Cash 9-max, Torneo cEV, Torneo ICM, Torneo PKO. Máx 4 palabras.',
    },
    cards: {
      type: 'string',
      description: 'Cartas leídas (mano | board), ej. AsKh | Td7s2c o AsKh | Preflop. Máx 5 palabras.',
    },
    spot: {
      type: 'string',
      description: 'Posición, stack efectivo y jugadores, ej. BTN 24bb HU Flop. Máx 6 palabras.',
    },
    gtoMode: {
      type: 'string',
      description: 'Sub-tipo GTO aplicado, ej. GTO Push/Fold, GTO Postflop IP, GTO Multiway. Máx 5 palabras.',
    },
    potBB: {
      type: 'number',
      description: 'Tamaño del bote actual en BB (0 si no se distingue).',
    },
    toCallBB: {
      type: 'number',
      description: 'Cantidad a pagar para call en BB (0 si es check o no aplica).',
    },
    stackBB: {
      type: 'number',
      description: 'Stack efectivo en BB (0 si no se distingue).',
    },
    action: {
      type: 'string',
      description: 'Jugada concreta en español: Fold, Check, Call Xbb, Apostar X% (Ybb), Subir a Xbb o All-in. Máx 7 palabras.',
    },
    reason: {
      type: 'string',
      description: 'Fundamento clave (pot odds, SPR, rango, textura, ICM, blockers). Máx 14 palabras.',
    },
  },
  required: [
    'isPoker',
    'isHeroTurn',
    'format',
    'cards',
    'spot',
    'gtoMode',
    'potBB',
    'toCallBB',
    'stackBB',
    'action',
    'reason',
  ],
};

export const OPENAI_SCHEMA = { ...MOVE_SCHEMA, additionalProperties: false };

export function normalizeGameFormat(value) {
  return GAME_FORMATS.includes(value) ? value : 'auto';
}

export function normalizePlayStyle(value) {
  return PLAY_STYLES.includes(value) ? value : 'gto';
}

export function buildPokerPrompt(gameFormat = 'auto', playStyle = 'gto', customPrompt = '') {
  const formatKey = normalizeGameFormat(gameFormat);
  const styleKey = normalizePlayStyle(playStyle);
  const base = (customPrompt || '').trim();
  const header = base || `Eres un experto en póker GTO (Texas Hold'em y variantes). Analiza la captura de la mesa con máxima precisión y brevedad.`;

  return `${header}

CONTEXTO ELEGIDO:
- ${FORMAT_RULES[formatKey]}
- ${STYLE_RULES[styleKey]}

REGLAS DE LECTURA Y FUNDAMENTOS GTO:
1. Lee con rigor tus cartas y palos, board, posición (UTG/MP/CO/BTN/SB/BB), stack efectivo en BB, bote en BB, cantidad a igualar, nº de jugadores en el bote y si es tu turno. No inventes cartas ilegibles.
2. Adapta el sub-tipo de GTO a lo que ves en la mesa:
   - Stack efectivo <= 15bb: GTO Push/Fold (Nash).
   - Stack efectivo 15-35bb: GTO Short/Mid (SPR bajo, opens 2-2.2bb, 3-bet shove).
   - Stack efectivo > 35bb: GTO Deep/Estándar (3-bet/4-bet polarizado, implied odds).
   - Bote Multiway (3+ activos): reduce drásticamente c-bets de farol y prioriza valor fuerte, proyectos nuts y protección.
3. Fundamentos obligatorios antes de decidir:
   - Preflop: posición, acción previa (RFI, vs Open, 3-Bet, Squeeze, Iso-raise) y rol IP/OOP.
   - Postflop: ventaja de rango y de nuts, textura del board (seco vs coordinado/monocolor), SPR, Pot Odds vs Equity, MDF y blockers.
4. Si la imagen NO es una mesa de póker en curso, devuelve isPoker: false.
5. Si es una mesa pero el héroe no tiene cartas visibles activas, usa action: "Sin mano activa".
6. Responde SOLO con el JSON del esquema, directo y conciso en español.`;
}

export function computePokerMetrics({ potBB, toCallBB, stackBB }) {
  const pot = Number.isFinite(potBB) && potBB > 0 ? Number(potBB) : 0;
  const toCall = Number.isFinite(toCallBB) && toCallBB > 0 ? Number(toCallBB) : 0;
  const stack = Number.isFinite(stackBB) && stackBB > 0 ? Number(stackBB) : 0;

  let stackRegime = null;
  if (stack > 0) {
    if (stack <= 15) stackRegime = 'Push/Fold (<=15bb)';
    else if (stack <= 35) stackRegime = 'Short/Mid (15-35bb)';
    else if (stack <= 80) stackRegime = 'Estándar (35-80bb)';
    else stackRegime = 'Deep (80bb+)';
  }

  let potOddsPct = null;
  let potOddsRatio = null;
  if (pot > 0 && toCall > 0) {
    potOddsPct = Math.round((toCall / (pot + toCall)) * 1000) / 10;
    potOddsRatio = `${(pot / toCall).toFixed(1)}:1`;
  }

  let spr = null;
  if (pot > 0 && stack > 0) {
    spr = Math.round((stack / pot) * 10) / 10;
  }

  return { stackRegime, potOddsPct, potOddsRatio, spr };
}
