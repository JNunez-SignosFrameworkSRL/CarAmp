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

Commit: pendiente.
