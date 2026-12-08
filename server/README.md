# Backend de PokéScan AI (Render + .env)

Este servidor recibe la captura y el proveedor elegido, llama a Gemini u OpenAI con las claves guardadas en el servidor y devuelve la jugada. La app Android ya no necesita llevar las claves dentro del APK.

## 1. Probar en local

Necesitas Node 20 o superior.

```powershell
cd C:\Users\HP\Downloads\PokeScan_AI_Project\PokeScanAI\server
copy .env.example .env
notepad .env
npm install
npm start
```

Rellena en `.env`:

```env
GEMINI_API_KEY=tu_clave_de_Google_AI_Studio
OPENAI_API_KEY=tu_clave_de_OpenAI
```

Comprueba que responde:

```powershell
curl http://localhost:3000/health
```

Debe devolver `{"ok":true,"gemini":true,"openai":true,...}`. Si una clave está vacía, ese proveedor aparecerá en `false`.

## 2. Desplegar en Render

1. Crea una cuenta en [render.com](https://render.com) y una cuenta de GitHub si no tienes.
2. Crea un repositorio nuevo en GitHub, por ejemplo `pokescan-api`.
3. Sube **solo el contenido de la carpeta `server`** (no subas `.env` ni `node_modules`; el `.gitignore` ya los excluye).
4. En Render: **New → Web Service** y conecta el repositorio.
5. Configura:
   - **Runtime:** Node
   - **Build Command:** `npm install`
   - **Start Command:** `npm start`
   - **Instance Type:** Free
   - **Root Directory:** déjalo vacío si el repositorio contiene `package.json` en la raíz. Si subiste el proyecto completo, pon `server`.
6. En **Environment**, añade las variables:

   | Variable | Obligatoria | Ejemplo |
   | --- | --- | --- |
   | `GEMINI_API_KEY` | si usas Gemini | `AIza...` |
   | `OPENAI_API_KEY` | si usas OpenAI | `sk-...` |
   | `GEMINI_MODEL` | no | `gemini-4-hydrogen` |
   | `OPENAI_MODEL` | no | `gpt-6-luna` |
   | `APP_TOKEN` | no, recomendado | una cadena larga aleatoria |
   | `PROMPT` | no | déjalo vacío para usar el prompt del código |

7. Pulsa **Deploy** y espera. Render te da una URL tipo `https://pokescan-api.onrender.com`.
8. Abre `https://TU-URL.onrender.com/health` para comprobar que está vivo.

## 3. Conectar la app

Edita `PokeScanAI\local.properties` y añade la URL (con barra final):

```properties
BACKEND_URL=https://pokescan-api.onrender.com/
```

Si pusiste `APP_TOKEN` en Render, añade el mismo valor:

```properties
APP_TOKEN=el_mismo_token
```

Recompila e instala:

```powershell
cd C:\Users\HP\Downloads\PokeScan_AI_Project\PokeScanAI
$env:JAVA_HOME="C:\Users\HP\.jdks\jbr-21.0.11"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:installDebug
```

En la app, **Configuración** ya no muestra los campos de API Key: las claves viven en Render. El selector de modelo sigue eligiendo entre Gemini y OpenAI; el modelo exacto lo decide `GEMINI_MODEL` / `OPENAI_MODEL` en el servidor.

## 4. Mantenerlo despierto en el plan gratis

Render apaga el servicio tras 15 minutos sin tráfico. La primera petición después puede tardar 30–60 segundos y la app tiene un límite de 30 segundos, así que puede mostrar el texto de respaldo.

Para evitarlo, crea un monitor gratuito en [cron-job.org](https://cron-job.org) que haga `GET` a `https://TU-URL.onrender.com/health` cada 10 minutos. Así el servicio no se duerme.

## 5. Seguridad

- El `.env` no se sube al repositorio; las claves se configuran en Render.
- `APP_TOKEN` evita usos casuales, pero al ir dentro del APK se puede extraer. No es seguridad real.
- El servidor limita a 30 peticiones por minuto e IP y rechaza imágenes de más de ~400 KB.
- Si una clave se filtra, rótala en el proveedor y actualiza la variable en Render.

## Endpoints

- `GET /health`: estado, modelos, modalidades y estilos GTO configurados.
- `POST /v1/advice`: cuerpo `{"provider":"gemini|openai","reasoning":"low|medium|high","gameFormat":"auto|cash_6max|cash_fr|mtt_cev|mtt_icm|mtt_pko","playStyle":"gto|exploit","image":"<base64 jpeg>"}`. Devuelve `{"move":"...","format":"...","cards":"...","spot":"...","gtoMode":"...","reason":"...","metrics":{...}}`.
