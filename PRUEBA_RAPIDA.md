# Guía rápida — Modo autónomo en el móvil (sin PC)

El proyecto queda configurado en `local.properties` para ejecutarse **100% de forma autónoma en el teléfono**, conectándose directamente a **Google AI Studio** (o OpenAI) sin encender el computador ni usar servidor backend:

```properties
LOCAL_MODE=true
BACKEND_URL=
```

## 1. Consigue tu clave en Google AI Studio

1. Entra en [Google AI Studio](https://aistudio.google.com/apikey) desde tu cuenta de Google.
2. Pulsa **Create API key** y copia la clave (`AIza...`).

## 2. Compila e instala el APK actualizado

> Necesitas abrir la carpeta del proyecto en **Android Studio** (o terminal con JDK 17 y Android SDK Platform 35) para generar el APK con estos cambios:

```powershell
.\gradlew.bat clean :app:assembleDebug
```

El nuevo APK quedará en `app\build\outputs\apk\debug\app-debug.apk` (o instálalo directo por USB con `.\gradlew.bat :app:installDebug`).

> Nota: `apk\PokeScanAI-debug.apk` es una compilación previa del repositorio; debes recompilar para llevar los cambios autónomos y de GTO/Cash/Torneo al teléfono.

## 3. Configura la app en tu teléfono (una sola vez)

1. Abre **PokéScan AI** (entra directo en **Modo autónomo**, sin login).
2. Pulsa **Configuración**:
   - **Modalidad**: `Auto (Detectar)`, `Cash 6-max`, `Cash 9-max`, `Torneo cEV`, `Torneo ICM` o `Torneo PKO`.
   - **Tipo de GTO**: `GTO Equilibrado` o `GTO + Explotativo`.
   - **Modelo**: `Gemini 4 Hydrogen` (o escribe otro ID en **ID de modelo personalizado** si tu cuenta usa otro).
   - **Razonamiento**: `Bajo` para respuesta más rápida en mesa.
   - **API Key Gemini (Google AI Studio)**: pega tu clave `AIza...`. Se guarda cifrada con Android Keystore en el dispositivo.
3. Pulsa **Guardar**.
4. Pulsa **Activar burbuja flotante** (concede permiso de superposición y captura) o usa **Analizar captura** desde la galería. Ya no necesitas el PC encendido.

---

## Modo alternativo con backend Node en PC (opcional)

Si en algún momento quieres ocultar las claves en el PC o Render:
1. Rellena `server\.env` (puedes abrirlo con `ABRIR_CLAVES.bat`).
2. Ejecuta `INICIAR_BACKEND.bat`.
3. Pon `BACKEND_URL=http://TU_IP:3000/` en `local.properties` y recompila.
