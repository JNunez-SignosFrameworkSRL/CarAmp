# Control remoto desde el teléfono (CarAmp en una TV)

## 2026-12-13 — CarAmp en la TV, controlado desde CarAmp en el teléfono

### Por qué

CarAmp se instala también en la caja de TV de Altice (ADOBox 4K / Sagemcom DIW377, Android TV 12
de 32 bits, sin Play Store). En la TV no hay pantalla táctil, así que se maneja desde el teléfono
por la Wi-Fi, como el control de YouTube en la TV.

### Qué hace

- **En la TV:** CarAmp anuncia el dispositivo en la Wi-Fi. Viene **activado por defecto en una TV**
  (y desactivado en el teléfono y el carro): Configuración → Control remoto → "Permitir control
  desde el teléfono". La misma página muestra el nombre del dispositivo, su dirección IP (para
  escribirla a mano si hiciera falta) y "Olvidar los teléfonos vinculados".
- **En el teléfono:** botón de TV en la barra de Reproduciendo ahora (o Configuración → Control
  remoto → "Controlar una TV"). La pantalla:
  - lista las TVs con CarAmp que encuentra en la Wi-Fi; si no aparece ninguna, se puede escribir
    la dirección;
  - la primera vez pide **vincular**: la TV muestra un código de 4 dígitos en grande (y en un aviso,
    por si CarAmp está en segundo plano) y se escribe en el teléfono. Después se reconecta sola al
    abrir la pantalla;
  - ya conectado: carátula, título y artista de lo que suena en la TV; barra de avance (no en
    radios en vivo); carpeta anterior, anterior, reproducir/pausa, siguiente, carpeta siguiente;
    volumen de CarAmp en la TV;
  - **"Enviar a la TV lo que suena aquí"**: manda la cola del teléfono a la TV y la reproduce desde
    la canción actual (un video sigue en el mismo segundo), y pausa el teléfono. Solo viajan videos
    de YouTube y radios; los archivos locales del teléfono no (el botón se apaga y lo explica);
  - "Desconectar" corta y además olvida la TV para la reconexión automática.
- Sin nada en la cola de la TV, el botón reproducir empieza la biblioteca de la TV por su primera
  carpeta (y los botones de carpeta la recorren).

### Cómo funciona

- **Servidor en la TV** (`RemoteServer`): servidor HTTP mínimo sobre `ServerSocket` (una petición
  por conexión, hilos de un pool), en el puerto `47231` (o uno libre si está ocupado). Corre
  mientras vive `Core` y el ajuste está activo (`Core.onCoreReady` observa `remoteServer`).
- **Anuncio y descubrimiento:** NSD (mDNS / DNS-SD) con el tipo `_caramp._tcp`; el registro lleva el
  id del dispositivo en el atributo TXT `id`. El teléfono (`RemoteClient`) descubre con
  `NsdManager.discoverServices` y resuelve de a uno (Android no admite resoluciones simultáneas).
  El propio dispositivo no se lista.
- **Protocolo** (`RemoteProtocol.kt`, JSON):

| Ruta                     | Token | Qué hace                                                   |
| ------------------------ | ----- | ---------------------------------------------------------- |
| `GET /info`              | no    | id y nombre del dispositivo                                |
| `POST /pair/request`     | no    | muestra un código nuevo en la TV (2 min)                   |
| `POST /pair`             | no    | código correcto → token; incorrecto → 403                  |
| `GET /state`             | sí    | qué suena, posición, duración, volumen, cola               |
| `POST /cmd`              | sí    | `toggle`, `previous`, `next`, `folder_*`, `seek`, `volume` |
| `POST /play`             | sí    | reproduce una lista de videos / radios desde un índice     |
| `GET /art?s=<id>&t=<tk>` | sí    | carátula: redirección (YouTube / radio) o bytes (local)    |

- **Vinculación:** el token va en la cabecera `X-CarAmp-Token` (en `/art`, como `t=` para que Coil
  lo cargue como URL). La TV guarda hasta 20 tokens; 5 códigos erróneos invalidan el código.
- **Hilos:** todo lo que toca `Radio` / la cola corre en el hilo principal (`onMain`, con espera de
  5 s), como el resto de la app.
