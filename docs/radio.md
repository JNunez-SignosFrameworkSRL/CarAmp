# Radio por internet

## 2026-12-12 — Fuente "Radio por internet" (Radio Browser), Vimeo eliminado

### Qué hace

**Radio por internet es una fuente** (ver [inicio-y-navegacion.md](inicio-y-navegacion.md)): se
elige en la hoja **Fuentes** y la barra inferior pasa a mostrar sus pestañas **Explorar**,
**Recientes** y **Favoritas**. La pestaña elegida se recuerda (`radio_last_page`).

- **Explorar:** campo de búsqueda grande + botón, una fila deslizable de géneros (salsa, bachata,
  merengue, reggaetón, latina, tropical, pop, rock, romántica, jazz, clásica, electrónica,
  noticias) y debajo la lista. Sin búsqueda muestra **"Populares cerca de ti"**: las emisoras más
  escuchadas del país del teléfono (red móvil → SIM → idioma del sistema); si el país no tiene
  resultados, las más escuchadas del mundo. Botón de recargar; la lista se guarda en disco y se
  muestra al instante la próxima vez.
- **Recientes:** las emisoras reproducidas, la más reciente primero (máximo 50), con botón para
  borrar el historial.
- **Favoritas:** se agregan o quitan con la **estrella** de cada fila o la de Now Playing (en una
  emisora el corazón se reemplaza por la estrella; vacía = no guardada, rellena = guardada).
- Cada fila: logo de la emisora (o ícono de radio si no tiene), nombre, géneros · país, y
  códec + bitrate.
- Al tocar una emisora se reproduce y la lista queda como cola: anterior / siguiente cambian de
  emisora.

En **Now Playing**:

