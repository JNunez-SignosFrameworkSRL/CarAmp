# Estabilidad de la reproducción (crashes en segundo plano)

## 2026-12-06 — Crashes aleatorios durante la reproducción (pantalla roja "Something went horribly wrong!")

**Commit:** pendiente (cambios sin commitear en el working tree).
**Estado:** código corregido; **no compilado ni probado** — la máquina actual no tiene JDK / Android
SDK / NDK / adb instalados. Falta build + prueba en el teléfono y en el carro.

### Síntomas

El app mostraba la pantalla de error mientras sonaba música, con una de estas excepciones:

1. `IllegalStateException` en `MediaPlayer._stop` ← `RadioPlayer$destroy$2.invokeSuspend` (`RadioPlayer.kt:136`).
2. `ArrayIndexOutOfBoundsException: length=0; index=0` en `CopyOnWriteArrayList.get` ←
   `RadioQueue.getSongIdAt` ← `RadioSession.updateAsync`.
3. `ConcurrentModificationException` en `LinkedHashMap` ← `RadioArtworkCacher.updateCache`
   (`keys.first()`).

### Causa raíz común

Trabajo lanzado en `core.groove.coroutineScope` (`Dispatchers.Default`, multihilo) tocando estado que
otro hilo modifica a la vez, sin manejo de errores. Cualquier excepción no capturada llegaba al
handler global y mataba el app.

- **(1)** `destroy()` llamaba `stop()` sin importar el estado del `MediaPlayer`. `stop()` solo es
  legal en Prepared/Started/Paused/Stopped/Completed. El reproductor "siguiente" pre-preparado
  (gapless / crossfade / skip-silence) se destruye a menudo aún en Unprepared/Preparing, y tras
  `onError` el player queda en estado Error. Además `destroy()` podía ejecutarse dos veces
  (`stop()` después de `release()`).
- **(2)** `getSongIdAt` hacía "verificar tamaño" y "leer" en dos pasos; la cola se vaciaba en el hilo
  principal (`queue.reset()`, salto de carpeta, nueva cola) entre ambos.
- **(3)** `cached` era un `mutableMapOf()` normal, accedido por varias corrutinas en paralelo:
  `RadioSession.update()` lanzaba una corrutina nueva por cada evento del player.

### Cambios

- `services/radio/RadioPlayer.kt` — `destroy()`: se libera una sola vez (`AtomicBoolean released`);
  `stop()` solo si el estado era `Prepared`/`Finished`, y envuelto en try/catch; `release()` siempre,
  también protegido.
- `services/radio/RadioQueue.kt` — `getSongIdAt()`: lectura única protegida con
  `catch (IndexOutOfBoundsException)` → `null`.
- `services/radio/RadioArtworkCacher.kt` — todo acceso a `cached` dentro de `synchronized(cached)`.
- `services/radio/RadioSession.kt` — las actualizaciones de sesión/notificación pasan por un
  `Channel<Unit>(Channel.CONFLATED)` con **un solo consumidor**: se procesan de una en una y las
  ráfagas de eventos se colapsan en una sola actualización con el estado más reciente. Los errores
  de una actualización se registran en log y no detienen al consumidor.
- `services/groove/Groove.kt` — `coroutineScope` ahora es
  `SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler` (log). Red de seguridad: un
  error en segundo plano se registra (tag `CarAmp Junior0310Logger`) en vez de cerrar el app, y un fallo no cancela
  el scope completo.

### Cómo verificar

- Build + instalar; reproducir con gapless y crossfade activos, saltar canciones rápido, usar el
  salto de carpeta y archivos dañados/no soportados.
- Revisar `adb logcat | grep "CarAmp Junior0310Logger"` — los errores que antes cerraban el app ahora aparecen ahí.

## 2026-12-13 — "CarAmp no responde" al iniciar la notificación de reproducción

**Síntoma:** al abrir la app con una canción que arranca sola, a los pocos segundos apareció el
diálogo "CarAmp no responde" y Android cerró la app (se cortó la música). Logcat:
`ANR in com.junior0310.caramp.debug — Reason: Context.startForegroundService() did not then call
Service.startForeground(): ... RadioNotificationService`.

**Causa (código heredado de Symphony):** `RadioNotificationManager.notify()` arranca el servicio con
`startForegroundService()` y guarda la notificación en `lastNotification`. Si la reproducción se
cancela mientras el servicio todavía arranca, `cancel()` borra `lastNotification`; cuando el
servicio por fin llega a `onServiceStart()` no hay notificación y nunca llama a
`startForeground()`. Android exige esa llamada a los pocos segundos y, si falta, declara ANR y mata
el proceso.

**Arreglo:** `onServiceStart()` siempre llama a `startForeground()`, usando `lastNotification` o, si
fue borrada, `lastBuilt` (la última notificación construida, que `cancel()` no borra). Si la
reproducción se canceló mientras arrancaba, llama a `cancel()` justo después y el servicio se
detiene.

- Archivo: `services/radio/RadioNotificationManager.kt` (`lastBuilt`, `onServiceStart`).

**Verificación:** en el teléfono, tras reinstalar, la app abrió con la canción sonando y no hubo
ANR en 15 s, con el menú ⋮ abierto (logcat sin "ANR in"). La causa exacta de la cancelación
durante el arranque no se reprodujo a propósito: es la explicación más probable a partir del log.

Commit: pendiente.