- **Enviar:** el teléfono toma su cola, se queda con los videos (`YouTube.storedVideoOf`) y radios
  (`Stations.getStation`), y la TV los registra (`YouTube.adopt`, `Stations.adopt`) y los
  reproduce con `shorty.playQueue`.
- **Estado en el teléfono:** se pide `/state` cada segundo mientras la pantalla está abierta.
- El código en la TV se dibuja sobre toda la app (`RemotePairingOverlay` en `Base.kt`).

### Archivos

| Archivo                                                        | Cambio                                                       |
| -------------------------------------------------------------- | ------------------------------------------------------------ |
| `services/remote/RemoteProtocol.kt`                            | Nuevo: rutas, constantes y mensajes JSON                     |
| `services/remote/RemoteServer.kt`                              | Nuevo: servidor HTTP, NSD, vinculación, comandos, carátulas  |
| `services/remote/RemoteClient.kt`                              | Nuevo: descubrimiento, vinculación, estado, comandos, enviar |
| `ui/view/RemoteView.kt`                                        | Nuevo: pantalla de control remoto y código en la TV          |
| `ui/view/settings/RemoteSettingsView.kt`                       | Nuevo: Configuración → Control remoto                        |
| `Core.kt`                                                      | `remoteServer` / `remoteClient`; arranca y para el servidor  |
| `services/Settings.kt`                                         | `remoteServer` (por defecto: sí en TV) y estado interno      |
| `services/youtube/YouTube.kt`, `services/stations/Stations.kt` | `storedVideoOf` / `adopt` para registrar lo que llega        |
| `ui/view/Base.kt`, `ui/view/Settings.kt`                       | Rutas, entrada "Control remoto" y código sobre la app        |
| `ui/view/nowPlaying/AppBar.kt`                                 | Botón de TV en Reproduciendo ahora                           |
| `cli/icons/gen-faicons.mjs`, `ui/icons/*`                      | Íconos `Tv`, `TvMusic`, `SendToTv`, `Wifi`, `Unlink`         |
| `.phrasey/schema.toml`, `i18n/*.toml`                          | 25 claves `Remote*`                                          |

### Ajustes

| Preferencia (clave)  | Por defecto        | Uso                                               |
| -------------------- | ------------------ | ------------------------------------------------- |
| `remote_server`      | sí en TV, no resto | Permitir control desde el teléfono                |
| `remote_device_id`   | —                  | Interna: id de este dispositivo (se crea una vez) |
| `remote_tokens`      | —                  | Interna (TV): tokens de los teléfonos vinculados  |
| `remote_paired`      | —                  | Interna (teléfono): token por TV vinculada        |
| `remote_last_device` | —                  | Interna (teléfono): última TV, para reconectar    |

| Constante                              | Valor                         |
| -------------------------------------- | ----------------------------- |
| `RemoteProtocol.DEFAULT_PORT`          | 47231                         |
| `PAIRING_CODE_DIGITS` / `_TTL_MS`      | 4 dígitos / 120 s             |
| `MAX_WRONG_CODES` / `MAX_TOKENS`       | 5 / 20                        |
| `POLL_MS` (`RemoteView.kt`)            | 1000 ms (refresco del estado) |
| `CONNECT_TIMEOUT_S` / `READ_TIMEOUT_S` | 3 s / 8 s                     |

### Limitaciones

- Solo en la misma red. El tráfico es HTTP sin cifrar dentro de la Wi-Fi de la casa (el token evita
  que otro teléfono de la red tome el control sin el código).
- El servidor vive con la app en la TV: si CarAmp se cierra del todo (atrás hasta salir, o Android
  la mata), no responde hasta abrirla de nuevo.
- Algunos routers bloquean el anuncio mDNS entre equipos: entonces la TV no aparece en la lista y
  hay que escribir su dirección (Configuración → Control remoto en la TV la muestra).
- No se navega la biblioteca de la TV desde el teléfono (solo carpeta anterior / siguiente), ni se
  envían archivos locales del teléfono.

### Verificación

- Teléfono como "TV" (servidor activado en el propio teléfono, puerto reenviado por adb):
  `/info`, 401 sin token, código en pantalla y en aviso, 403 con código erróneo, token con el
  correcto, `/state`, volumen, pausa / reanudar, carátula por redirección.