- El título es el nombre de la emisora y el artista es "géneros · país"; la carátula es el logo.
- Debajo aparece **lo que suena ahora** (metadatos ICY que mandan muchas emisoras: "Artista -
  Canción"), con un ícono de nota musical, y se actualiza solo.
- En lugar de la barra de progreso hay una fila **"EN VIVO"** (punto + texto + tiempo
  transcurrido). No se puede adelantar.
- Volumen de la app, espectro, bass boost y pantalla completa funcionan igual que con música local.

**Vimeo se eliminó** de la hoja de fuentes (y su texto de los 9 idiomas): no tiene un catálogo
público de música útil ni API sin cuenta, así que no era una fuente realista.

### Cómo funciona

- **Directorio:** [Radio Browser](https://www.radio-browser.info) (API pública y gratuita, sin
  cuenta ni clave, ~50.000 emisoras). La lista de servidores se pide a
  `all.api.radio-browser.info/json/servers`; si falla se usan `de1` / `de2` / `fi1`, y cada pedido
  rota entre servidores si uno no responde. Búsqueda: `json/stations/search` por `name`, `tag` o
  `countrycode`, con `hidebroken=true` y ordenada por popularidad (`clickcount`). Al reproducir una
  emisora se avisa a `json/url/{uuid}` (el "click" que pide la API para su ranking). User-Agent
  genérico `CarAmp/1.0`.
- **Emisoras como canciones:** igual que los videos de YouTube, cada emisora es una `Song` en
  memoria con id `st:<uuid>` y uri `caramp-radio://<uuid>`, duración 0. No entra en la biblioteca;
  `SongRepository.get` y `getArtworkUri` caen a `core.stations`. Recientes, favoritas y populares
  se guardan como JSON en el almacenamiento interno de la app.
- **Reproducción:** `RadioEngine.create` elige `StreamEngine` para `caramp-radio://`. Es Media3
  ExoPlayer (como `YouTubeEngine`, en el hilo principal con getters cacheados) con
  `DefaultHttpDataSource` que sigue redirecciones http ↔ https. Las emisoras HLS (`hls = 1`) se
  abren como M3U8 (`media3-exoplayer-hls`). Los metadatos ICY llegan por `onMetadata` →
  `IcyInfo.title` → `core.stations.nowPlaying`.
- **URL de respaldo:** se intenta primero `url_resolved`, pero algunas traen un token que vence en
  ~60 s (por ejemplo zeno.fm → surfernetwork), así que una favorita guardada fallaría. Si falla
  antes de empezar a sonar se reintenta una vez con la `url` original (que redirige a un token
  nuevo). No se usa primero la original porque a veces es una lista `.pls` / `.m3u` que ExoPlayer
  no abre.
- **Reconexión:** si el stream se corta después de haber sonado (error de red o el servidor lo
  cierra), se reconecta hasta 5 veces con espera creciente (2 s, 4 s, 6 s...), alternando entre
  las dos URLs. Si no se recupera, pasa a la siguiente emisora de la cola. Si una emisora falla
  antes de sonar (emisora caída), se trata como error normal.
- **Sin silencios ni precarga:** `Radio` no escanea silencios de una emisora ni pre-abre la
  siguiente (un stream en vivo no tiene final ni se puede preparar de antemano).
- **Tráfico en texto plano:** muchas emisoras solo transmiten por `http://`, por eso el manifiesto
  tiene `android:usesCleartextTraffic="true"`. Afecta a toda la app; el resto de CarAmp usa https.

### Archivos

| Archivo                                             | Cambio                                                                                                                                                                                                  |
| --------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `services/stations/Stations.kt` (nuevo)             | Directorio Radio Browser, búsqueda, géneros, populares por país, recientes, favoritas, "lo que suena", emisoras como `Song`                                                                             |
| `services/radio/RadioEngine.kt`                     | `StreamEngine` (ExoPlayer en vivo, HLS, ICY, URL de respaldo, reconexión) y su rama en `RadioEngine.create`                                                                                             |
| `services/radio/Radio.kt`                           | Sin escaneo de silencios ni precarga de la siguiente para emisoras                                                                                                                                      |
| `services/groove/repositories/SongRepository.kt`    | `get` y `getArtworkUri` caen a `core.stations`                                                                                                                                                          |
| `Core.kt`                                           | `stations`; al empezar una canción llama a `stations.recordPlayed`                                                                                                                                      |
| `ui/view/Sources.kt`                                | `MediaSource.InternetRadio` habilitada, Vimeo eliminado, `RadioPage` (Explorar / Recientes / Favoritas) en la barra                                                                                     |
| `ui/view/Home.kt`                                   | Título, botón de búsqueda y contenido según la pestaña de radio                                                                                                                                         |
| `ui/view/home/InternetRadio.kt` (nuevo)             | Vistas Explorar / Recientes / Favoritas, filas de emisora                                                                                                                                               |
| `ui/view/nowPlaying/BodyContent.kt`                 | Línea "lo que suena" y fila "EN VIVO" en lugar de la barra de progreso                                                                                                                                  |
| `ui/view/nowPlaying/BottomBar.kt`                   | Marcador de favorita para emisoras                                                                                                                                                                      |
| `services/Settings.kt`                              | `lastRadioTab` (`radio_last_page`)                                                                                                                                                                      |
| `AndroidManifest.xml`                               | `usesCleartextTraffic="true"`                                                                                                                                                                           |
| `gradle/libs.versions.toml`, `app/build.gradle.kts` | `media3-exoplayer-hls`                                                                                                                                                                                  |
| `.phrasey/schema.toml`, `i18n/*.toml`               | Nuevas: `Radio`, `RadioExplore`, `RadioRecent`, `RadioFavorites`, `SearchStations`, `RadioTopStations`, `RadioSearchFailed`, `RadioRecentEmpty`, `RadioFavoritesEmpty`, `RadioLive`; eliminada: `Vimeo` |

### Ajustes (constantes)

| Constante                | Valor                       | Dónde            |
| ------------------------ | --------------------------- | ---------------- |
| `RESULT_LIMIT`           | 100 emisoras por búsqueda   | `Stations.kt`    |
| `MAX_RECENT`             | 50                          | `Stations.kt`    |
| `MAX_SUBTITLE_TAGS`      | 2 géneros en el subtítulo   | `Stations.kt`    |
| `REQUEST_TIMEOUT_MS`     | 30 s                        | `Stations.kt`    |
| `GENRES`                 | lista de chips de géneros   | `Stations.kt`    |
| `FALLBACK_SERVERS`       | `de1`, `de2`, `fi1`         | `Stations.kt`    |
| `MAX_RECONNECTS`         | 5                           | `RadioEngine.kt` |
| `RECONNECT_DELAY_MS`     | 2 s × intento               | `RadioEngine.kt` |
| Timeouts HTTP del stream | conexión 15 s, lectura 30 s | `RadioEngine.kt` |
| `LIVE_ROW_MIN_HEIGHT`    | 32 dp                       | `BodyContent.kt` |

### Ajustes tras la prueba en el teléfono

- El texto de búsqueda se cortaba ("Buscar emi..."): el campo pasó de `titleLarge` a
  `titleMedium` y `SearchStations` perdió los "..." en los 9 idiomas ("Buscar emisoras").
- La línea de detalles de cada fila (géneros · país · códec) ahora usa hasta 2 líneas en lugar de 1.

### Verificación

- Teléfono (SM-S938B), 2026-12-12: hoja Fuentes sin Vimeo; Explorar detecta el país (DO) y
  muestra populares con logos; chips de género (Bachata) y búsqueda escrita ("zol") devuelven
  resultados; al tocar una emisora suena, muestra el logo como carátula, "lo que suena" por ICY
  ("Frankie Ruiz - Imposible Amor") y la fila EN VIVO con el tiempo; siguiente cambia de emisora;
  marcador agrega a Favoritas; Recientes lista lo reproducido; al cerrar y volver a abrir la app
  restaura la emisora, la fuente Radio y la pestaña elegida.
- Pendiente: el carro.

### Estrella para Favoritas, destellos para Sugerencias

La estrella queda reservada para **favoritas**: pestaña Favoritas de la radio, el botón de cada fila
y el de Now Playing usan `FaIcons.Star` (vacía) / `FaIcons.StarFilled` (rellena = guardada) en
lugar del marcador. La pestaña **Sugerencias** de Música local (y su fila en Ajustes → Página de
inicio), que usaba la estrella, pasó a `FaIcons.Sparkles` (`sparkles` de FontAwesome). Los
Guardados de YouTube siguen con el marcador. `RadioFavoritesEmpty` dice "estrella" en los 9
idiomas.

| Archivo                                      | Cambio                                                |
| -------------------------------------------- | ----------------------------------------------------- |
| `cli/icons/gen-faicons.mjs`, `ui/icons/*`    | Íconos nuevos `StarFilled` (star sólida) y `Sparkles` |
| `ui/view/Sources.kt`                         | Pestaña Favoritas de la radio: estrella               |
| `ui/view/home/InternetRadio.kt`              | Botón de favorita en cada fila: estrella              |
| `ui/view/nowPlaying/BottomBar.kt`            | Botón de favorita de una emisora: estrella            |
| `ui/view/Home.kt`, `HomePageSettingsView.kt` | Sugerencias: destellos                                |
| `i18n/*.toml`                                | `RadioFavoritesEmpty`: "marcador" → "estrella"        |

Verificado en el teléfono (Explorar, Now Playing, pestaña Favoritas y Sugerencias).

### Estrella también para las favoritas de Música local

Las canciones favoritas locales (pestaña Favoritas de Música local, botón de Now Playing, indicador
en las tarjetas de canción y en la lista por carpetas) también usan la estrella en lugar del
corazón. Se hizo en el generador: `Favorite` → `star` sólida y `FavoriteBorder` → `star`
(`cli/icons/gen-faicons.mjs`, regenerado `ui/icons/*`), así que todos los usos cambian sin tocar
las vistas (`SongCard.kt`, `SongTreeList.kt`, `Home.kt`, `BottomBar.kt`). Ya no queda ningún
corazón en la app. Verificado en el teléfono (pestaña Favoritas de Música local).

### Nombre en español: "Internet Radio"

En `i18n/es.toml`, `InternetRadio` pasó de "Radio por internet" a "Internet Radio" (pedido del
usuario); el resto de los idiomas no cambia. Verificado en la hoja Fuentes del teléfono.

Commit: pendiente.

## 2026-12-12 — Filtro por país y géneros en mosaico

**Pedido:** poder buscar emisoras por país, y los géneros como miniaturas en lugar de la fila
horizontal de chips.

### Qué hace

- **Botón de país** debajo del buscador en Explorar: muestra la bandera y el nombre del país en
  uso (con un ícono de ubicación si es automático, o un globo si es "Todo el mundo"). Al tocarlo se
  abre **Elegir país** en la misma pantalla (no es un diálogo):
  - **Automático (República Dominicana):** sigue el país del teléfono (red móvil → SIM → idioma).
    Es el valor por defecto.
  - **Todo el mundo:** sin filtro.
  - La lista de países del directorio, ordenada por nombre en el idioma de la app, con bandera y
    cantidad de emisoras. Un buscador filtra la lista sin importar acentos ("mexico" encuentra
    "México").
  - El elegido queda marcado con un check y se guarda (`radio_country`).
- **El país filtra todo Explorar:** la búsqueda por nombre, los géneros y la lista de populares
  ("Populares en México" / "Populares en todo el mundo"). Al cambiarlo se recarga la lista de
  populares y se repite la búsqueda en curso. Si una búsqueda no encuentra nada en ese país, el
  mensaje ofrece **Buscar en todo el mundo**.
- **Géneros en mosaico:** una cuadrícula de mosaicos grandes de colores (degradado), con el nombre
  y un ícono inclinado: Salsa (trompeta), Bachata (guitarra), Merengue (tambor), Reguetón
  (parlante), Cumbia, Tropical (palmera), Baladas, Pop, Rock, Hip hop, Electrónica, Jazz, Clásica,
  Clásicos (oldies), Cristiana y Noticias. Columnas según el ancho (mínimo 2, máximo 6: 2 en el
  teléfono, más en el carro). Debajo, los populares del país.
- Al tocar un género se ven sus emisoras con un encabezado **"← Salsa"** para volver a los
  mosaicos; el botón Atrás del sistema también vuelve (y también cierra Elegir país).
- Los nombres de los géneros ahora están traducidos (antes los chips mostraban la etiqueta en
  inglés del directorio, por ejemplo "Romantic").

### Cómo funciona

- `Stations`: `country` (flow de `settings.radioCountry`: `null` = automático, `"*"` =
  `WORLDWIDE`, si no el código ISO), `effectiveCountry()`, `autoCountry()`, `setCountry(code)`.
  Las búsquedas agregan `countrycode` con `addCountry()`. En automático, si el país no tiene
  emisoras, populares cae a todo el mundo.
- Países: `json/countries` del directorio, unificando códigos repetidos y sin los que tienen 0
  emisoras; se guardan en `radio_countries.json` y se cargan al iniciar. Nombre con
  `Locale("", code).getDisplayCountry(idioma de la app)`, bandera con los símbolos de indicador
  regional (`Stations.flagOf`).
- `loadTop(force)` cancela una carga anterior (cambio de país rápido) y solo la última apaga el
  indicador de carga.
- Etiquetas usadas: `baladas` (120 emisoras, más que `ballads`) y `hiphop` (270, más que
  `hip hop`); `latin` y `romantic` salieron de la lista.
- Íconos nuevos en el generador: `Trumpet`, `Guitar`, `Drum`, `Speaker`, `DrumSteelpan`,
  `TreePalm`, `Flower`, `Microphone`, `GuitarElectric`, `Boombox`, `Saxophone`, `Violin`,
  `RecordVinyl`, `Church`, `Newspaper`, `EarthAmericas`, `LocationDot`.

### Archivos

| Archivo                                   | Cambio                                                                                                                                                                                                                                 |
| ----------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `services/stations/Stations.kt`           | Filtro por país, lista de países, `flagOf`, `countryName`, géneros nuevos                                                                                                                                                              |
| `services/Settings.kt`                    | `radioCountry` (`radio_country`)                                                                                                                                                                                                       |
| `ui/view/home/InternetRadio.kt`           | Botón de país, Elegir país, mosaicos de géneros, encabezado de resultados, `BackHandler`                                                                                                                                               |
| `cli/icons/gen-faicons.mjs`, `ui/icons/*` | 17 íconos nuevos                                                                                                                                                                                                                       |
| `.phrasey/schema.toml`, `i18n/*.toml`     | Nuevas: `Genre*` (16), `RadioGenres`, `RadioChooseCountry`, `RadioWorldwide`, `RadioAutoCountryX`, `RadioFilterCountries`, `RadioTopInX`, `RadioTopWorldwide`, `RadioXStations`, `RadioSearchWorldwide`; eliminada: `RadioTopStations` |

### Ajustes (constantes, `InternetRadio.kt`)

| Constante                                 | Valor                        |
| ----------------------------------------- | ---------------------------- |
| `GENRE_TILE_HEIGHT`                       | 84 dp                        |
| `GENRE_TILE_MIN_WIDTH`                    | 170 dp (define las columnas) |
| `GENRE_TILE_GAP`                          | 10 dp                        |
| `GENRE_MIN_COLUMNS` / `GENRE_MAX_COLUMNS` | 2 / 6                        |
| `GENRE_ICON_TILT`                         | -12°                         |

### Verificación

- Teléfono, 2026-12-12: Explorar muestra el botón de país (República Dominicana, automático) y los
  mosaicos en 2 columnas; Elegir país lista Automático, Todo el mundo y los países con bandera y
  cantidad; el filtro "mexico" encuentra México; al elegirlo el botón cambia a México.
- Resultados de género (Salsa, Bachata en República Dominicana) con el encabezado "← Género";
  la flecha y el botón Atrás del sistema vuelven a los mosaicos; debajo de los mosaicos aparece
  "Populares en República Dominicana"; sin resultados se ofrece "Buscar en todo el mundo".
- Pendiente: el carro.

Commit: pendiente.

## 2026-12-12 — Anterior/siguiente y carpeta siguen a la fuente que suena

### Problema

Los botones de "carpeta anterior / siguiente" de Reproduciendo ahora (y los mismos gestos de los
controles flotantes, el espectro a pantalla completa y el deslizamiento sobre la carátula) siempre
saltaban a la carpeta anterior/siguiente de la **biblioteca local**, aunque sonara una emisora o un
video de YouTube: la radio se cortaba y empezaba música local. Además, "anterior" en una emisora
pasados 3 s hacía `seek(0)`, que en una transmisión en vivo no hace nada.

### Qué hace ahora

| Fuente que suena | Carpeta anterior / siguiente                                                                         | Anterior                          |
| ---------------- | ---------------------------------------------------------------------------------------------------- | --------------------------------- |
| Música local     | Carpeta anterior / siguiente de la biblioteca (igual que antes)                                      | Igual que antes (3 s → `seek(0)`) |
| Emisora de radio | Género anterior / siguiente de los mosaicos; reproduce sus emisoras y muestra un aviso con el género | Siempre la emisora anterior       |
| YouTube          | Botones atenuados (alfa 0.35) y deshabilitados; los gestos no hacen nada                             | Igual que antes                   |

### Cómo funciona

- `Radio.jumpToFolder(forward)` decide según `queue.currentSongId`: `yt:` → nada; id de emisora
  → `core.stations.jumpGenre(songId, forward)`; si no → `jumpToLibraryFolder(forward)`.
  `canJumpToPrevious/NextFolder()` responde igual (falso para YouTube, verdadero para emisora).
- `Stations.genreOf(songId)`: el género que se está mostrando si la emisora está en esos
  resultados; si no, la primera etiqueta de la emisora que esté en `GENRES`.
- `Stations.jumpGenre`: recorre `GENRES` en orden circular desde el género actual, pide las
  emisoras de cada uno (con el filtro de país) y salta los vacíos. Al primer género con emisoras
  actualiza la vista Explorar (género + resultados), reproduce la lista y muestra un `Toast` con
  el nombre del género (`genreLabel`, movido desde `InternetRadio.kt`).
- `RadioShorty.previous()`: si suena una emisora va siempre a la anterior de la cola.
- `BodyContent.kt`: `NowPlayingControlButton(enabled)`; los botones de carpeta usan
  `folderJumpEnabled()` → `radio.folderJumpSupported(...)`.

### Archivos

| Archivo                             | Cambio                                                              |
| ----------------------------------- | ------------------------------------------------------------------- |
| `services/radio/Radio.kt`           | `folderJumpSupported`, `jumpToFolder`, `canJumpToFolder` por fuente |
| `services/radio/RadioShorty.kt`     | "Anterior" en emisora → emisora anterior                            |
| `services/stations/Stations.kt`     | `genreLabel`, `genreOf`, `jumpGenre`                                |
| `ui/view/nowPlaying/BodyContent.kt` | Parámetro `enabled`, `DISABLED_BUTTON_ALPHA = 0.35f`                |
| `ui/view/home/InternetRadio.kt`     | `RadioGenre.label` usa `Stations.genreLabel`                        |

### Verificación

- Teléfono, 2026-12-12: con Top Salsa Radio (1/16), carpeta siguiente → aviso "Bachata" y Radio
  Bachata (1/25); siguiente → 2/25; anterior pasados 7 s → vuelve a 1/25; carpeta anterior →
  vuelve a Salsa (1/16).
- Pendiente: botones atenuados con YouTube, salto de carpeta local, y el carro.

Commit: pendiente.
