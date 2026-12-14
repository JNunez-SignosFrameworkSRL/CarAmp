# Inicio del app y navegación

## 2026-12-06 — "Nothing is being played right now" al encender el carro

**Commit:** pendiente (cambios sin commitear en el working tree).
**Estado:** código corregido; **no compilado ni probado** (la máquina actual no tiene JDK / Android
SDK / NDK / adb).

### Síntoma

Al encender el radio, CarAmp a veces abre directo en Now Playing mostrando
"Nothing is being played right now", sin canción y sin forma obvia de llegar a la biblioteca.

### Causa

1. Con `openPlayerOnStartup` (activo por defecto), `Base.kt` navega a Now Playing en cuanto se
   restaura la cola anterior (`queueIndex >= 0`).
2. Al arrancar el carro, la canción restaurada puede fallar al reproducirse (lo más probable: el
   almacenamiento USB/SD todavía no está montado). En `Radio`, cada error hace
   `queue.remove(...)` y pasa a la siguiente, que también falla → la cola se vacía en cascada.
3. Con la cola vacía, `NowPlayingView` muestra `NothingPlaying` y el usuario queda atrapado ahí.

### Cambio

- `ui/view/NowPlaying.kt` — cuando no hay nada que reproducir, tras una gracia de
  `NOTHING_PLAYING_LEAVE_DELAY_MS` (1200 ms) se vuelve a Home: `popBackStack()`, o si Now Playing
  es la única pantalla, `navigate(HomeViewRoute) { popUpTo(0) }`. La gracia evita salir durante
  cambios de cola que pasan un instante por "vacío" (salto de carpeta, nueva cola); si aparece una
  canción antes, el efecto se cancela solo.

### Pendiente (no implementado)

- La cascada de errores al arrancar borra la cola guardada (se pierde "la última canción"). Posible
  mejora: tras N fallos consecutivos sin ninguna reproducción exitosa, detenerse sin vaciar la
  cola, y reintentar cuando el almacenamiento esté montado (`ACTION_MEDIA_MOUNTED`).

## 2026-12-12 — Fuentes, barra compacta, Waze, video en pantalla completa y controles flotantes

**Commit:** pendiente (cambios sin commitear en el working tree).
**Estado:** probado en parte en el teléfono (ver abajo). Pendiente probar en el carro.

Implementa la opción **A** del mockup de navegación (artefacto "source-nav", carpeta
`caramp-project/design/source-nav/`), más lo hablado para usar CarAmp junto a Waze.

### Fuentes (Local, YouTube, ...)

- El **primer botón de la barra inferior** muestra la fuente actual (borde y color de acento) y abre
  la hoja **Fuentes**: Música local, YouTube, y Radio por internet / Vimeo marcadas "Próximamente"
  (no se pueden elegir).
- El resto de la barra son las pestañas **de esa fuente**, y cada fuente recuerda su última pestaña:
  Local usa `homeTabs` / `home_last_page` como antes; YouTube tiene Buscar, Historial y Guardados
  (`youtube_last_page`). Ver [youtube.md](youtube.md).
- La **misma barra** (`SourceRail`) se usa en Home y en Now Playing. En Now Playing, tocar una
  pestaña o elegir una fuente vuelve a Home en ella; la reproducción sigue.
- El buscador de la barra superior busca en la fuente actual (Local: búsqueda de la biblioteca;
  YouTube: abre su pestaña Buscar).
- Tocar la pestaña seleccionada de Local, o deslizar la barra hacia arriba, abre el selector
  completo de pestañas, como antes.
- La "píldora" de la pestaña seleccionada se angosta cuando hay muchas pestañas en una barra
  estrecha (teléfono), así ya no se encima con las vecinas.
- Se quitaron `HomePage.YouTube`, `Core.addYouTubeTab()` y el flag `youtube_tab_added`; el límite
  de pestañas volvió a 2–8.

### Barra compacta

Cuando la ventana es más ancha que alta (pantalla dividida 50/50 en el carro, teléfono horizontal),
`isShortWindow()` hace la barra de 56 dp sin textos (normal: 80 dp con textos según el ajuste de
visibilidad de etiquetas).

### Botón Waze

Si Waze está instalado, la barra termina con un botón **Waze** que lo abre con
`FLAG_ACTIVITY_LAUNCH_ADJACENT | FLAG_ACTIVITY_NEW_TASK`: en sistemas que lo soportan se abre en
pantalla dividida junto a CarAmp; si no, se abre normal. Para que Android 11+ deje ver el paquete,
el manifest declara `<queries><package android:name="com.waze" /></queries>`.