- Pantalla del teléfono contra el mismo teléfono (`127.0.0.1`): vincular con el código, carátula,
  título, siguiente / anterior, enviar la cola (17 radios), reconexión automática al volver a abrir,
  desconectar.
- El anuncio NSD queda registrado (`announced as …` en logcat). Pendiente: probar con la caja de TV
  real (descubrimiento entre dos equipos, sonido por HDMI, D-pad).

Commit: d91887f.

## 2026-12-13 — La TV muestra solo la imagen; envío automático desde el teléfono

### Qué cambió

- **Modo presentación en la TV.** Cuando un teléfono manda algo (`/play`, o cualquier comando salvo
  posición y volumen), la TV salta a Reproduciendo ahora en pantalla completa: un video va al video
  a pantalla completa sin controles; cualquier otra cosa (radio, audio) va al último espectro a
  pantalla completa (o Solo espectro). Mientras dura, sigue los cambios de canción. Termina cuando
  alguien cierra la pantalla completa en la propia TV.
- **Nada encima de la imagen.** En pantalla completa, con la TV en modo presentación (o en cualquier
  equipo de TV), no se dibujan las barras laterales de volumen y brillo, ni siquiera atenuadas.
  En modo presentación también se ocultan los botones flotantes del espectro (ajustes y "ver video").
  En una TV el hueco inferior de la pantalla completa (`fullscreen_bottom_gap`) vale 0 por defecto.
- **Envío automático.** Mientras el teléfono está vinculado a una TV, todo lo que empieza o se
  reanuda en el teléfono y puede viajar (video de YouTube o radio) se envía al momento y se pausa en
  el teléfono, sin tocar "Enviar a la TV". Los archivos locales siguen sonando en el teléfono. Si la
  TV no responde, el teléfono se desvincula y sigue reproduciendo él mismo. Un inicio nuevo cancela
  un envío que todavía no terminó. Nunca se envía a sí mismo (mismo `deviceId`).
- **Indicador.** El ícono de TV de la barra de Reproduciendo ahora se pinta con el color principal
  mientras el teléfono está vinculado.

### Archivos

| Archivo                               | Cambio                                                                     |
| ------------------------------------- | -------------------------------------------------------------------------- |
| `services/remote/RemoteServer.kt`     | `presenting` / `opened`, `stopPresenting()`; `/play` y comandos presentan  |
| `ui/view/Base.kt`                     | Navega y abre video o espectro a pantalla completa; sigue la canción       |
| `ui/view/nowPlaying/Body.kt`          | Cerrar la pantalla completa termina el modo presentación                   |
| `ui/components/FullscreenVideo.kt`    | Sin controles al abrir en modo presentación                                |
| `ui/components/FullscreenSpectrum.kt` | Sin botones flotantes en modo presentación                                 |
| `ui/components/BrightnessBar.kt`      | `hideBars`: sin barras laterales en pantalla completa en TV / presentación |
| `services/remote/RemoteClient.kt`     | `autoSend()` suscrito a `Radio.Events.Player.Started` / `Resumed`          |
| `ui/view/nowPlaying/AppBar.kt`        | Ícono de TV teñido mientras hay vínculo                                    |
| `services/Settings.kt`                | `fullscreen_bottom_gap` = 0 en TV                                          |

### Constantes

| Constante                       | Valor  | Uso                                                          |
| ------------------------------- | ------ | ------------------------------------------------------------ |
| `REMOTE_VIDEO_WAIT_MS` (`Base`) | 5000ms | Espera a que la canción enviada sea la actual antes de abrir |

### Verificación

- Teléfono como TV: `/play` de un video de YouTube abre el video a pantalla completa sin controles;
  pausa / reanudar por `/cmd` con una radio abre el espectro a pantalla completa sin barras ni
  botones. Al salir de la pantalla completa en el propio equipo vuelven barras y botones.
- El envío automático no se puede probar con un solo teléfono (no se envía a sí mismo): pendiente
  de probar con la caja real.

Commit: d91887f.

## 2026-12-13 — Interruptor principal "Activar control remoto"

Arriba de **Configuración → Control remoto** hay un interruptor principal
(`Settings.remoteControl`, clave `remote_control`, por defecto activado). Apagado:

