# Espectro: formas, menú y gestos

## 2026-12-12 — Formas nuevas, menú vertical y gestos

Pedido del usuario (probando en el carro):

- Las formas nuevas del espectro nunca se implementaron.
- En el menú del espectro en pantalla completa, mover un slider cambiaba la canción en el sentido
  del slider; mejor mostrar todas las opciones en vertical.
- Deslizar el fondo en horizontal cambia la pista; ahora deslizar en vertical debe cambiar la
  carpeta.

### Formas (`SpectrumShape`)

Diseño: `caramp-project/design/spectrum-shapes/` (2026-12-06). Doce formas, independientes de la
paleta de colores (cualquier forma con cualquiera de las 20 paletas):

| Forma      | Qué dibuja                                                      |
| ---------- | --------------------------------------------------------------- |
| `Bars`     | Barras clásicas (las de siempre, con espejo, redondeo y picos)  |
| `Wave`     | Línea que une la punta de las barras (antes era un interruptor) |
| `Glow`     | Barras espejadas con brillo y una línea central blanca          |
| `Ribbons`  | Nueve hilos ondulando sobre el espectro (animado)               |
| `Needles`  | Agujas en rombo espejadas sobre una línea central               |
| `Scope`    | 150 líneas finas que se apagan hacia los bordes (animado)       |
| `Led`      | Medidor de segmentos con el segmento pico encendido             |
| `Skyline`  | Curva rellena con su reflejo                                    |
| `RingBars` | Barras en anillo alrededor de un disco central                  |
| `RingDots` | Columnas de puntos en anillo y chispas (animado)                |
| `Orbit`    | Anillos ondulados entrelazados (animado)                        |
| `Halo`     | Marcas, anillo de puntos y círculo interior                     |

- `Bars` y `Wave` los sigue dibujando `SpectrumVisualizer` con un valor por barra (la cantidad de
  barras del usuario). Las demás formas se dibujan en `SpectrumShapes.kt` muestreando un espectro de
  resolución fija (`SPECTRUM_SHAPE_RESOLUTION` = 96) y usan la cantidad de barras como densidad
  (p. ej. `Glow`/`Needles` = barras, `Led` = barras / 2, `Halo` = barras × 2, con límites).
- Los brillos son dos pasadas baratas (un trazo ancho y tenue debajo, mezcla aditiva
  `BlendMode.Plus`), no un blur real, para no cargar el chip UNISOC del carro.
- Las formas en anillo se centran en el área del espectro con un disco oscuro al medio.
- "Espejo ↔" (graves al centro) aplica también a las formas lineales nuevas; "Espejo ↕",
  redondeo y picos siguen siendo de `Bars`/`Wave` (`Led` usa los picos).
- **Aleatorio** también sortea la forma.
- Ajuste `spectrum_shape` (`EnumEntry`, por defecto `Bars`). El viejo `spectrum_wave` se sigue
  leyendo: si estaba encendido y nunca se eligió forma, se muestra `Wave`; elegir cualquier forma lo
  apaga (`selectSpectrumShape`).

### Menú del espectro en pantalla completa (`FullscreenQuickSettings`)

- Todo en vertical: Forma, Colores, Barras, Sensibilidad, Opciones, Cambiar estilo y Espacio
  inferior. Cada grupo se acomoda en filas (`FlowRow`), sin desplazamiento lateral; el panel se
  desplaza solo hacia arriba y abajo.
- Todos los textos pasan por i18n (antes estaban fijos en inglés), igual que el diálogo "Estilo del
  espectro" (`SpectrumStyleDialog`), que ahora tiene también la lista de formas.
- La opción "Estilo del espectro" del menú ⋮ de Reproduciendo muestra forma y colores
  (p. ej. "Brillo neón · Fuego").

### Gestos

- **Bug corregido:** el detector de deslizamiento del fondo (`FullscreenSpectrum`) usaba
  `awaitFirstDown(requireUnconsumed = false)` y veía también los arrastres que ya había usado un
  hijo, así que mover un slider del menú contaba como deslizar y cambiaba la canción. Ahora, si
  algún evento del gesto viene consumido (slider, scroll del panel, zoom de la imagen), se ignora.