**Waze arriba / abajo: probado y descartado.** La app no puede elegir la mitad: Android abre la
actividad "adyacente" en la segunda mitad (abajo en vertical). Se probó un ajuste "Waze arriba" que
abría Waze normal y luego volvía a abrir CarAmp con `LAUNCH_ADJACENT`; Android ignora esa bandera
cuando la app que la pide ya no está en primer plano, y CarAmp volvía a pantalla completa. Se
revirtió (sin ajuste `waze_position`). Para tener Waze arriba: intercambiar las mitades con el
divisor del sistema (doble toque o arrastre, según el sistema).

### Video en pantalla completa

- Botón de expandir en la esquina del video en Now Playing (videos locales y de YouTube).
- Botón de **pantalla completa en la barra superior** de Now Playing (vertical y horizontal),
  junto al menú ⋮: con un video abre el video en pantalla completa; si no, el último espectro en
  pantalla completa (`last_fullscreen_view`). Sirve en pantalla dividida, donde el diseño 50/50 no
  muestra portada (ni pulsación larga del espectro ni botón de expandir). Primero se puso en la fila
  inferior, pero ahí apretaba el contador de cola hasta dejarlo en un punto.
- **Cambio directo video ↔ espectro**: el video en pantalla completa tiene un botón de espectro
  (`FaIcons.GraphicEq`) que abre el último espectro; el espectro en pantalla completa, si la
  canción es un video, tiene un botón flotante de película (`FaIcons.Movie`) al lado del de ajustes
  que vuelve al video.
- Es un overlay **dentro de la ventana** (no un Dialog), igual que el espectro en pantalla completa:
  respeta el panel inferior del carro y `fullscreen_bottom_gap`.
- Tocar muestra u oculta los controles (anterior, play/pausa, siguiente, progreso); se ocultan
  solos a los 4 s mientras suena (`CONTROLS_HIDE_MS`) y quedan visibles en pausa.
- Botón **Ajustar / Llenar** (`video_scale`, `VideoScale.Fit` / `Fill`): Llenar recorta el video
  para cubrir la pantalla.
- Atrás o el botón de comprimir vuelven a Now Playing. Se cierra solo si la canción deja de ser un
  video o si se sale de Now Playing.
- Mientras está abierto, la portada de Now Playing suelta su `VideoSurface` (`VideoFullscreen.active`):
  solo una superficie a la vez.
- El botón de expandir va en la esquina del video mismo (no de la caja cuadrada de la portada):
  `VideoSurface` tiene un parámetro `overlay` que se dibuja sobre el rectángulo ajustado.
- Los botones anterior / play / siguiente se dimensionan según el ancho (`minOf(80.dp, 20 %)`),
  porque en un teléfono vertical no cabían; la barra de progreso es propia (la de Material 3 se veía
  llena con el color de pista naranja).

### Controles flotantes sobre otras apps

- Ajustes → Reproductor → **Controles flotantes** (`floating_controls`, apagado por defecto). Al
  activarlo, si falta el permiso "mostrar sobre otras apps" (`SYSTEM_ALERT_WINDOW`), abre la
  pantalla del sistema para darlo; mientras falte, el ajuste lo avisa en rojo.
- Aparecen cuando CarAmp queda **totalmente oculto** (`onStop` de la actividad) y hay música
  sonando; desaparecen al volver a CarAmp (`onStart`), al detenerse la reproducción o al vaciarse la
  cola. En pantalla dividida CarAmp sigue visible, así que no aparecen.
- Botones: abrir CarAmp, anterior, play/pausa, siguiente y cerrar (los oculta hasta la próxima vez
  que se muestre CarAmp). Se arrastran desde cualquier parte; la posición se guarda
  (`floating_controls_x` / `floating_controls_y`).
- Son Views normales en una ventana `TYPE_APPLICATION_OVERLAY` (no Compose), con el mismo factor
  de escala automático que la UI (1.2x en el carro). Íconos: drawables `fc_*.xml` generados de los
  SVG "solid" de FontAwesome.

### Archivos y valores clave