- El resto de la pantalla (Controlar una TV, Permitir control desde el teléfono, etc.) se oculta.
- **Reproducir en TV** desaparece del menú ⋮ de Ahora suena, junto con su separador.
- El servidor se detiene aunque "Permitir control desde el teléfono" siga marcado: `Core` arranca
  el servidor con `combine(remoteControl, remoteServer) { a, b -> a && b }`.
- El teléfono se desvincula de la TV (`remoteClient.disconnect()`) y `RemoteClient.autoSend()` no
  envía nada.

Al volver a encenderlo, los demás ajustes quedan como estaban (no se borran).

| Archivo                                  | Cambio                                                  |
| ---------------------------------------- | ------------------------------------------------------- |
| `services/Settings.kt`                   | `remoteControl`                                         |
| `ui/view/settings/RemoteSettingsView.kt` | Interruptor arriba; el resto solo si está activado      |
| `ui/view/nowPlaying/AppBar.kt`           | "Reproducir en TV" y su separador solo si está activado |
| `Core.kt`                                | Servidor según ambos ajustes; desvincular al apagar     |
| `services/remote/RemoteClient.kt`        | `autoSend()` sale si está apagado                       |
| `i18n/*.toml`, `.phrasey/schema.toml`    | `RemoteControlEnable`                                   |

**Verificación (teléfono):** apagado oculta los demás ajustes y quita "Reproducir en TV" del ⋮ sin
dejar separador suelto; encendido los vuelve a mostrar.

Commit: e75696a.

## 2026-12-13 — Modo control: el teléfono vinculado es solo el mando de la TV

### Por qué

Probando con la caja de TV el envío automático era un lío: el teléfono abría su propio reproductor,
empezaba a sonar (y a mostrar video o espectro), y recién al "empezar" se pausaba y mandaba la cola
a la TV. Además, los botones de Reproduciendo ahora del teléfono (pausa, siguiente, barra de avance,
volumen) movían al teléfono y no a la TV, y el teléfono no se enteraba de que la TV pasaba de canción.

### Qué hace

Mientras el teléfono está vinculado a una TV es **solo su mando**, como una consola de búsqueda para
una segunda pantalla: nunca abre un reproductor propio.

- Todo lo que se reproduce en el teléfono (tocar una canción, una lista, la cola, carpeta / género)
  va **directo** a la TV, sin sonar antes en el teléfono. Si algo ya sonaba al vincular, sigue en la
  TV en el mismo segundo (video).
- **Archivos del teléfono:** no viajan. Se rechazan con el aviso "Los archivos del teléfono no se
  pueden enviar a la TV" y la cola no se toca.
- Reproducir / pausa, anterior / siguiente, la barra de avance, el volumen, los botones de los
  auriculares y del volante, y la notificación **manejan la TV**.
- Reproduciendo ahora del teléfono **refleja la TV**: canción, carátula, si suena, posición y
  volumen. Cuando la TV pasa de canción, el teléfono la sigue; si la TV ya estaba reproduciendo
  algo que el teléfono no tiene en su cola, toma la cola de la TV (`GET /queue`).
- **Nada de imagen en el teléfono:** sin video, sin espectro, sin pantalla completa; el botón de
  visualización y el de pantalla completa se ocultan, y una pantalla completa abierta se cierra al
  vincular. El título dice "En la TV: «nombre»".
- Los cambios de cola en el teléfono (agregar, quitar, mover, aleatorio) llegan a la TV sin cortar
  la canción que suena (`POST /queue`).
- **Al abrir la app** el teléfono se vuelve a vincular solo a la última TV, si está encendida y lo
  recuerda (sin código). Espera a que se restaure la cola guardada, para no mandarla a la TV.
- **Se pierde la TV** (3 lecturas seguidas sin respuesta): se desvincula, el teléfono queda en
  silencio y avisa "Se perdió la conexión con la TV. Toca reproducir para seguir aquí"; reproducir
  sigue en el teléfono desde donde iba la TV.
- **Desconectar** pausa la TV y desvincula. **Seguir en el teléfono** (botón nuevo en la pantalla de
  control remoto) pausa la TV, desvincula y sigue la misma canción en el teléfono desde el mismo
  punto.