- **Deslizar vertical = carpeta:** arriba = carpeta siguiente, abajo = carpeta anterior
  (`jumpToNextFolder` / `jumpToPreviousFolder`). Umbral `SWIPE_MIN_PX` = 120 px, y el movimiento
  vertical tiene que ser 1.3 veces el horizontal. El horizontal sigue cambiando de pista (con dos
  dedos, carpeta).
- En modo Imagen + espectro, arrastrar en vertical sobre la imagen sigue haciendo zoom; el cambio
  de carpeta se hace sobre el espectro.
- La portada de Reproduciendo (vista normal) también cambia de carpeta al deslizar en vertical
  (`BodyCover`, `swipeable(onSwipeUp/onSwipeDown)`).

### Archivos y valores clave

| Archivo                                    | Qué                                                                                |
| ------------------------------------------ | ---------------------------------------------------------------------------------- |
| `ui/components/SpectrumShapes.kt`          | `SpectrumShape`, `SpectrumFrame`, dibujo de las 10 formas nuevas                   |
| `ui/components/SpectrumVisualizer.kt`      | Elige la forma, resolución de datos (`dataCount`), tiempo de animación             |
| `ui/components/SpectrumLabels.kt`          | Nombres traducidos de formas, paletas y ciclos; `selectSpectrumShape`              |
| `ui/components/FullscreenQuickSettings.kt` | Menú vertical con `FlowRow`                                                        |
| `ui/components/SpectrumStyleDialog.kt`     | Lista de formas, textos i18n                                                       |
| `ui/components/FullscreenSpectrum.kt`      | Ignora gestos consumidos; deslizar vertical = carpeta; `SWIPE_MIN_PX`              |
| `ui/view/nowPlaying/BodyCover.kt`          | Deslizar vertical en la portada = carpeta                                          |
| `ui/view/nowPlaying/BottomBar.kt`          | "Estilo del espectro" muestra forma · colores                                      |
| `services/Settings.kt`                     | `spectrum_shape`                                                                   |
| `.phrasey/schema.toml`, `i18n/*.toml`      | `SpectrumShape*`, `SpectrumColor*`, `SpectrumCycle*`, títulos y etiquetas del menú |

### Verificación

- Compila; el APK se instaló en el teléfono, pero el teléfono estaba bloqueado con PIN y no se pudo
  ver la pantalla. **Pendiente:** ver cada forma, el menú vertical, que mover sliders ya no cambie
  la canción y el deslizar vertical de carpeta (teléfono y carro).

Commit: pendiente.

## 2026-12-12 — Barras de volumen y brillo semitransparentes en reposo

En el espectro (y el video) a pantalla completa, las barras laterales de volumen y brillo se veían
casi sólidas todo el tiempo y tapaban el espectro. Ahora, tras unos segundos sin tocar la pantalla,
bajan a semitransparentes; cualquier toque las vuelve sólidas para poder usarlas, y mientras haya un
dedo en la pantalla se quedan sólidas. Fuera de pantalla completa no cambia nada (siempre sólidas).

- `MainActivity.dispatchTouchEvent` avisa a `ScreenTouch` de cada toque (dedo abajo / arriba)
  antes de que Compose lo reparta, así cuenta también los toques que consume un slider o el
  espectro, sin poner un overlay que bloquee los gestos.
- `BrightnessHost` (`ui/components/BrightnessBar.kt`) calcula `barsAlpha` y lo aplica con
  `graphicsLayer` a `VerticalVolumeBar` y `VerticalBrightnessBar` (se multiplica con la
  transparencia propia de la barra de brillo).

| Valor                  | Archivo            | Qué controla                                      |
| ---------------------- | ------------------ | ------------------------------------------------- |
| `EDGE_BARS_IDLE_MS`    | `BrightnessBar.kt` | Tiempo sin toques antes de atenuar (3000 ms)      |
| `EDGE_BARS_IDLE_ALPHA` | `BrightnessBar.kt` | Opacidad en reposo (0.3)                          |
| `EDGE_BARS_FADE_MS`    | `BrightnessBar.kt` | Duración de la transición sólido ↔ atenuado (400) |
| `ScreenTouch`          | `BrightnessBar.kt` | Estado global de toques (`touches`, `pressed`)    |

Verificación: compila. Pendiente verlo en el teléfono / carro.

Commit: pendiente.