| Archivo                                  | Qué                                                                                                                                                                                                                                                                                                                       |
| ---------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `ui/view/Sources.kt`                     | `MediaSource`, `YouTubePage`, `SourceRail`, hoja de fuentes, `Waze`, `isShortWindow()`                                                                                                                                                                                                                                    |
| `ui/view/Home.kt`                        | Título, búsqueda y contenido según la fuente; usa `SourceRail`                                                                                                                                                                                                                                                            |
| `ui/view/nowPlaying/Body.kt`             | `SourceRail` en lugar de `NowPlayingHomeTabs`; aloja `FullscreenVideo`                                                                                                                                                                                                                                                    |
| `ui/view/nowPlaying/BodyCover.kt`        | Botón de expandir sobre el video; suelta la superficie en pantalla completa                                                                                                                                                                                                                                               |
| `ui/view/nowPlaying/AppBar.kt`           | `NowPlayingFullscreenButton` en `NowPlayingAppBar` y `NowPlayingLandscapeAppBar` (reciben la canción)                                                                                                                                                                                                                     |
| `ui/components/FullscreenSpectrum.kt`    | Botón flotante de película para volver al video                                                                                                                                                                                                                                                                           |
| `ui/components/FullscreenVideo.kt`       | `FullscreenVideo`, `VideoScale`, `VideoFullscreen`, `CONTROLS_HIDE_MS` 4000                                                                                                                                                                                                                                               |
| `ui/components/VideoSurface.kt`          | Parámetro `fill` (recorta para cubrir)                                                                                                                                                                                                                                                                                    |
| `services/FloatingControls.kt`           | Overlay de controles flotantes                                                                                                                                                                                                                                                                                            |
| `MainActivity.kt`                        | `onStart` / `onStop` muestran u ocultan los controles flotantes                                                                                                                                                                                                                                                           |
| `ui/view/settings/PlayerSettingsView.kt` | Interruptor de controles flotantes y pedido de permiso                                                                                                                                                                                                                                                                    |
| `services/Settings.kt`                   | `media_source`, `youtube_last_page`, `video_scale`, `floating_controls`, `floating_controls_x/y`                                                                                                                                                                                                                          |
| `AndroidManifest.xml`                    | `SYSTEM_ALERT_WINDOW`; `<queries>` para `com.waze`                                                                                                                                                                                                                                                                        |
| `cli/icons/gen-faicons.mjs`              | Rutas `FA` / `OUT_DIR` corregidas a `C:`; íconos `Sources`, `Bookmark`, `BookmarkAdded`, `Navigation`, `Fullscreen`, `FullscreenExit`, `AspectFit`, `AspectFill`, `OpenApp`, `ExpandLess`                                                                                                                                 |
| `res/drawable/fc_*.xml`                  | Íconos del overlay (previous, play, pause, next, open, close)                                                                                                                                                                                                                                                             |
| `.phrasey/schema.toml`, `i18n/*.toml`    | `LocalMedia`, `Local`, `Sources`, `History`, `Saved`, `ComingLater`, `InternetRadio`, `Vimeo`, `YouTubeHistoryEmpty`, `YouTubeSavedEmpty`, `ClearHistory`, `Waze`, `VideoFit`, `VideoFill`, `FloatingControls`, `FloatingControlsDesc`, `FloatingControlsPermission`; `SelectBetween2And9Tabs` → `SelectBetween2And8Tabs` |

### Verificación

- Teléfono (SM-S938B), 2026-12-12: barra con fuente + pestañas + Waze; hoja Fuentes (Radio y Vimeo
  "Próximamente"); cambio a YouTube con sus pestañas; la fuente y su pestaña se recuerdan al
  reiniciar; en Now Playing la barra vuelve a Home en la pestaña tocada; video en pantalla completa
  con controles que se ocultan solos; Ajustar / Llenar funciona.
- Teléfono, 2026-12-12 (segunda tanda): botón de pantalla completa en la barra superior abre el
  video; video → espectro → video con los botones nuevos; la fila inferior vuelve a mostrar "1/1".
- No probado (el USB del teléfono se desconectaba cada 30–60 s): controles flotantes, barra
  compacta en horizontal, botón Waze.

### Pendiente de verificar

- Teléfono: controles flotantes, barra compacta, botón Waze.
- Carro: barra compacta en 50/50, si `LAUNCH_ADJACENT` abre Waze al lado en su modo dual, y si el
  sistema del carro permite el overlay.

## 2026-12-12 — Textos más chicos en la hoja "Fuentes"

Los textos de la hoja de fuentes (se abre desde el botón de fuente de la barra inferior) eran
demasiado grandes y "Radio por internet" se cortaba como "Radio por...". En `SourcesSheet` /
`SourceRow` (`ui/view/Sources.kt`): el título "Fuentes" pasó de `headlineSmall` a `titleLarge`, el
nombre de cada fuente de `titleLarge` a `titleMedium` (hasta 2 líneas) y la etiqueta
"Próximamente" de `labelLarge` a `labelMedium`. Verificado en el teléfono.