- El botón "Enviar a la TV lo que suena aquí" desaparece: el envío ya es automático. El envío
  automático anterior (`autoSend`, que esperaba a que el teléfono empezara a sonar) se eliminó.

### Cómo funciona

- `RemoteClient` tiene el **modo control** (`casting` / `isCasting`): empieza al vincular
  (`setConnected` → `startCasting`) salvo con el propio equipo, y termina al desvincular
  (`stopCasting`). Mientras dura lee `/state` cada segundo (`poll`) y lo refleja con `accept`: índice
  de la cola del teléfono (`castIndices`: índice en la TV → índice en el teléfono), y los eventos
  `Staged` / `Resumed` / `Paused` y la posición de `Radio`, así la UI, la notificación y la sesión
  multimedia siguen a la TV sin cambios propios.
- `Radio` pregunta `isCasting`: `hasPlayer`, `isPlaying` y `currentPlaybackPosition` leen la TV
  (`boxLoaded`, `boxPlaying`, `boxPosition()` con la posición interpolada entre lecturas); `play`
  manda la cola (`castPlay` → `castQueue`, `POST /play`); `resume`, `pause`, `pauseInstant`, `seek` y
  `setAppVolume` mandan comandos (`castCommand`, `castVolume` agrupa el arrastre de la barra);
  `prepareNextPlayer` no prepara nada; `releaseLocalPlayer` suelta el reproductor local (y su video y
  espectro) sin tocar la cola.
- `RadioShorty.playQueue` filtra lo que no viaja antes de tocar la cola; `playPause` sin reproductor
  y con cola arranca en el teléfono desde la posición que dejó la TV (`takeHandoff`).
- Un play / pausa recién pedido gana por un momento contra un estado de la TV que todavía dice lo
  contrario (pausa con fundido, video cargando), así el botón no parpadea.
- Protocolo: comandos nuevos `play` y `pause` (`toggle` no dice cuál se quiere); `GET /queue` devuelve
  la cola de la TV (`RemoteQueue`, `null` donde hay un archivo de la TV); `POST /queue` reemplaza la
  cola y, si la canción actual es la misma, la deja sonar (`RemoteServer.syncQueue`). Los ítems se
  arman y se adoptan con `Core.remoteItemOf` / `Core.adoptRemoteItem` (`RemoteProtocol.kt`).

### Archivos

| Archivo                                   | Cambio                                                                                       |
| ----------------------------------------- | -------------------------------------------------------------------------------------------- |
| `services/remote/RemoteClient.kt`         | Modo control: vincular / desvincular, lectura, reflejo, envíos, salir; avisa `Resumed`       |
| `services/remote/RemoteProtocol.kt`       | `play` / `pause`, `RemoteQueue`, `remoteItemOf`, `adoptRemoteItem`                           |
| `services/remote/RemoteServer.kt`         | `GET` / `POST /queue`, comandos `play` / `pause`                                             |
| `services/radio/Radio.kt`                 | Lecturas y comandos hacia la TV en modo control; `releaseLocalPlayer`                        |
| `services/radio/RadioShorty.kt`           | `playQueue` filtra archivos locales; `playPause` retoma en el teléfono                       |
| `Core.kt`                                 | Revinculación silenciosa al abrir la app                                                     |
| `ui/view/nowPlaying/AppBar.kt`, `Body.kt` | Título "En la TV", sin botones ni pantallas completas de imagen                              |
| `ui/view/nowPlaying/BodyCover.kt`         | Sin video ni espectro en modo control; portada a la mitad                                    |
| `ui/components/VolumeBar.kt`              | Muestra y fija el volumen de la TV en modo control                                           |
| `ui/view/RemoteView.kt`                   | Sin "Enviar"; "Seguir en el teléfono"; Desconectar pausa la TV; portada a la mitad           |
| `cli/icons/gen-faicons.mjs`, `ui/icons/*` | Ícono `Smartphone` (`mobile`)                                                                |
| `.phrasey/schema.toml`, `i18n/*.toml`     | `RemoteOnTvX`, `RemoteLocalBlocked`, `RemoteLost`, `RemoteContinueHere`, `RemoteCastingHint` |

### Constantes

