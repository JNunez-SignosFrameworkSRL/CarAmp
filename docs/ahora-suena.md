# Now Playing: título, tamaños, video y botones

## 2026-12-12 — El título se achica para caber en 2 líneas + slider de tamaño

### Síntoma

En el carro, los títulos largos (sobre todo de YouTube, p. ej. "AQUI ESTOY - LUIS MIGUEL DEL
AMARGUE (INTRO ACAPELLA / REMASTERIZADO) PARA CHIPEO") ocupaban 3 líneas en letra grande
(`headlineSmall` en negrita, `maxLines = 3`) y le quitaban espacio a la carátula / espectro.

### Cambio

- **Se achica para caber.** El título usa el tamaño de siempre si cabe en 2 líneas. Si no, la letra
  baja en pasos de 5 % hasta que quepa, sin bajar del 70 % (para que siga siendo legible
  manejando). Si ni así cabe, se corta con "…".
- **Slider "Tamaño del título"** en Ajustes → Apariencia → "Tamaños de texto e interfaz", junto a
  los de letra, contenido y botones. Fija el tamaño base del título (×0.5 a ×3, en pasos de 0.25);
  el ajuste automático se aplica encima. "Restablecer" también lo vuelve a ×1.
- De paso, los rótulos de los 3 sliders que ya existían (estaban en inglés fijo) ahora salen de
  i18n.

Compose 1.7.5 no trae auto-tamaño de texto (`TextAutoSize` llegó en 1.8), así que
`ShrinkToFitText` mide cada tamaño candidato con un `TextMeasurer` dentro de un
`BoxWithConstraints` y se queda con el primero que no desborda. El cálculo se recuerda por título,
estilo y ancho disponible.

### Archivos y valores clave

| Valor / archivo                                                 | Dónde                                        | Qué controla                                               |
| --------------------------------------------------------------- | -------------------------------------------- | ---------------------------------------------------------- |
| `ShrinkToFitText`, `scaledBy`                                   | `ui/components/ShrinkToFitText.kt`           | Texto que se achica para caber                             |
| `SHRINK_STEP`                                                   | `ui/components/ShrinkToFitText.kt`           | Paso de reducción (0.05 = 5 %)                             |
| `TITLE_MAX_LINES`                                               | `ui/view/nowPlaying/BodyContent.kt`          | Líneas máximas del título (2)                              |
| `TITLE_MIN_SCALE`                                               | `ui/view/nowPlaying/BodyContent.kt`          | Tamaño mínimo al achicar (0.7 = 70 %)                      |
| `nowPlayingTitleScale`                                          | `services/Settings.kt`                       | Tamaño base del título (pref `now_playing_title_scale`, 1) |
| Slider                                                          | `ui/view/settings/AppearanceSettingsView.kt` | Diálogo "Tamaños de texto e interfaz"                      |
| `SizeFont`, `SizeContent`, `SizeButtons`, `SizeNowPlayingTitle` | `i18n/*.toml`, `.phrasey/schema.toml`        | Rótulos de los sliders                                     |

### Verificación

- Compila y se instaló en el teléfono, pero el teléfono estaba bloqueado con PIN y no se pudo ver
  la pantalla. **Pendiente:** ver un título largo de YouTube en el carro (debe quedar en 2 líneas
  más chicas) y probar el slider.

Commit: d91887f.

## 2026-12-12 — Video a todo el ancho y botones rectangulares opcionales

### Síntoma

En el carro el área de la imagen era siempre un cuadrado (lado = el menor entre el ancho y el alto
libres). En la pantalla vertical el límite es el alto, así que el cuadrado medía ~585 px de 1080 de
ancho, y un video 16:9 se veía dentro de él con ese mismo ancho (~585 × 330). Además el botón de
play, el más alto, fija la altura de la fila de controles y le quita alto a la imagen.

### Cambio

- **Video a todo el ancho (B).** Si se está mostrando un video, la caja ya no es cuadrada: tiene la
  proporción del video (la que reporta el reproductor; 16:9 mientras no se sabe) y ocupa todo el
  ancho, con el alto limitado al disponible. En el carro pasa de ~585 × 330 a ~1000 × 565 px, en el
  mismo alto que ya usaba el cuadrado. Se mete 28dp más de cada lado para no quedar debajo de las
  barras de volumen / brillo (solo si alguna está activada). La carátula de audio sigue cuadrada.
- **Formato de los botones (A).** Ajustes → Now Playing → "Formato de los Botones": Circular (como
  antes, predeterminado) o Rectangular (más bajos). Los rectángulos conservan las
  proporciones: play el más alto, anterior/siguiente más bajos, carpeta anterior/siguiente los más
  bajos; miden el 70 % del alto de su círculo. En la fila tradicional se reparten todo el ancho con
  pesos iguales a los diámetros de los círculos (44 : 58 : 82), así que son más anchos y más fáciles
  de tocar. El play pierde ~25dp × "Tamaño de botones" de alto, que pasan a la imagen / video. El
  ícono no pasa del 70 % del alto del botón.

### Archivos y valores clave

| Valor / archivo                                              | Dónde                                        | Qué controla                                           |
| ------------------------------------------------------------ | -------------------------------------------- | ------------------------------------------------------ |
| `DEFAULT_VIDEO_ASPECT`                                       | `ui/view/nowPlaying/BodyCover.kt`            | Proporción del video mientras no se conoce (16:9)      |
| `VIDEO_EDGE_BAR_INSET`                                       | `ui/view/nowPlaying/BodyCover.kt`            | Margen extra para no tapar las barras laterales (28dp) |
| `NowPlayingButtonShape`                                      | `ui/view/NowPlaying.kt`                      | `Circle` / `RoundedRect`                               |
| `nowPlayingButtonShape`                                      | `services/Settings.kt`                       | Pref `now_playing_button_shape` (por defecto `Circle`) |
| `RECT_HEIGHT_RATIO`                                          | `ui/view/nowPlaying/BodyContent.kt`          | Alto del rectángulo vs. su círculo (0.7)               |
| `RECT_MIN_WIDTH_RATIO`                                       | `ui/view/nowPlaying/BodyContent.kt`          | Ancho mínimo = alto × 1.4 (layouts compactos)          |
| `RECT_CORNER_PERCENT`                                        | `ui/view/nowPlaying/BodyContent.kt`          | Redondeo de esquinas (30 % del alto)                   |
| `RECT_ICON_MAX_RATIO`                                        | `ui/view/nowPlaying/BodyContent.kt`          | Ícono ≤ alto × 0.7                                     |
| `RectControlsGap`                                            | `ui/view/nowPlaying/BodyContent.kt`          | Separación entre rectángulos (10dp)                    |
| Selector                                                     | `ui/view/settings/NowPlayingSettingsView.kt` | Opción "Formato de los Botones"                        |
| `ButtonShape`, `ButtonShapeCircle`, `ButtonShapeRoundedRect` | `i18n/*.toml`, `.phrasey/schema.toml`        | Textos del selector                                    |

### Verificación

- Compila y se instaló en el teléfono, que estaba bloqueado con PIN: no se vio en pantalla.
  **Pendiente (carro):** un video debe verse a casi todo el ancho sin tapar las barras; con
  "Rectangular" la fila de botones debe ser más baja, con las 3 alturas distintas, y la
  imagen más grande.

Commit: d91887f.

Ajuste posterior (mismo día): los textos pasaron a "Formato de los Botones" con las opciones
"Circular" / "Rectangular" (y equivalentes en los otros 8 idiomas; en inglés "Button format").

Ajuste posterior (mismo día): el usuario buscó el tamaño del título en Ajustes → Now Playing y no
estaba (solo en Apariencia → "Tamaños de texto e interfaz"). Se agregó ahí también una opción
"Tamaño del título" (`SettingsSliderTile` en `ui/view/settings/NowPlayingSettingsView.kt`, debajo
de "Formato de los Botones"), con pasos de 0.05 entre ×0.5 y ×3 y botón Restablecer. Es el mismo
ajuste `nowPlayingTitleScale`; los dos lugares se mantienen sincronizados. Verificado en el
teléfono: la opción aparece con "×1.00", y la fila de botones rectangulares se ve con las 3 alturas.

## 2026-12-12 — Botón de pantalla completa repetido sobre el video

Con un video sonando aparecían dos botones de pantalla completa: el de la barra superior y otro
redondo en la esquina superior derecha del video. Se quitó el del video
(`NowPlayingArtworkImage` en `ui/view/nowPlaying/BodyCover.kt`, ya no le pasa `overlay` a
`VideoSurface`); el de la barra superior (`NowPlayingFullscreenButton`) ya abre el video a
pantalla completa. Verificado en el teléfono: con un video de YouTube solo queda el de la barra.

Commit: d91887f.

## 2026-12-12 — Barras de volumen / brillo alineadas y márgenes para título y botones

### Síntoma

Las barras laterales (volumen a la izquierda, brillo a la derecha) iban centradas al 60 % del alto,
sin relación con el resto: tapaban las primeras letras del título y del artista, se cruzaban con
los botones y con la barra de progreso.

### Cambio

- **Arriba:** en Now Playing normal (vertical) las barras empiezan al nivel del borde superior de
  la carátula / video (o del cuadro de letras si están en lugar de la carátula).
- **Abajo:** terminan, con su etiqueta de %, 8dp por encima de la barra de progreso de la canción.
- **Márgenes:** el título / artista y los 5 botones (también los layouts compactos) usan un margen
  lateral de 54dp del lado donde hay una barra activa (6dp de margen + 40dp de barra + 8dp de
  separación), así que quedan siempre entre las dos barras. Sin barra de ese lado, 20dp como antes.
  La barra de progreso sigue a todo el ancho porque las barras ya terminan antes.
- En pantalla completa (espectro / video), en horizontal, o si falta alguna referencia, las barras
  vuelven a la posición de antes (centradas al 60 %). En horizontal lado a lado, los controles solo
  dejan margen a la derecha (la barra de volumen queda sobre la mitad de la carátula).

Cómo funciona: Now Playing publica en `EdgeBarsAnchor` (`ui/components/BrightnessBar.kt`) la
posición en la ventana del borde superior de la carátula (`BodyCover.kt`) y del borde superior de
la barra de progreso (`NowPlayingSeekBar` en `BodyContent.kt`), con `onGloballyPositioned`.
`BrightnessHost` convierte esas posiciones a su propio sistema de coordenadas y coloca las barras
con `offset` + `height`. Al salir de Now Playing se limpian. Los márgenes salen de
`LocalNowPlayingSideInsets` (`Body.kt`), calculado según orientación y qué barras están activas.

### Archivos y valores clave

| Valor / archivo             | Dónde                            | Qué controla                                                    |
| --------------------------- | -------------------------------- | --------------------------------------------------------------- |
| `EdgeBarsAnchor`            | `ui/components/BrightnessBar.kt` | Arriba (carátula) y abajo (barra de progreso), px de ventana    |
| `EDGE_BAR_CLEARANCE`        | `ui/components/BrightnessBar.kt` | Margen lateral con barra activa (54dp)                          |
| `EDGE_BARS_BOTTOM_GAP`      | `ui/components/BrightnessBar.kt` | Separación sobre la barra de progreso (8dp)                     |
| `EDGE_BARS_MIN_HEIGHT`      | `ui/components/BrightnessBar.kt` | Alto mínimo; por debajo, posición de antes (120dp)              |
| `LocalNowPlayingSideInsets` | `ui/view/nowPlaying/Body.kt`     | Márgenes izquierdo / derecho de título y botones                |
| Anclas                      | `BodyCover.kt`, `BodyContent.kt` | `onGloballyPositioned` de carátula / letras y barra de progreso |

### Verificación

- Teléfono: las barras empiezan a la altura de la carátula, terminan (con el %) justo encima de la
  barra de progreso, y el título, el artista y los 5 botones quedan entre ellas sin taparse.
  Pendiente: verlo en el carro.

Commit: d91887f.

Ajuste posterior (mismo día), a pedido del usuario:

- **Menos margen.** `EDGE_BAR_CLEARANCE` bajó de 54dp a 38dp: ahora solo deja libre la pista
  (6dp de margen + 16dp hasta la pista de 8dp centrada en la columna de 40dp = 30dp, + 8dp). La
  rayita que marca el nivel (30dp de ancho) puede pisar un poco el título y los botones, a
  propósito.
- **Arriba, debajo de la barra superior.** El ancla de arriba ya no es la carátula: es el borde
  superior de la columna de contenido en vertical (justo debajo de la fila "Reproduciendo ahora"),
  más `EDGE_BARS_TOP_GAP` (8dp). Así las barras no se mueven al cambiar de canción. Se quitaron
  las anclas de `BodyCover.kt`; la nueva está en `Body.kt`.
- **Video alineado.** `VIDEO_EDGE_BAR_INSET` ahora es `EDGE_BAR_CLEARANCE - defaultHorizontalPadding`
  (18dp), así el video a todo el ancho queda alineado con el título y los botones.

Verificado en el teléfono con un video de YouTube.

## 2026-12-12 — Botones de carpeta según la fuente que suena

Los botones de carpeta anterior / siguiente ya no saltan siempre a la biblioteca local: con una
emisora cambian de género y con YouTube quedan atenuados (alfa `DISABLED_BUTTON_ALPHA = 0.35f`) y
deshabilitados (`NowPlayingControlButton(enabled)` en `ui/view/nowPlaying/BodyContent.kt`). Detalle
completo en `radio.md` → "Anterior/siguiente y carpeta siguen a la fuente que suena".

Commit: d91887f.

## 2026-12-13 — Título y artista en una línea con desplazamiento

**Qué cambió:** en Ahora suena, el título ya no se achica para caber en 2 líneas. Ahora ocupa una
sola línea con el tamaño que eligió el usuario y, si es más ancho que el espacio, se desplaza
(marquee) igual que en las listas de canciones. Los artistas también quedan en una sola línea que
se desplaza, y cada nombre sigue abriendo su artista al tocarlo. En radio, el texto "al aire"
(ICY) usa el mismo desplazamiento. Reemplaza la sección del 2026-12-12 "El título se achica para
caber en 2 líneas": el slider de tamaño del título se mantiene.

| Elemento              | Antes                                    | Ahora                             |
| --------------------- | ---------------------------------------- | --------------------------------- |
| Título                | `ShrinkToFitText`, 2 líneas, mínimo 70 % | `MarqueeText`, 1 línea            |
| Artistas              | `FlowRow`, hasta 2 líneas cada uno       | `Row` con `basicMarquee`, 1 línea |
| Texto al aire (radio) | 2 líneas con "…"                         | `MarqueeText`, 1 línea            |

- Archivo: `ui/view/nowPlaying/BodyContent.kt`. Se quitaron `TITLE_MAX_LINES` y
  `TITLE_MIN_SCALE`; se agregó `MARQUEE_DELAY_MS` (1500 ms, igual que `MarqueeText`).
- `ShrinkToFitText.kt` se conserva porque `scaledBy` se sigue usando.

**Verificación:** en el teléfono, un título que cabe ("TO THE SUN (EXTENDED MIX) - MDMK") queda
fijo en una línea. El desplazamiento de un título largo no se vio en esta pantalla (es el mismo
`MarqueeText` ya probado en las listas de YouTube).

Commit: d91887f.

## 2026-12-13 — Botón rápido de video y cabecera en una línea

**Qué cambió:** el interruptor "Video visualization" estaba escondido en el menú ⋮ de abajo. Ahora
hay un botón en la barra superior de Ahora suena, entre el de TV y el de pantalla completa. Solo
aparece cuando lo que suena es un video (archivo de video o YouTube). Un toque apaga o enciende el
video; el audio sigue sonando.

| Estado    | Ícono                         | Qué se ve                                        |
| --------- | ----------------------------- | ------------------------------------------------ |
| Video on  | `FaIcons.Movie`, color acento | La imagen del video                              |
| Video off | `FaIcons.MovieOff` (tachado)  | Imagen fija: carátula, o la miniatura de YouTube |

- Es el mismo ajuste `showVideo` (`show_video`) del menú ⋮, que se mantiene allí.
- Ícono nuevo `MovieOff` (`film-slash`) en el `MAP` de `cli/icons/gen-faicons.mjs`.
- Con el video apagado, la miniatura de YouTube (16:9) se muestra entera (`ContentScale.Fit`);
  antes `Crop` le cortaba los lados en el cuadrado. Las carátulas locales siguen con `Crop`.
- Con un ícono más, "Reproduciendo ahora" se partía a mitad de palabra ("Reproduci / endo
  ahora"). Ahora es una sola línea con `MarqueeText` que se desplaza si no cabe (en el carro, más
  ancho, cabe fijo).
- Archivos: `ui/view/nowPlaying/AppBar.kt` (`NowPlayingVideoButton`, título),
  `ui/view/nowPlaying/BodyCover.kt` (escala de la miniatura).
- Con el video apagado, YouTube todavía descarga la pista de video aunque no la muestre.

**Verificación:** en el teléfono, con un video de YouTube, el botón aparece tachado con el video
apagado (se ve la miniatura) y en color con el video encendido (se ve el video). La cabecera queda
en una línea y se desplaza. No se vio en pantalla la miniatura entera con el video apagado.

Commit: d91887f.

## 2026-12-13 — Botón de visualización en ciclo y menú desplegable ⋮

**Qué cambió:** reemplaza el botón de video on/off de la sección anterior.

- **Botón de visualización (barra superior):** cada toque pasa al modo siguiente. Con un video
  (archivo de video o YouTube): Video → Espectro → Video + espectro → Solo imagen → Video. Con una
  canción sin video: Espectro ↔ Solo imagen. El audio sigue sonando en todos los modos.
- **El botón de TV salió de la barra superior** (se usa poco) y pasó al menú ⋮. El ⋮ se pinta del
  color de acento mientras el teléfono está vinculado a una TV, para que siga a la vista.
- **El ⋮ de arriba ahora es un menú desplegable** (antes abría directo la hoja de opciones):
  "Reproducir en TV", "Visualización" con los modos por nombre (marca ✓ en el actual), "Más
  opciones" (la hoja de opciones de siempre) y "Configuración". El ⋮ de la fila de abajo sigue
  abriendo la hoja de opciones.

| Modo             | `showVideo` | `nowPlayingSpectrum` | Ícono                                |
| ---------------- | ----------- | -------------------- | ------------------------------------ |
| Video            | true        | false                | `Movie` (acento)                     |
| Espectro         | false       | true                 | `GraphicEq` (acento)                 |
| Video + espectro | true        | true                 | `Movie` con `GraphicEq` chico encima |
| Solo imagen      | false       | false                | `Image` (sin color)                  |

- Los modos son los dos ajustes que ya existían (`show_video`, `now_playing_spectrum`) vistos como
  una sola elección, así que también siguen los interruptores de la hoja de opciones. En una
  canción sin video solo cambia `nowPlayingSpectrum`; `showVideo` queda como estaba.
- Archivo: `ui/view/nowPlaying/AppBar.kt` (`NowPlayingVisualization`,
  `NowPlayingVisualizationButton`, `NowPlayingMoreMenu`). Se quitaron `NowPlayingRemoteButton` y
  `NowPlayingVideoButton`.
- Textos nuevos: `Visualization`, `VisualizationVideo`, `VisualizationSpectrum`,
  `VisualizationBoth`, `VisualizationNone`, `PlayOnTv`, `MoreOptions` (9 idiomas + schema).

**Verificación:** en el teléfono, con un video de YouTube, el botón recorrió los 4 modos y volvió a
Video (Espectro mostró la miniatura entera con el espectro encima; Solo imagen, la miniatura sola).
El menú ⋮ se abre con las opciones y la marca en el modo actual. No se probó con una canción local
sin video ni en el carro.

Commit: d91887f.

## 2026-12-13 — Barras de volumen y brillo casi invisibles en reposo

**Qué cambió:** las barras laterales de volumen y brillo se desvanecían solo en el espectro / video
a pantalla completa (al 30 %). Ahora también se desvanecen en la vista normal de Ahora suena, y
quedan casi invisibles: a los 10 s sin tocar la pantalla bajan al 20 % en 0.4 s. Cualquier toque
las vuelve a mostrar enteras, y mientras hay un dedo en la pantalla no se desvanecen. Primera
versión: 3 s y 15 %; se cambió a 10 s y 20 % porque 3 s era muy poco.

| Constante              | Antes                  | Ahora                    |
| ---------------------- | ---------------------- | ------------------------ |
| `EDGE_BARS_IDLE_MS`    | 3000 (solo fullscreen) | 10000 (todas las vistas) |
| `EDGE_BARS_IDLE_ALPHA` | 0.3                    | 0.2                      |
| `EDGE_BARS_FADE_MS`    | 400                    | 400                      |

- Archivo: `BrightnessHost` en `ui/components/BrightnessBar.kt`.
- El 20 % y los 10 s también aplican a pantalla completa (antes 30 % y 3 s). Con una TV o
  mientras el teléfono presenta en la TV, las barras siguen ocultas del todo.

**Verificación:** en el teléfono, a los 7 s de abrir Ahora suena las barras siguen enteras y a los
13 s ya están al 20 %. No se probó en el carro.

Commit: d91887f.

## 2026-12-15 — El menú ⋮ de Reproduciendo respeta la escala de la interfaz

### Problema

El menú de tres puntos de Reproduciendo (Reproducir en la TV, Visualización, …) salía con letra y
tamaño normales, sin la escala de la app (tamaño de letra / contenido del usuario más el factor
automático por pantalla). Lo mismo el menú del botón **Nav** del riel (Waze / Google Maps).

### Causa

Un `DropdownMenu` se abre en su propia ventana (popup), que no hereda la densidad escalada de la app.
El menú ⋮ de Inicio ya usaba `ScaledDropdownMenu` (`ui/components/ScaledDropdownMenu.kt`), que vuelve
a aplicar la escala con `ProvideScaledDensity`; estos dos seguían con el `DropdownMenu` de Material.

### Cambio

| Archivo                        | Menú               | Cambio                                |
| ------------------------------ | ------------------ | ------------------------------------- |
| `ui/view/nowPlaying/AppBar.kt` | ⋮ de Reproduciendo | `DropdownMenu` → `ScaledDropdownMenu` |
| `ui/view/Sources.kt`           | Botón Nav del riel | `DropdownMenu` → `ScaledDropdownMenu` |

Ya no queda ningún `DropdownMenu` directo en la app: todo menú desplegable nuevo debe usar
`ScaledDropdownMenu`.

### Verificación

- Compila (`26.1215.2358`). Pendiente: verlo en el teléfono (no estaba conectado).

Commit: 0da66fd.

## 2026-12-16 — Brillo automático por horario

### Pedido (lista de pendientes)

"El nivel de brillo se gradúa manualmente; quisiera que sea automático: a las 4 de la tarde baje a
70 %, a las 7 de la noche a 30 % y a las 7 de la mañana vuelva a 100 %."

### Cómo funciona

- Configuración → Reproduciendo, debajo de "Control de brillo": interruptor **Brillo automático por
  horario**. Encendido, muestra una fila por horario ("16:00 → 70%", tocar para cambiar la hora o el
  nivel, o borrarlo) y **Agregar horario**. Valores por defecto: 07:00 → 100 %, 16:00 → 70 %,
  19:00 → 30 %.
- El diálogo usa el `TimeInput` de Material 3 (24 h) y un deslizador de 5 % a 100 % en pasos de 5.
- A cada hora el brillo se fija **una vez**, igual que la barra de brillo: modo App = nivel propio de la
  app (`appBrightness`); modo Pantalla = brillo del sistema, solo si ya se dio el permiso
  `WRITE_SETTINGS` (si no, no hace nada). Entre medio se puede mover a mano y queda así hasta el
  próximo horario.
- "Una vez" sobrevive a reinicios: se guarda la última ocurrencia aplicada (fecha + hora + nivel) en
  `brightness_schedule_applied`, así abrir la app no deshace un ajuste manual. Encender el interruptor
  o editar el nivel del horario vigente lo aplica en el momento.
- **Botón "Auto"**: con el horario encendido, si el brillo no coincide con el que el horario pide
  para esta hora (porque se movió a mano), aparece un botón **Auto** debajo del % de la barra de
  brillo. Al tocarlo vuelve al nivel del horario vigente (por ejemplo a las 22:00 con 100 % puesto a
  mano, vuelve a 30 %) y desaparece. En modo Pantalla sin el permiso abre la pantalla para darlo.
  Tolera ±1 % por el redondeo 0..255 del brillo del sistema. `BrightnessSchedule.target` expone el
  nivel vigente y `applyNow()` lo aplica aunque ya se hubiera aplicado. Cadena nueva:
  `BrightnessAuto`.
- El reloj se revisa cada 30 s (un `delay()` largo se detiene con el equipo dormido); si la app no
  estaba corriendo a la hora, se aplica al abrirla. Antes del primer horario del día rige el último del
  día anterior.

### Archivos

| Archivo                                      | Cambio                                                                            |
| -------------------------------------------- | --------------------------------------------------------------------------------- |
| `services/BrightnessSchedule.kt`             | Nuevo: horarios, cálculo del vigente, aplicación una vez por ocurrencia           |
| `ui/components/BrightnessScheduleDialog.kt`  | Nuevo: interruptor, filas, "Agregar horario" y diálogo hora + nivel               |
| `ui/components/BrightnessBar.kt`             | `writeSystemBrightness()` compartida; botón "Auto" debajo del %                   |
| `ui/view/settings/NowPlayingSettingsView.kt` | Las filas debajo de "Control de brillo"                                           |
| `services/Settings.kt`                       | `brightness_schedule`, `brightness_schedule_slots`, `brightness_schedule_applied` |
| `Core.kt`                                    | `brightnessSchedule`, arranca en `onCoreReady`                                    |
| `i18n/*.toml`, `.phrasey/schema.toml`        | `BrightnessSchedule*` y `Save` (reemplaza `PendingFixesSave`)                     |

### Verificación

- Compila (`:app:compileReleaseKotlin`). Pendiente: probarlo después de publicar.

Publicado en 26.1216.0124. Commit: 22ea092.


## 2026-12-21 — Volumen bajo al iniciar y cambio gradual en la barra

### Pedido (lista de pendientes)

- Al encender la app (o el auto) la música debe empezar con un volumen bajo configurable.
- Al tocar un punto lejano de la barra de volumen, el volumen debe cambiar de a poco, no de golpe.

### Cambio

- `services/StartVolume.kt` (nuevo): al iniciar la app, y cuando la pantalla se enciende tras estar
  apagada al menos `MIN_OFF_MS` = 10 min (el equipo del auto suele dormir en vez de cerrar la app),
  baja el volumen a `startVolume` si está más alto. Nunca lo sube; no actúa en modo control (TV).
  Escucha `ACTION_SCREEN_ON/OFF` con un receptor registrado en código.
- `Settings`: `startVolumeEnabled` ("start_volume_enabled", activado) y `startVolume`
  ("start_volume", 0.3). Mosaicos en Configuración → Reproductor (`PlayerSettingsView`), con el nivel
  en pasos de 5%. Textos `StartVolume` y `StartVolumeDesc` en los 9 idiomas.
- `VolumeBar`: un toque desliza el volumen hasta el punto en `VOLUME_RAMP_MS` = 500 ms
  (`Animatable`); arrastrar sigue siendo inmediato y corta un deslizamiento en curso. En modo control
  (TV) el toque sigue siendo inmediato, para no mandar un comando por paso.

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1221.2223.

Commit: 22ea092.

## 2026-12-21 — "Añadir a la cola" va antes de lo que sigue solo

### Pedido

Al tocar una canción se cargan también las que le siguen en la lista (por ejemplo 20). "Añadir a la
cola" ponía la canción en el lugar 21; debe ser la 2, y las otras correrse.

### Cambio

- `RadioQueue.enqueue`: inserta después de la actual y de las ya agregadas por el usuario
  (`queuedStart` / `queuedEnd`), en el orden en que se agregaron. La usan todos los "Añadir a la cola".
- "Reproducir a continuación" sigue yendo justo después de la actual, antes de las agregadas.
- Mezclar no toca las agregadas: siguen siendo las próximas. Se recuerdan al reiniciar la app
  (sexto campo de `previous_song_queue`).
- Tocar una canción (`RadioShorty.playSong`) la pone justo después de la actual y la reproduce ya; el
  resto de la cola queda igual. Si ya estaba en la cola, se mueve en vez de repetirse. Con la cola vacía
  carga también la lista donde se tocó. Los ▶ de lista, álbum o carpeta y "Mezclar" siguen reemplazando
  la cola, y las emisoras de radio no se mezclan con canciones.
- Corregido en `remove(indices)`: restaba un desplazamiento de más y, al quitar varias canciones ya
  reproducidas, quitaba otras. Con mezcla activa, quitar una canción quitaba otra del orden original.

### Verificación

Compila. Publicado en 26.1221.2223.

Commit: 22ea092.

## 2026-12-21 — Reordenar canciones arrastrando (cola y listas)

- Mantener presionada una canción (vibra) y arrastrarla. Cerca del borde la lista se desplaza sola.
- `ui/components/SongRows.kt` (nuevo): `SongRows` lleva el orden en pantalla mientras se arrastra y
  `DraggableSongRow` envuelve cada fila. Usa la biblioteca `sh.calvin.reorderable` 2.4.3 (Apache 2.0).
- Cola: `RadioQueue.move` mueve la canción sin cortar la que suena. Si se suelta entre las agregadas por
  el usuario, o justo después de la actual, cuenta como agregada.
- Listas: `SongList(onReorder)` guarda el orden nuevo; solo con el orden "Personalizado" y en listas
  propias (no en archivos m3u importados).

### Verificación

Compila. Publicado en 26.1221.2223.

Commit: 22ea092.

## 2026-12-21 — La cola se conserva al reiniciar la app

Las canciones de YouTube / SoundCloud de la cola que no estaban en Historial, Favoritos, listas o
sugerencias se perdían al reiniciar, porque sus datos no se guardaban.

- `NewPipeSource.keepQueue` guarda los datos de la cola en `<fuente>_queue.json`; `Stations.keepQueue` hace lo mismo con
  las emisoras (`radio_queue.json`).
- `Radio.saveQueueSoon` guarda la cola 1 s después de cada cambio (antes solo al pasar a segundo plano).
- El botón de vaciar en Cola también borra la copia guardada.

Commit: 22ea092.

## 2026-12-21 — Botón Cola en el mini reproductor y aviso al agregar

- `NowPlayingBottomBar`: botón a la derecha (mismo icono que en Reproduciendo) que abre la cola.
- `ui/components/QueueAddedMessage.kt` (nuevo, montado en `Base.kt`): aviso "Añadida a la cola" con
  "Ver cola", arriba para no tapar el mini reproductor ni la barra. Lo dispara `RadioQueue.enqueued`,
  así que sale desde cualquier página. Textos `AddedToQueue`, `XAddedToQueue` y `ViewQueue`.

### Verificación

Compila. Publicado en 26.1221.2223.

Commit: 22ea092.

## 2026-12-21 — Cola: limpiar solo las canciones marcadas

Antes, al marcar canciones aparecía un botón de borrar en lugar de guardar, y el de limpiar vaciaba todo.

- `ui/view/Queue.kt`: fila "Seleccionar todas" arriba (muestra cuántas hay marcadas). El botón de borrar (papelera)
  quita solo las marcadas; con todas marcadas vacía la cola, y sin ninguna está deshabilitado. Guardar
  queda siempre visible. La selección va por fila (`SongRow.key`), no por posición.
- `RadioQueue.remove`: si se quita la canción actual sigue la siguiente; si no hay siguiente, queda en
  pausa en la última. En pausa ya no empieza a sonar. Textos `SelectAll` y `XSelected`.

Commit: 22ea092.

## 2026-12-21 — Tiempo configurable del cambio de volumen al tocar

Los 500 ms fijos de `VOLUME_RAMP_MS` eran muy rápidos. Ahora los da `Settings.volumeTapDuration`
(`volume_tap_duration`, 2 s de fábrica), a ritmo parejo (`LinearEasing`). Se cambia en Configuración →
Reproductor, de 0 (al instante) a 5 s en pasos de 0,5. Arrastrar sigue siendo inmediato. Texto
`VolumeTapDuration`.

Commit: 22ea092.

## 2026-12-21 — Cierre al abrir la app (servicio de la notificación)

Al abrir la 26.1221.2217 la app se cerró con `NullPointerException` en
`RadioNotificationManager.onServiceStart` (`service!!`): la referencia al servicio ya no estaba. Causa:
Android abrió la app dos veces en 65 ms y la rehízo (dos `Core`); el primero, ya descartado, igual restauró la
cola y los dos compitieron por el servicio.

- `Core.cleared`: un `Core` descartado ya no restaura la cola, ni reproduce, ni notifica.
- `RadioNotificationService.onStartCommand` llama él mismo a `startForeground` con la última
  notificación, antes de publicarse en `instance`.
- `RadioNotificationManager`: `requested` hace que solo atienda los inicios que pidió.

Commit: 22ea092.

## 2026-12-22 — Modo "Solo espectro" en Reproduciendo

El espectro sin imagen solo existía en pantalla completa. Ahora es un modo más del botón de
visualización y del menú ⋮, para cualquier fuente.

- Ocupa toda el área de la imagen, de borde a borde; título y botones no se mueven. Las barras de
  volumen y brillo quedan encima (las dibuja `BrightnessHost`, en la raíz).
- Tocar cambia el color, mantener presionado abre la pantalla completa y deslizar cambia de canción o
  carpeta, igual que en la portada (`Modifier.songSwipes`).
- Con un video se oculta la imagen y sigue el audio; el botón de pantalla completa abre el espectro.
  Controlando la TV se sigue viendo la portada chica.
- `Settings.nowPlayingSpectrumOnly` (`now_playing_spectrum_only`, apagado de fábrica); solo cuenta
  con `nowPlayingSpectrum` encendido. Archivos: `BodyCover.kt`, `AppBar.kt`
  (`NowPlayingVisualization.SpectrumOnly`).
- El modo de portada con espectro pasa a llamarse "Imagen + espectro", con icono de imagen e
  insignia; el icono de ondas es ahora el de "Solo espectro". Texto nuevo `VisualizationSpectrumOnly`.

Publicado en 26.1222.1245 (sin probar en un equipo: el teléfono no estaba conectado).

Commit: 40261de.

## 2026-12-22 — Tocar el espectro lo cambia también con Random

Con Random activado, el toque en Reproduciendo solo cambiaba `spectrumStyle`, que Random ignora: no se
veía nada, y además ponía `spectrumCycle` en Off (se cortaban los cambios automáticos). La pantalla
completa sí lo hacía bien.

- `nextSpectrumLook` (`SpectrumLabels.kt`): un solo toque para Imagen + espectro, Video + espectro,
  Solo espectro y pantalla completa. Con Random pide otra mezcla; sin Random pasa al color siguiente.
- `shuffleRandom` (`SpectrumVisualizer.kt`) nunca repite la forma ni el color anteriores.

Publicado en 26.1222.1318 (sin probar en un equipo).

Commit: 40261de.

## 2026-12-22 — El mismo espectro al entrar y salir de pantalla completa

Cada espectro (el de Reproduciendo y el de pantalla completa) guardaba su propia mezcla de Random y su
propio paso de color "por tiempo", y elegía otra al aparecer.

- `ui/components/SpectrumLook.kt` (nuevo): mezcla y paso de color compartidos. `shuffleFor` solo
  mezcla si cambió la canción (por canción) o se encendió Random, no porque aparezca un espectro.
- El toque llama a `SpectrumLook.shuffle()`; se quitó `SpectrumFullscreen.reshuffle`.

Publicado en 26.1222.1424.

Commit: 40261de.

## 2026-12-22 — El volumen ya no salta si el dedo se desliza al tocar

Un toque en el que el dedo se mueve un poco cuenta como arrastre, y el arrastre ponía el volumen en la
posición del dedo de golpe.

- `VolumeBar.kt`: un arrastre que empieza lejos del nivel (más de `DRAG_GRAB_RANGE`, 8%) va hacia el
  dedo a la velocidad del toque (`volumeTapDuration`) y, al alcanzarlo, lo sigue al instante. Si
  empieza sobre el nivel es inmediato, como antes.
- El avance se calcula por cuadro con tope de 50 ms: un cuadro atrasado ya no produce un salto, y no
  depende de la escala de animaciones de Android.

Publicado en 26.1222.1424.

Commit: 40261de.

## 2026-12-22 — En pausa, el espectro no cambia solo

Con el cambio "por tiempo", la mezcla de Random y el color seguían cambiando con la música en pausa.

- `SpectrumVisualizer.kt`: los dos temporizadores (`timeTick` y la mezcla de Random) solo corren con
  `isPlaying`. Al reanudar, la espera empieza de cero. El toque sigue cambiando el espectro en pausa.

Publicado en 26.1226.2141 (sin confirmar en un equipo con Random por tiempo).

Commit: 32c2d88.

## 2026-12-26 — Barras: en reposo solo se apaga la línea

Tras 10 s sin toques toda la barra bajaba al 20%. Ahora cada parte tiene su opacidad en reposo
(`BrightnessBar.kt`, `Modifier.idleAlpha`), como fracción de la normal. Vale también en pantalla completa.

| Constante               | Parte                         | Valor |
| ----------------------- | ----------------------------- | ----- |
| `EDGE_BARS_IDLE_TRACK`  | Línea vertical                | 0.2   |
| `EDGE_BARS_IDLE_LABELS` | Icono, porcentaje, botón Auto | 0.5   |
| `EDGE_BARS_IDLE_MARKER` | Indicador de nivel            | 0.8   |

Publicado en 26.1226.2141 (probado en el teléfono).

Commit: 32c2d88.

## 2026-12-26 — Brillo gradual

`services/BrightnessGlide.kt` (nuevo, `core.brightnessGlide`): el toque, el botón Auto y el horario
llegan al nivel en `Settings.volumeTapDuration` segundos (el mismo ajuste que el volumen; 0 = de golpe).
El arrastre funciona como el del volumen (`DRAG_GRAB_RANGE`, 8%). Sirve para los dos modos de brillo; en
modo Pantalla escribe solo cuando cambia alguno de los 255 niveles del sistema.

Publicado en 26.1226.2141 (probado en el teléfono).

Commit: 32c2d88.

## 2026-12-26 — Volumen gradual al reproducir y pausar

Se apoya en el fundido que ya existía (`fadePlayback`), ahora activado por defecto y de 2 s
(`fadePlaybackDuration`).

- Solo sube desde cero si no sonaba nada (`Radio.silent`), no en cada cambio de canción. Al cambiar de
  canción la anterior se corta al instante.
- Al pausar, la app figura en pausa enseguida (`Radio.pausing`) mientras el sonido baja; `finishPause`
  detiene el reproductor. Reproducir en ese momento vuelve a subir desde donde estaba.
- Si la canción termina durante la bajada, queda en pausa en la siguiente.
- Mover el volumen durante la subida cambia la meta (`Fader.retarget`); antes el fundido lo pisaba.
- El fundido terminaba un paso por debajo del nivel elegido; ahora llega exacto.
- Si otra app toma el audio (una llamada), la pausa es inmediata. La atenuación por avisos de voz dura
  siempre 300 ms (`DUCK_FADE_MS`) y nunca sube el volumen.

Publicado en 26.1226.2141 (probado en el teléfono).

Commit: 32c2d88.

## 2026-12-28 — El espectro solo se mueve si suena algo

YouTube, SoundCloud y las emisoras figuran como "reproduciendo" mientras esperan datos, y el espectro
seguía con la última captura. Además Android amplía la captura a todo el rango, así que un casi silencio
se dibujaba alto.

- `RadioEngine.isSounding` / `Radio.isSounding`: falso mientras se esperan datos o con el volumen de la
  app en 0. `isPlaying` no cambia (los botones siguen igual).
- `SpectrumVisualizer.kt`: descarta capturas de más de 400 ms (`CAPTURE_STALE_NANOS`) y trata como
  silencio un pico menor a -65 dB (`SILENCE_PEAK_MB`). Si un equipo nunca informa un nivel real, esa
  medición se ignora (`levelMeterWorks`) para no dejarlo sin espectro.
- El volumen multimedia del sistema en 0 no se tiene en cuenta: en el auto no controla el sonido real.

Publicado en 26.1228.1749 (sin probar en un equipo).

Commit: c043c4c.