Commit: d91887f.

## 2026-12-12 — Radio por internet habilitada, Vimeo eliminado

En la hoja **Fuentes**, "Radio por internet" deja de estar "Próximamente" y pasa a ser una fuente
real con sus pestañas **Explorar**, **Recientes** y **Favoritas** en la barra inferior (la pestaña
elegida se recuerda en `radio_last_page`). **Vimeo se eliminó** de la hoja y su texto (`Vimeo`) de
los 9 idiomas y de `.phrasey/schema.toml`. Detalle completo en [radio.md](radio.md).

Commit: d91887f.

## 2026-12-13 — Botón "Nav": Waze o Google Maps

**Qué cambió:** el botón "Waze" de la barra inferior se llama ahora "Nav". Con Waze y Google Maps
instalados, al tocarlo aparece un menú con las dos opciones (cada una con el ícono real de la app)
y se abre la elegida, igual que antes Waze: al lado de CarAmp en pantalla dividida donde el sistema
lo permite. Con solo una de las dos instalada, se abre directo sin menú. Sin ninguna, el botón no
aparece.

| Apps instaladas    | Al tocar "Nav"           |
| ------------------ | ------------------------ |
| Waze y Google Maps | Menú: Waze / Google Maps |
| Solo una           | La abre directo          |
| Ninguna            | El botón no se muestra   |

- `object Waze` pasó a `object NavApps` (`ui/view/Sources.kt`): `App` (`Waze` = `com.waze`,
  `GoogleMaps` = `com.google.android.apps.maps`), `installed()`, `icon()`, `open()`.
- `RailItem` acepta contenido extra (`extra`) para anclar el menú al botón.
- `AndroidManifest.xml`: `com.google.android.apps.maps` agregado a `<queries>` (sin esto Android 11+
  lo reporta como no instalado).
- Textos nuevos: `Nav`, `GoogleMaps` (9 idiomas + schema). `Waze` se sigue usando en el menú.

**Verificación:** en el teléfono (tiene las dos apps) el rail muestra "Nav" y el menú lista Waze y
Google Maps con sus íconos. No se abrió ninguna de las dos desde el menú (habría dividido la
pantalla del teléfono) ni se probó en el carro.

Commit: d91887f.

## 2026-12-13 — Menos pestañas por defecto en Música local, en otro orden

**Qué cambió:** la barra inferior de Música local traía 8 pestañas activas por defecto. Ahora trae
solo 4, en este orden: Árbol, Carpetas, Canciones, Favoritas. Sugerencias, Álbumes, Artistas y
Listas de reproducción quedan apagadas; el usuario puede volver a activarlas en el selector de
pestañas (tocar la pestaña activa, o Configuración → Inicio).

| Pestañas por defecto (antes)                                                  | Ahora                                 |
| ----------------------------------------------------------------------------- | ------------------------------------- |
| Sugerencias, Favoritas, Canciones, Carpetas, Árbol, Álbumes, Artistas, Listas | Árbol, Carpetas, Canciones, Favoritas |

- `Settings.homeTabs` (`home_tabs`): nuevo valor por defecto. El orden de la barra es el orden del
  conjunto; el selector agrega al final lo que el usuario marca.
- Solo cambia para quien nunca tocó las pestañas (el teléfono de prueba era uno de esos, así que
  ya muestra las 4 en el orden nuevo). Quien ya las había cambiado conserva su elección.