| Constante                               | Valor          | Uso                                                         |
| --------------------------------------- | -------------- | ----------------------------------------------------------- |
| `POLL_MS` (`RemoteClient`)              | 1000 ms        | Lectura del estado de la TV en modo control                 |
| `LOST_AFTER_FAILURES`                   | 3              | Lecturas fallidas seguidas para dar la TV por perdida       |
| `SYNC_DELAY_MS`                         | 600 ms         | Espera antes de mandar un cambio de cola (agrupa ráfagas)   |
| `EXPECT_COMMAND_MS` / `EXPECT_START_MS` | 1,5 s / 5 s    | Cuánto gana un play / pausa / inicio recién pedido          |
| `REMOTE_RECONNECT_DELAY_MS` (`Core`)    | 1500 ms        | Espera tras cargar la biblioteca antes de revincular        |
| `CASTING_COVER_SCALE` (`BodyCover`)     | 0,5            | Tamaño de la portada en Now Playing mientras suena en la TV |
| `ARTWORK_WIDTH_SHARE` (`RemoteView`)    | 0,35 (era 0,7) | Ancho de la portada en la pantalla Control remoto           |

### Verificación

- Compila limpio (`assembleDebug`).
- Probado en el teléfono contra una TV simulada en la PC (servidor Node con el mismo protocolo,
  por `adb reverse`). Todo pasó:
  - Vincular mientras suena un video de YouTube: un solo `POST /play` con la cola (2) y el
    segundo exacto; el teléfono queda en silencio (ningún `AudioTrack` de CarAmp en `started`
    en `dumpsys audio`, filtrando por el uid de la app).
  - Now Playing: título "En la TV: …" en color de acento, sin botones de visualización ni
    pantalla completa, solo la portada (sin video ni espectro), volumen de la TV (80 %).
  - Play / pausa / seek / volumen / anterior (×2: primero `seek 0`, después la canción
    anterior) llegan a la TV y el teléfono muestra lo que la TV informa.
  - Archivo local tocado: aviso "Los archivos del teléfono no se pueden enviar a la TV", sin
    `/play` y sin sonido.
  - TV apagada: a los ~3 s aviso "Se perdió la conexión con la TV…"; al tocar reproducir sigue
    en el teléfono en el segundo donde iba la TV, con la interfaz normal de vuelta.
  - Al abrir Control remoto con la TV guardada, revincula solo y manda lo que suena.
  - "Seguir en el teléfono": `pause` a la TV, desvincula y sigue sonando en el teléfono.
  - Desconectar: `pause` a la TV, desvincula, el teléfono queda en pausa.
  - Al abrir la app con la TV guardada, revincula sola (`reconnectQuietly`).
- Pedido durante la prueba: en modo control la portada de Now Playing se ve a la mitad
  (`CASTING_COVER_SCALE`), centrada en el mismo cuadrado, así título y botones no se mueven.
  Al desvincular vuelve al tamaño completo. La portada de la pantalla Control remoto también
  quedó a la mitad (`ARTWORK_WIDTH_SHARE` 0,7 → 0,35); ahora la pantalla entera, con "Seguir en
  el teléfono", entra sin desplazar. Verificado en el teléfono.
- Arreglado durante la prueba: la notificación quedaba en "pausa" al mandar algo a la TV.
  `castQueue` pone el estado optimista "reproduciendo" y la respuesta de la TV ya no cambiaba
  nada, así que nunca se avisaba `Resumed`. Ahora `castQueue` avisa `Resumed` y la posición en
  el momento; `dumpsys media_session` muestra `PLAYING` mientras suena en la TV.
- Visto pero no causado por esto: dos ANR al arrancar el proceso justo después de instalar
  (22:05 y 23:39), con el hilo principal bloqueado mientras el sistema crea e inicia dos veces
  `RadioNotificationService`, antes de que corra el código del control remoto. Al relanzar
  arranca bien. Queda para revisar aparte.
- Con la caja real (2026-12-14): el teléfono vinculado muestra "En la TV: …" con la cola de la TV
  (20 videos) y la maneja; la TV reproduce a pantalla completa (ver la entrada del 2026-12-14).

Commit: pendiente.

## 2026-12-14 — La TV muestra solo la imagen al vincular; video más fluido

### Por qué

