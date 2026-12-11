# Backend de PokéScan AI (Render + .env)

Este servidor recibe la captura y el proveedor elegido, llama a Gemini u OpenAI con las claves guardadas en la nube y devuelve la jugada. La app Android no pide claves en el teléfono cuando compilas con `BACKEND_URL`.

Además incluye **respaldo automático (`AUTO_FALLBACK=true`)**: si `gemini-4-hydrogen` responde `503` (saturado), reintenta automáticamente con `gemini-4-neon` y, si tienes `OPENAI_API_KEY`, pasa a `gpt-6-luna`.

## 1. Desplegar en Render (recomendado con `render.yaml`)

1. Entra a [dashboard.render.com](https://dashboard.render.com/) e inicia sesión con GitHub.
2. Pulsa **New → Web Service** (o **New → Blueprint** si quieres que lea `render.yaml` automático).
3. Conecta tu repositorio `sec-project`.
4. Si usas **Web Service**, configura:
   - **Root Directory:** `server`
   - **Runtime:** Node
   - **Build Command:** `npm install`
   - **Start Command:** `npm start`
   - **Instance Type:** Free
5. En **Environment Variables**, añade:

   | Variable | Obligatoria | Valor ejemplo |
   | --- | --- | --- |
   | `GEMINI_API_KEY` | recomendada | Tu clave nueva de Google AI Studio |
   | `OPENAI_API_KEY` | recomendada (respaldo) | Tu clave nueva de OpenAI (`sk-proj-...`) |
   | `GEMINI_MODEL` | no | `gemini-4-hydrogen` |
   | `GEMINI_FALLBACK_MODEL` | no | `gemini-4-neon` |
   | `OPENAI_MODEL` | no | `gpt-6-luna` |
   | `AUTO_FALLBACK` | no | `true` |
   | `APP_TOKEN` | opcional | contraseña larga aleatoria |

6. Pulsa **Create Web Service** y espera a que quede **Live**.
7. Abre `https://TU-SERVICIO.onrender.com/health` y comprueba `"ok": true`.

## 2. Conectar la app Android a Render

Edita `local.properties` en Android Studio (añade o deja `LOCAL_MODE=true` si no usas Firebase):

```properties
LOCAL_MODE=true
BACKEND_URL=https://TU-SERVICIO.onrender.com/
```

Si pusiste `APP_TOKEN` en Render, añade la misma línea en `local.properties`:

```properties
APP_TOKEN=el_mismo_token
```

Luego en Android Studio pulsa **Sync Now** y **Run (▶)** para instalar el APK conectado a Render. La app ocultará los campos de API key en Configuración.

## 3. Mantenerlo despierto en el plan gratis

Render Free duerme el servicio tras 15 minutos sin tráfico. Para evitar demoras de arranque:
1. Crea un monitor gratuito en [cron-job.org](https://cron-job.org) que haga `GET` a `https://TU-SERVICIO.onrender.com/health` cada **10 minutos**.
2. La app también hace un ping silencioso a `/health` al abrirse para despertar la conexión antes de la primera jugada.

## 4. Probar en local

Necesitas Node 20 o superior:

```powershell
cd server
copy .env.example .env
npm install
npm start
```

Comprueba `http://localhost:3000/health` y ejecuta las pruebas unitarias con `npm test`.

## Endpoints

- `GET /health`: estado, modelos, respaldo automático, modalidades y estilos GTO.
- `POST /v1/advice`: cuerpo `{"provider":"gemini|openai","reasoning":"low|medium|high","gameFormat":"auto|cash_6max|cash_fr|mtt_cev|mtt_icm|mtt_pko","playStyle":"gto|exploit","image":"<base64 jpeg>"}`.
