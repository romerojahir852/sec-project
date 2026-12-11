import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createApp } from '../src/index.js';

const SAMPLE_IMAGE = 'A'.repeat(200);

function sseStream(events) {
  const encoder = new TextEncoder();
  return new ReadableStream({
    start(controller) {
      for (const evt of events) {
        controller.enqueue(encoder.encode(`data: ${JSON.stringify(evt)}\n\n`));
      }
      controller.enqueue(encoder.encode('data: [DONE]\n\n'));
      controller.close();
    },
  });
}

async function withServer(overrides, run) {
  const app = createApp({
    geminiApiKey: 'test-gemini',
    openaiApiKey: 'test-openai',
    appToken: 'secret-token',
    ...overrides,
  });
  const server = http.createServer(app);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    return await run(baseUrl);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

test('GET /health reporta estado, modelos, respaldo automático, formatos y estilos GTO', async () => {
  await withServer({}, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/health`);
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.ok, true);
    assert.equal(body.gemini, true);
    assert.equal(body.openai, true);
    assert.equal(body.geminiFallbackModel, 'gemini-4-neon');
    assert.equal(body.autoFallback, true);
    assert.ok(body.formats.includes('cash_6max'));
    assert.ok(body.formats.includes('mtt_icm'));
    assert.ok(body.styles.includes('exploit'));
  });
});

test('POST /v1/advice valida token, parámetros y formato', async () => {
  await withServer({}, async (baseUrl) => {
    const unauth = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ provider: 'gemini', reasoning: 'low', image: SAMPLE_IMAGE }),
    });
    assert.equal(unauth.status, 401);

    const badFormat = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({
        provider: 'gemini',
        reasoning: 'low',
        gameFormat: 'bingo',
        image: SAMPLE_IMAGE,
      }),
    });
    assert.equal(badFormat.status, 400);
    assert.equal((await badFormat.json()).error, 'invalid_game_format');
  });
});

test('POST /v1/advice procesa Torneo ICM vía Gemini SSE con métricas calculadas', async () => {
  let capturedUrl = '';
  let capturedBody = null;
  const mockJson = JSON.stringify({
    isPoker: true,
    isHeroTurn: true,
    format: 'Torneo ICM',
    cards: 'AhQs | Preflop',
    spot: 'CO 14bb vs BTN Push',
    gtoMode: 'GTO ICM Push/Fold',
    potBB: 2.5,
    toCallBB: 13,
    stackBB: 14,
    action: 'Fold',
    reason: 'Presión ICM en burbuja: evita flip con stack medio.',
  });

  await withServer({
    fetchImpl: async (url, options) => {
      capturedUrl = url;
      capturedBody = JSON.parse(options.body);
      return new Response(sseStream([
        { event_type: 'content.delta', delta: { type: 'text', text: mockJson.slice(0, 60) } },
        { event_type: 'content.delta', delta: { type: 'text', text: mockJson.slice(60) } },
        { event_type: 'interaction.completed' },
      ]), { status: 200 });
    },
  }, async (baseUrl) => {
    const started = Date.now();
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({
        provider: 'gemini',
        reasoning: 'low',
        gameFormat: 'mtt_icm',
        playStyle: 'gto',
        image: SAMPLE_IMAGE,
      }),
    });
    const elapsed = Date.now() - started;
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.move, 'Fold');
    assert.equal(body.format, 'Torneo ICM');
    assert.equal(body.gtoMode, 'GTO ICM Push/Fold');
    assert.equal(body.metrics.stackRegime, 'Push/Fold (<=15bb)');
    assert.equal(body.metrics.potOddsPct, 83.9);
    assert.match(capturedUrl, /v1beta\/interactions/);
    assert.match(capturedBody.system_instruction, /Torneo con presión ICM/);
    assert.equal(capturedBody.generation_config.thinking_level, 'low');
    assert.ok(elapsed < 1000, `overhead inesperado: ${elapsed}ms`);
  });
});

test('POST /v1/advice hace failover automático de gemini-4-hydrogen (503) a gemini-4-neon', async () => {
  const triedModels = [];
  const okJson = JSON.stringify({
    isPoker: true,
    isHeroTurn: true,
    format: 'Cash 6-max',
    cards: 'AsKd | Preflop',
    spot: 'BTN 100bb vs CO Open',
    gtoMode: 'GTO 3-Bet IP',
    potBB: 3.5,
    toCallBB: 2.5,
    stackBB: 100,
    action: 'Subir a 7.5bb',
    reason: '3-bet por valor y blockers en posición.',
  });

  await withServer({
    fetchImpl: async (_url, options) => {
      const parsed = JSON.parse(options.body);
      triedModels.push(parsed.model);
      if (parsed.model === 'gemini-4-hydrogen') {
        return new Response('high demand', { status: 503 });
      }
      return new Response(sseStream([
        { event_type: 'content.delta', delta: { type: 'text', text: okJson } },
        { event_type: 'interaction.completed' },
      ]), { status: 200 });
    },
  }, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({
        provider: 'gemini',
        reasoning: 'low',
        gameFormat: 'cash_6max',
        playStyle: 'gto',
        image: SAMPLE_IMAGE,
      }),
    });
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.move, 'Subir a 7.5bb');
    assert.deepEqual(triedModels, ['gemini-4-hydrogen', 'gemini-4-neon']);
  });
});

test('POST /v1/advice hace failover automático a OpenAI si todos los Gemini devuelven 503', async () => {
  const triedModels = [];
  const okJson = JSON.stringify({
    isPoker: true,
    isHeroTurn: true,
    format: 'Torneo cEV',
    cards: 'JhJs | 9s4d2c',
    spot: 'MP 30bb HU Flop',
    gtoMode: 'GTO Postflop IP',
    potBB: 5.5,
    toCallBB: 0,
    stackBB: 30,
    action: 'Apostar 50% (2.8bb)',
    reason: 'Overpair fuerte por valor y protección.',
  });

  await withServer({
    fetchImpl: async (url, options) => {
      const parsed = JSON.parse(options.body);
      triedModels.push(parsed.model);
      if (url.includes('generativelanguage')) {
        return new Response('overloaded', { status: 503 });
      }
      return new Response(sseStream([
        { type: 'response.output_text.delta', delta: okJson },
        { type: 'response.completed' },
      ]), { status: 200 });
    },
  }, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({
        provider: 'gemini',
        reasoning: 'low',
        gameFormat: 'mtt_cev',
        playStyle: 'gto',
        image: SAMPLE_IMAGE,
      }),
    });
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.move, 'Apostar 50% (2.8bb)');
    assert.deepEqual(triedModels, ['gemini-4-hydrogen', 'gemini-4-neon', 'gpt-6-luna']);
  });
});

test('POST /v1/advice procesa Cash 6-max Explotativo vía OpenAI SSE', async () => {
  let capturedBody = null;
  const mockJson = JSON.stringify({
    isPoker: true,
    isHeroTurn: true,
    format: 'Cash 6-max',
    cards: 'KsKc | Js8s3d',
    spot: 'BTN 95bb HU Flop',
    gtoMode: 'GTO + Explotativo IP',
    potBB: 6.5,
    toCallBB: 0,
    stackBB: 95,
    action: 'Apostar 66% (4.3bb)',
    reason: 'Overpair fuerte en board coordinado; extrae valor y protege.',
  });

  await withServer({
    fetchImpl: async (_url, options) => {
      capturedBody = JSON.parse(options.body);
      return new Response(sseStream([
        { type: 'response.output_text.delta', delta: mockJson },
        { type: 'response.completed' },
      ]), { status: 200 });
    },
  }, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({
        provider: 'openai',
        reasoning: 'low',
        gameFormat: 'cash_6max',
        playStyle: 'exploit',
        image: SAMPLE_IMAGE,
      }),
    });
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.move, 'Apostar 66% (4.3bb)');
    assert.equal(body.metrics.spr, 14.6);
    assert.equal(capturedBody.reasoning.effort, 'none');
    assert.match(capturedBody.instructions, /Cash 6-max/);
    assert.match(capturedBody.instructions, /GTO \+ Explotativo/);
  });
});

test('POST /v1/advice devuelve 422 not_a_table cuando isPoker es false y 504 en timeout', async () => {
  await withServer({
    fetchImpl: async () => new Response(sseStream([
      {
        event_type: 'content.delta',
        delta: {
          type: 'text',
          text: JSON.stringify({
            isPoker: false,
            isHeroTurn: false,
            format: '',
            cards: '',
            spot: '',
            gtoMode: '',
            potBB: 0,
            toCallBB: 0,
            stackBB: 0,
            action: 'Fold',
            reason: '',
          }),
        },
      },
      { event_type: 'interaction.completed' },
    ]), { status: 200 }),
  }, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({ provider: 'gemini', reasoning: 'low', image: SAMPLE_IMAGE }),
    });
    assert.equal(res.status, 422);
    assert.equal((await res.json()).error, 'not_a_table');
  });

  await withServer({
    autoFallback: false,
    timeoutMs: 30,
    fetchImpl: async (_url, options) => new Promise((_, reject) => {
      options.signal.addEventListener('abort', () => {
        const err = new Error('aborted');
        err.name = 'AbortError';
        reject(err);
      });
    }),
  }, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/advice`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-app-token': 'secret-token' },
      body: JSON.stringify({ provider: 'gemini', reasoning: 'low', image: SAMPLE_IMAGE }),
    });
    assert.equal(res.status, 504);
    assert.equal((await res.json()).error, 'provider_timeout');
  });
});