Probado con la caja real: al vincular el teléfono, la TV seguía en Reproduciendo ahora horizontal
(video a la izquierda, controles a la derecha), con el espectro dibujado sobre el video, y el video
se veía trabado (el audio, bien). El modo presentación solo empezaba con un `/play` o un comando;
en el modo control el teléfono muchas veces solo lee `/state` y refleja lo que ya suena en la TV,
así que la TV nunca pasaba a pantalla completa.

### Qué cambió

- **Presentación al vincular.** La primera lectura de `/state` después de un hueco de
  `LINK_GAP_MS` (un vínculo nuevo) pone la TV en modo presentación y la lleva a la imagen: video a
  pantalla completa sin controles, o el espectro si no es video. Las lecturas siguientes (cada
  segundo) no lo reinician, así que salir de la pantalla completa en la propia TV se respeta hasta
  el próximo vínculo o comando. Un vínculo nuevo la reabre aunque el modo ya estuviera activo.
- **El video no se pierde.** En modo presentación un video queda siempre a pantalla completa,
  aunque el indicador se apague un instante en un cambio de canción. El indicador
  `VideoFullscreen.active` se mantiene en sincronía en los dos sentidos, para que la portada de
  Reproduciendo ahora no cree una segunda superficie de video.
- **Sin espectro sobre el video en la TV.** En una TV la portada de Reproduciendo ahora no dibuja el
  espectro encima de un video (teléfono y carro siguen igual).
- **Video por `SurfaceView` en la TV.** El video a pantalla completa en una TV se dibuja en un
  `SurfaceView` (los cuadros van directo al hardware de pantalla) en vez del `TextureView` (que
  pasa cada cuadro por la GPU, pesado a 1080p en la caja de 32 bits). Teléfono y carro siguen con
  `TextureView`, que admite recorte y esquinas redondeadas.

### Archivos

| Archivo                               | Cambio                                                                                    |
| ------------------------------------- | ----------------------------------------------------------------------------------------- |
| `services/remote/RemoteServer.kt`     | `linkPolled()` en `GET /state`; `startPresenting(force)`                                  |
| `ui/view/nowPlaying/Body.kt`          | Video a pantalla completa mientras dura la presentación; indicador en sincronía           |
| `ui/view/nowPlaying/BodyCover.kt`     | En TV, sin espectro sobre un video                                                        |
| `ui/components/VideoSurface.kt`       | Opción `direct`: `SurfaceView` en vez de `TextureView`                                    |
| `ui/components/FullscreenVideo.kt`    | `direct` en una TV                                                                        |
| `services/radio/Radio.kt`             | `liveVideoSurfaces`: al irse la superficie activa, el video pasa a la más nueva que queda |
| `ui/view/nowPlaying/BodyCover.kt` (2) | En presentación, la portada no crea superficie de video ni espectro                       |

### Constantes

| Constante                      | Valor | Uso                                                                                           |
| ------------------------------ | ----- | --------------------------------------------------------------------------------------------- |
| `LINK_GAP_MS` (`RemoteServer`) | 10 s  | Sin lecturas de `/state` por este tiempo = el teléfono se fue; la próxima es un vínculo nuevo |

### Verificación

- Compila limpio (`assembleDebug`, APK universal para la caja de 32 bits).
- No se pudo probar en la caja (no hay acceso por adb) ni en el teléfono (estaba en uso con la TV
  real).
- Primera prueba del usuario en la TV: el video pasó solo a pantalla completa, pero quedó **congelado
  como una foto** (el audio seguía). Causa: en presentación, la pantalla completa se mostraba aunque
  `VideoFullscreen.active` todavía estuviera apagado un cuadro; en ese cuadro la portada de
  Reproduciendo ahora también creaba su `TextureView`, que llegaba después, se quedaba con el video y
  al desaparecer lo soltaba (`clearVideoSurface`), dejando al reproductor sin superficie: el
  `SurfaceView` mostraba su último cuadro. Arreglo: `Radio` recuerda todas las superficies vivas y,
  si se va la activa, pasa el video a la más nueva que queda; y en presentación la portada no crea
  superficie de video (ni corre el espectro detrás de la pantalla completa).
- Confirmado por el usuario en la caja real (2026-12-14): al vincular, la TV pasa sola al video a
  pantalla completa sin controles, y el video corre fluido.

Commit: pendiente.
