import 'dotenv/config';
import express from 'express';
import fs from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import {
  buildPokerPrompt,
  GAME_FORMATS,
  MOVE_SCHEMA,
  normalizeGameFormat,
  normalizePlayStyle,
  OPENAI_SCHEMA,
  PLAY_STYLES,
} from './poker.js';
import { parseAdvice } from './parser.js';

export function createApp(overrides = {}) {
  const config = {
    appToken: (process.env.APP_TOKEN || '').trim(),
    geminiApiKey: (process.env.GEMINI_API_KEY || '').trim(),
    openaiApiKey: (process.env.OPENAI_API_KEY || '').trim(),
    geminiModel: (process.env.GEMINI_MODEL || 'gemini-4-hydrogen').trim(),
    geminiFallbackModel: (process.env.GEMINI_FALLBACK_MODEL || 'gemini-4-neon').trim(),
    openaiModel: (process.env.OPENAI_MODEL || 'gpt-6-luna').trim(),
    autoFallback: process.env.AUTO_FALLBACK !== 'false',
    timeoutMs: Number(process.env.TIMEOUT_MS || 25000),
    customPrompt: (process.env.PROMPT || '').trim(),
    saveLastCapture: process.env.SAVE_LAST_CAPTURE === 'true',
    fetchImpl: globalThis.fetch,
    ...overrides,
  };

  const app = express();
  app.set('trust proxy', 1);
  app.use((req, res, next) => {
    const started = Date.now();
    res.on('finish', () => {
      const stamp = new Date().toISOString().slice(11, 19);
      console.log(`[req ${stamp}] ${clientIp(req)} ${req.method} ${req.path} ${res.statusCode} ${Date.now() - started}ms`);
    });
    next();
  });
  app.use(express.json({ limit: '2mb' }));

  const hits = new Map();
  const WINDOW_MS = 60_000;
  const MAX_HITS = 40;

  function clientIp(req) {
    return (req.headers['x-forwarded-for'] || '').toString().split(',')[0].trim()
      || req.socket?.remoteAddress
      || 'unknown';
  }

  function limited(ip) {
    const now = Date.now();
    const list = (hits.get(ip) || []).filter((t) => now - t < WINDOW_MS);
    if (list.length >= MAX_HITS) {
      hits.set(ip, list);
      return true;
    }
    list.push(now);
    hits.set(ip, list);
    if (hits.size > 1000) {
      for (const [key, value] of hits) {
        if (!value.some((t) => now - t < WINDOW_MS)) hits.delete(key);
      }
    }
    return false;
  }

  function httpError(status, message, upstreamStatus = null) {
    const error = new Error(message);
    error.status = status;
    error.upstreamStatus = upstreamStatus;
    return error;
  }

  async function withTimeout(run) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), config.timeoutMs);
    try {
      return await run(controller.signal);
    } catch (error) {
      if (error.name === 'AbortError') throw httpError(504, 'provider_timeout', 504);
      throw error;
    } finally {
      clearTimeout(timer);
    }
  }

  async function readStream(response) {
    if (!response.body) throw httpError(502, 'empty_stream');
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    let text = '';
    let done = false;

    while (!done) {
      const { value, done: end } = await reader.read();
      if (end) break;
      buffer += decoder.decode(value, { stream: true });

      let index;
      while ((index = buffer.indexOf('\n')) >= 0) {
        const line = buffer.slice(0, index).replace(/\r$/, '');
        buffer = buffer.slice(index + 1);
        if (!line.startsWith('data:')) continue;
        const data = line.slice(5).trim();
        if (!data || data === '[DONE]') continue;

        let event;
        try {
          event = JSON.parse(data);
        } catch {
          continue;
        }

        const type = event.event_type || event.type;
        if (type === 'step.delta' || type === 'content.delta') {
          const delta = event.delta;
          if (delta && delta.type === 'text' && typeof delta.text === 'string') text += delta.text;
        } else if (type === 'response.output_text.delta') {
          if (typeof event.delta === 'string') text += event.delta;
        } else if (
          type === 'interaction.completed'
          || type === 'response.completed'
          || type === 'response.output_text.done'
        ) {
          done = true;
          break;
        } else if (
          type === 'error'
          || type === 'interaction.failed'
          || type === 'response.failed'
          || type === 'response.incomplete'
        ) {
          throw httpError(502, `stream_${type}`, 502);
        }

        if (text.length > 1400) throw httpError(502, 'output_too_long');
      }
    }

    return text;
  }

  async function fetchStream(url, options) {
    return withTimeout(async (signal) => {
      const response = await config.fetchImpl(url, { ...options, signal });
      if (!response.ok) {
        const detail = await response.text().catch(() => '');
        const mappedStatus = response.status === 503 ? 503 : response.status === 429 ? 429 : 502;
        throw httpError(mappedStatus, `provider_${response.status}: ${detail.slice(0, 300)}`, response.status);
      }
      return readStream(response);
    });
  }

  async function askGemini(image, reasoning, prompt, model = config.geminiModel) {
    if (!config.geminiApiKey) throw httpError(503, 'gemini_not_configured');
    const body = {
      model,
      system_instruction: prompt,
      input: [
        {
          type: 'text',
          text: 'Analiza esta captura de una mesa de póker y responde SOLO con el JSON del esquema indicado.',
        },
        { type: 'image', mime_type: 'image/jpeg', data: image },
      ],
      generation_config: { thinking_level: reasoning },
      response_format: {
        type: 'text',
        mime_type: 'application/json',
        schema: MOVE_SCHEMA,
      },
      stream: true,
      store: false,
    };
    return fetchStream(
      'https://generativelanguage.googleapis.com/v1beta/interactions',
      {
        method: 'POST',
        headers: {
          'x-goog-api-key': config.geminiApiKey,
          'Api-Revision': '2026-05-20',
          Accept: 'text/event-stream',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(body),
      },
    );
  }

  async function askOpenAi(image, reasoning, prompt, model = config.openaiModel) {
    if (!config.openaiApiKey) throw httpError(503, 'openai_not_configured');
    const body = {
      model,
      instructions: prompt,
      input: [{
        role: 'user',
        content: [
          {
            type: 'input_text',
            text: 'Analiza esta captura de una mesa de póker y responde SOLO con el JSON del esquema indicado.',
          },
          {
            type: 'input_image',
            image_url: `data:image/jpeg;base64,${image}`,
          },
        ],
      }],
      reasoning: { effort: reasoning === 'low' ? 'none' : reasoning },
      text: {
        format: {
          type: 'json_schema',
          name: 'pokescan_move',
          strict: true,
          schema: OPENAI_SCHEMA,
        },
      },
      stream: true,
      store: false,
    };
    return fetchStream('https://api.openai.com/v1/responses', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${config.openaiApiKey}`,
        Accept: 'text/event-stream',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(body),
    });
  }

  function buildAttempts(provider) {
    const attempts = [];
    const addGemini = () => {
      if (!config.geminiApiKey) return;
      attempts.push({ provider: 'gemini', model: config.geminiModel });
      if (config.autoFallback && config.geminiFallbackModel && config.geminiFallbackModel !== config.geminiModel) {
        attempts.push({ provider: 'gemini', model: config.geminiFallbackModel });
      }
    };
    const addOpenAi = () => {
      if (!config.openaiApiKey) return;
      attempts.push({ provider: 'openai', model: config.openaiModel });
    };

    if (provider === 'gemini') {
      if (!config.geminiApiKey) throw httpError(503, 'gemini_not_configured');
      addGemini();
      if (config.autoFallback) addOpenAi();
    } else {
      if (!config.openaiApiKey) throw httpError(503, 'openai_not_configured');
      addOpenAi();
      if (config.autoFallback) addGemini();
    }
    return attempts;
  }

  function shouldRetryNext(error) {
    if (error.status === 504) return true;
    if (error.upstreamStatus === null || error.upstreamStatus === undefined) return false;
    return [429, 500, 502, 503, 504].includes(error.upstreamStatus);
  }

  async function askWithFallback(provider, image, reasoning, prompt) {
    const attempts = buildAttempts(provider);
    let lastError = null;

    for (let i = 0; i < attempts.length; i += 1) {
      const target = attempts[i];
      try {
        const raw = target.provider === 'gemini'
          ? await askGemini(image, reasoning, prompt, target.model)
          : await askOpenAi(image, reasoning, prompt, target.model);
        return { raw, usedProvider: target.provider, usedModel: target.model };
      } catch (error) {
        lastError = error;
        const hasNext = i < attempts.length - 1;
        if (!hasNext || !shouldRetryNext(error)) throw error;
        const next = attempts[i + 1];
        console.warn(`[fallback] ${target.provider}/${target.model} (${error.message}) -> ${next.provider}/${next.model}`);
      }
    }
    throw lastError || httpError(502, 'provider_error');
  }

  app.get('/', (req, res) => {
    res.json({ ok: true, service: 'pokescan-ai-server' });
  });

  app.get('/health', (req, res) => {
    res.json({
      ok: true,
      gemini: Boolean(config.geminiApiKey),
      openai: Boolean(config.openaiApiKey),
      geminiModel: config.geminiModel,
      geminiFallbackModel: config.geminiFallbackModel,
      openaiModel: config.openaiModel,
      autoFallback: config.autoFallback,
      formats: GAME_FORMATS,
      styles: PLAY_STYLES,
    });
  });

  app.post('/v1/advice', async (req, res) => {
    if (config.appToken && req.get('x-app-token') !== config.appToken) {
      return res.status(401).json({ error: 'unauthorized' });
    }
    if (limited(clientIp(req))) {
      return res.status(429).json({ error: 'rate_limited' });
    }

    const { provider, reasoning, image, gameFormat, playStyle } = req.body || {};
    if (!['gemini', 'openai'].includes(provider)) {
      return res.status(400).json({ error: 'invalid_provider' });
    }
    if (!['low', 'medium', 'high'].includes(reasoning)) {
      return res.status(400).json({ error: 'invalid_reasoning' });
    }
    if (gameFormat !== undefined && !GAME_FORMATS.includes(gameFormat)) {
      return res.status(400).json({ error: 'invalid_game_format' });
    }
    if (playStyle !== undefined && !PLAY_STYLES.includes(playStyle)) {
      return res.status(400).json({ error: 'invalid_play_style' });
    }
    if (typeof image !== 'string' || image.length < 100 || image.length > 560_000) {
      return res.status(400).json({ error: 'invalid_image' });
    }

    if (config.saveLastCapture) {
      fs.writeFile('last-capture.jpg', Buffer.from(image, 'base64')).catch((error) => {
        console.error('[capture] no se pudo guardar:', error.message);
      });
    }

    const prompt = buildPokerPrompt(
      normalizeGameFormat(gameFormat),
      normalizePlayStyle(playStyle),
      config.customPrompt,
    );

    const started = Date.now();
    try {
      const { raw, usedProvider, usedModel } = await askWithFallback(provider, image, reasoning, prompt);
      const parsed = parseAdvice(raw);
      if (!parsed) {
        console.error(`[invalid_output] ${usedProvider}/${usedModel}: ${raw.slice(0, 300)}`);
        return res.status(502).json({ error: 'invalid_output' });
      }
      if (parsed.notTable) {
        console.error(`[not_a_table] ${usedProvider}/${usedModel}`);
        return res.status(422).json({ error: 'not_a_table' });
      }
      console.log(`[ok] ${usedProvider}/${usedModel} ${Date.now() - started}ms [${parsed.format || gameFormat || 'auto'}] ${parsed.move}`);
      return res.json(parsed);
    } catch (error) {
      const status = error.status || 502;
      console.error(`[error] ${provider} ${status}: ${error.message}`);
      return res.status(status).json({
        error: status === 503 || status === 504 ? error.message : 'provider_error',
      });
    }
  });

  app.use((error, req, res, next) => {
    if (error.type === 'entity.too.large') {
      return res.status(413).json({ error: 'image_too_large' });
    }
    if (error instanceof SyntaxError) {
      return res.status(400).json({ error: 'invalid_json' });
    }
    console.error(error);
    return res.status(500).json({ error: 'internal' });
  });

  return app;
}

const isMain = process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMain) {
  const PORT = Number(process.env.PORT || 3000);
  const app = createApp();
  app.listen(PORT, () => {
    console.log(`PokeScan AI backend escuchando en :${PORT}`);
    if (!process.env.GEMINI_API_KEY && !process.env.OPENAI_API_KEY) {
      console.warn('Aviso: no hay GEMINI_API_KEY ni OPENAI_API_KEY en el entorno.');
    }
  });
}