- **Arreglo relacionado** (`ui/view/Home.kt`): si la pestaña recordada (`lastHomeTab`) queda
  apagada, Inicio la seguía mostrando sin ninguna pestaña marcada (pasó con "Listas de
  reproducción"). Ahora vuelve a Canciones, o a la primera pestaña activa si Canciones está apagada.

**Verificación:** en el teléfono, la barra muestra Árbol, Carpetas, Canciones, Favoritas y, con la
pestaña recordada apagada, Inicio pasó solo a Canciones. En el teléfono los nombres largos se
cortan ("Carpet…", "Cancio…"); en el carro hay más ancho. No se probó en el carro.

Commit: d91887f.

## 2026-12-13 — Nombres de las pestañas sin "…" en el teléfono

**Qué cambió:** en el teléfono los nombres de la barra inferior se cortaban ("Carpet…", "Cancio…",
"Favorit…"). Ahora cada nombre calcula cuánto tiene que achicarse para caber en una línea (de 100 %
hasta 60 % de `labelSmall`, en pasos de 5 %) y todos usan el tamaño del que más necesita, así se
ven completos y del mismo tamaño. Si alguno no cabe ni al 60 %, recién ahí se corta con "…".

- Se mide en negrita (la forma más ancha), así seleccionar una pestaña no cambia el tamaño.
- Los valores se recalculan al cambiar de fuente, de pestañas o de ancho de ventana.
- Archivo: `ui/view/Sources.kt` (`RailItem`: `labelScale`, `onLabelFit`; `SourceRail`:
  `labelFits`; `railLabelFit`, `RAIL_LABEL_MIN_SCALE = 0.6`, `RAIL_LABEL_STEP = 0.05`). Aplica a
  las pestañas de las tres fuentes y a "Nav"; el botón de fuente ("Local") no cambia.

**Verificación:** en el teléfono, Música local muestra "Arbol", "Carpetas", "Canciones",
"Favoritas" y "Nav" completos y del mismo tamaño. En el carro, con más ancho, quedan al 100 %
(no probado allí).

Commit: d91887f.

## 2026-12-13 — Fuente SoundCloud

La hoja **Fuentes** tiene una entrada nueva, **SoundCloud** (entre YouTube y Radio por internet,
ícono `FaIcons.CloudMusic`). Con ella elegida, la barra inferior muestra las mismas pestañas que
YouTube (Buscar / Historial / Favoritos), con su propia pestaña recordada
(`Settings.lastSoundCloudTab`, clave `soundcloud_last_page`). En `Home.kt` el contenido animado se
identifica por el par (fuente, pestaña), porque YouTube y SoundCloud comparten los valores de
`YouTubePage`; la lupa de la barra superior lleva a Buscar de SoundCloud.

- Archivos: `ui/view/Sources.kt` (`MediaSource.SoundCloud`, pestañas en `SourceRail`),
  `ui/view/Home.kt`, `services/Settings.kt`.
- Detalle de la fuente en [soundcloud.md](soundcloud.md).

Commit: pendiente.

## 2026-12-13 — Ajuste "Navegación" (mostrar Nav y elegir app)

Nueva pantalla **Configuración → Navegación**, justo después de Control remoto:

- **Mostrar el botón Nav en la pantalla principal** (`Settings.navButton`, clave `nav_button`,
  por defecto activado). Apagado, Nav desaparece de la barra inferior y las pestañas se reparten el
  espacio.
- **Apps de navegación**: un interruptor por cada app instalada (Waze, Google Maps), con el ícono
  real de la app (`Settings.navApps`, clave `nav_apps`, `EnumSetEntry` de `NavApps.App`, por
  defecto ambas). Con una sola activada, Nav la abre directo; con ambas, muestra el menú de
  siempre. Si no hay ninguna instalada se muestra un aviso en lugar de la lista.
- No se puede apagar la última app activada que esté instalada (el interruptor no cambia), así Nav
  nunca queda sin destino.
- En `SourceRail` la lista es `instaladas ∩ elegidas`; si la intersección queda vacía (por ejemplo,
  se desinstaló la elegida) se usan todas las instaladas.

| Archivo                                      | Cambio                                                                      |
| -------------------------------------------- | --------------------------------------------------------------------------- |
| `services/Settings.kt`                       | `navButton`, `navApps`                                                      |
| `ui/view/settings/NavigationSettingsView.kt` | Pantalla nueva (`NavigationSettingsViewRoute`)                              |
| `ui/view/Settings.kt`                        | Entrada "Navegación" después de Control remoto                              |
| `ui/view/Base.kt`                            | Registro de la ruta                                                         |
| `ui/view/Sources.kt`                         | Filtra las apps de Nav según los ajustes; oculta Nav                        |
| `i18n/*.toml`, `.phrasey/schema.toml`        | `Navigation`, `NavShowButton`, `NavApps`, `NavAppsHint`, `NavNoneInstalled` |

**Verificación (teléfono):** la pantalla muestra Waze y Google Maps con sus íconos; apagar Waze
funciona y apagar luego Google Maps se rechaza; apagar "Mostrar" quita Nav de la barra y
encenderlo lo vuelve a poner. No se tocó Nav con una sola app para no abrir Maps en el teléfono;
falta confirmarlo en el carro.

Commit: pendiente.
