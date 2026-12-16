# YouTube dentro de CarAmp

## Qué hace

**YouTube es una fuente** (ver [inicio-y-navegacion.md](inicio-y-navegacion.md)): se elige con el
primer botón de la barra inferior y la barra pasa a mostrar sus pestañas **Buscar**, **Historial** y
**Guardados**. Buscador grande pensado para el carro: campo de texto grande, filas grandes con
miniatura, título, canal y duración. Al tocar un resultado se reproduce en la pantalla normal de
Now Playing, con video, sin anuncios y sin cuenta de Google. El resto de los resultados queda como
cola, así que anterior / siguiente recorren los resultados.

- **Historial:** los videos reproducidos, el más reciente primero (máximo 100), con botón para
  borrarlo.
- **Guardados:** en Now Playing, un video de YouTube muestra un **marcador** en lugar del corazón;
  tocarlo lo agrega o lo quita de Guardados.
- **Video en pantalla completa:** botón de expandir en la esquina del video en Now Playing.

Funciona igual que un video local: volumen de la app, espectro, bass boost, crossfade, velocidad,
pantalla completa con imagen + espectro, y el botón de video encendido/apagado.

## Cómo funciona

- **Búsqueda y streams:** NewPipeExtractor (`com.github.TeamNewPipe:NewPipeExtractor`, JitPack, GPLv3,
  compatible con AGPLv3). Lee YouTube como lo hace la app NewPipe. Va en contra de los términos de
  servicio de YouTube y se rompe cuando YouTube cambia algo: la solución es subir la versión del
  extractor (`newpipe-extractor` en `gradle/libs.versions.toml`) y recompilar.
- **YouTube ya no entrega audio+video juntos**, solo video sin audio (máximo 480p H.264 en las
  pruebas de 2026-12) y audio por separado. `MediaPlayer` no puede sincronizar dos streams, por eso
  los videos de YouTube se reproducen con **Media3 ExoPlayer** (`MergingMediaSource`), igual que
  NewPipe. Los archivos locales siguen con `MediaPlayer`, sin cambios.
- **Canciones transitorias:** cada resultado es un `Song` con id `yt:<videoId>` y uri
  `caramp-yt://<videoId>`. No entran a la biblioteca: `SongRepository.get()` cae a
  `core.youtube.getSong()`. Por eso la biblioteca y el salto de carpetas no los ven. Los videos del
  Historial y de Guardados sí sobreviven a reiniciar la app (ver abajo), así que una cola restaurada
  al arrancar encuentra sus canciones; los resultados de una búsqueda que nunca se reprodujeron no.
- **URLs que expiran:** la URL real del stream se resuelve al momento de reproducir y se guarda en
  caché hasta 15 min antes de su `expire`. Si la reproducción falla, se invalida para volver a
  resolverla.
- **Recuperación a mitad de canción (2026-12-12):** en el teléfono, un video que llevaba segundos
  sonando recibió un **HTTP 403** en uno de sus rangos (`ChunkedDataSource.openChunk`); el error
  terminaba la canción y, con una cola de 1, la reproducción entera (Now Playing se cerraba y Home
  quedaba sin mini reproductor). Ahora `YouTubeEngine`, ante un error de red/HTTP
  (`ERROR_CODE_IO_*`) después de haber empezado, vuelve a resolver los streams y retoma en la misma
  posición, manteniendo play/pausa, hasta `MAX_RECOVERIES` (2) veces por canción. Recién después
  pasa el error a `RadioPlayer` como antes.
- **Hilos:** ExoPlayer solo acepta llamadas desde su looper (el principal) y `RadioPlayer` se usa
  desde timers y corrutinas. `YouTubeEngine` publica cada comando en el hilo principal y responde
  posición/duración/estado desde valores en caché (refresco cada 100 ms). El `audioSessionId` se
  genera al crear el motor para que el espectro y el bass boost se conecten antes de reproducir.
- **Superficie de video:** al cambiar de canción el reproductor saliente suelta la superficie antes
  de que el siguiente la tome (dos decodificadores no pueden dibujar en la misma superficie).
- **Descarga por partes (evita las pausas):** YouTube limita una descarga larga a ~1.5x el bitrate
  del video (medido: 184 KB/s en un video 480p), así que cualquier bajón de red pausaba el video
  hasta que cargaba. Las peticiones con rango acotado van a velocidad completa (medido: ~9.5 MB/s con
  rangos de 1 MB). `ChunkedDataSource` parte la lectura de ExoPlayer en peticiones de 1 MB, como hace
  NewPipe. Además el búfer de ExoPlayer es de 60–120 s para aguantar cortes de señal en el carro.
- **Fuente en lugar de pestaña (2026-12-12):** la pestaña `HomePage.YouTube` y su migración
  (`Core.addYouTubeTab()`, flag `youtube_tab_added`) se quitaron. YouTube es ahora
  `MediaSource.YouTube` con sus propias pestañas (`YouTubePage`: Search, History, Saved) y su
  última pestaña en `youtube_last_page`. Quien tenía la pestaña guardada la pierde sin errores
  (`EnumSetEntry` ignora nombres desconocidos). El límite de pestañas de la biblioteca volvió a 2–8
  (`SelectBetween2And8Tabs`).
- **Historial y Guardados:** `YouTube.recordPlayed()` se llama desde `Core` en el evento
  `Radio.Events.Player.Started` (no al preparar, porque la siguiente canción se prepara antes de
  sonar). Bug heredado de Symphony corregido en `Radio.kt`: `Started` nunca se emitía porque se
  consultaba `hasPlayedOnce` después de `start()`, que ya lo había puesto en true; ahora se lee
  antes. Nadie más escuchaba `Started`. `toggleSaved()` lo llama el marcador. Se guardan como JSON (`StoredVideo`: id, título,
  canal, duración, miniatura) en `filesDir/youtube_history.json` y `youtube_saved.json`, y se
  cargan al construir `YouTube`, antes de que se restaure la cola.
- **Video en pantalla completa:** ver [inicio-y-navegacion.md](inicio-y-navegacion.md).
- **Búsqueda que no se quedaba colgada (2026-12-12):** en el carro la búsqueda se quedaba
  cargando para siempre, el botón de buscar quedaba deshabilitado mientras cargaba y ninguna búsqueda
  nueva actualizaba nada. Causas: el cliente HTTP no tenía tiempo límite total, el botón se
  deshabilitaba durante `Loading` y un resultado tardío podía pisar uno nuevo. Ahora:
  - `YouTube.search()` cancela la búsqueda en curso y empieza otra (job propio en `ioScope`); un
    contador (`searchGeneration`) descarta resultados de búsquedas reemplazadas.
  - Tiempo límite de 30 s (`SEARCH_TIMEOUT_MS`) → "No se pudo conectar" con Reintentar; la llamada
    bloqueante corre en `runInterruptible`, así que cancelar la corta.
  - OkHttp con `connectTimeout` 10 s, `readTimeout` 20 s y `callTimeout` 30 s.
  - Mientras carga se ve un botón **Cancelar**; el botón de buscar ya no se deshabilita; la X del campo
    (`clearSearch()`) borra el texto y los resultados.
- **Sugerencias (2026-12-12):** antes de buscar (o tras borrar), la pestaña Buscar muestra
  "Sugerencias para ti" con miniaturas y un botón de actualizar. Origen, en orden:
  1. Videos relacionados con el último reproducido (`StreamInfo.relatedItems`). Además, cada vez que se
     resuelven los streams de un video se guardan sus relacionados como sugerencias, sin costo extra
     de red: reproducir algo las va renovando.
  2. Si no hay historial o falla: el kiosco de música de YouTube (`kioskList`, el que tenga "music"
     en el id, si no el predeterminado).
  3. Si eso falla: una búsqueda de "music" (`FALLBACK_SUGGESTIONS_QUERY`).
  Se guardan en `filesDir/youtube_suggestions.json` (hasta `MAX_SUGGESTIONS` = 30) y se muestran al
  instante al arrancar, aun sin red.
- **Búsqueda en el scope de la app:** la búsqueda corre en `core.groove.coroutineScope`, no en el de
  la vista, para que salir de la pestaña mientras carga no la cancele y muestre un error falso.
- **Silencios:** el escáner de silencios se salta para YouTube (tendría que descargar el archivo
  completo).

## Archivos y valores clave

| Archivo                                          | Qué                                                                                                                                              |
| ------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------ |
| `services/youtube/YouTube.kt`                    | Búsqueda, canciones `yt:`, streams, `MAX_VIDEO_HEIGHT` 1080; Historial (`MAX_HISTORY` 100) y Guardados en JSON                                   |
| `services/radio/RadioEngine.kt`                  | `RadioEngine`; `MediaPlayerEngine` (local) y `YouTubeEngine` (ExoPlayer, búfer `MIN_BUFFER_MS` 60 s / `MAX_BUFFER_MS` 120 s; `MAX_RECOVERIES` 2) |
| `services/radio/RadioPlayer.kt`                  | Usa `RadioEngine.create()` en lugar de `MediaPlayer` directo                                                                                     |
| `services/radio/Radio.kt`                        | Sin escaneo de silencios para YouTube; entrega de la superficie de video al cambiar                                                              |
| `services/groove/repositories/SongRepository.kt` | `get()` cae a YouTube; `getArtworkUri()` devuelve la miniatura                                                                                   |
| `services/youtube/ChunkedDataSource.kt`          | Lectura en rangos de 1 MB (`DEFAULT_CHUNK_SIZE`)                                                                                                 |
| `services/Settings.kt`, `Core.kt`                | `youtube_last_page`; `Core.recordYouTubeHistory()` (evento `Started`)                                                                            |
| `ui/view/Sources.kt`                             | `MediaSource.YouTube` y `YouTubePage` (Search, History, Saved)                                                                                   |
| `ui/view/home/YouTube.kt`                        | Pestañas Buscar, Historial y Guardados; lista común `YouTubeVideoList`                                                                           |
| `ui/view/nowPlaying/BottomBar.kt`                | Marcador (Guardados) en lugar del corazón para videos de YouTube                                                                                 |
| `ui/components/VideoSurface.kt`                  | `Song.isVideo` es verdadero para YouTube                                                                                                         |
| `gradle/libs.versions.toml`                      | `media3` 1.5.1 (1.6+ pide compileSdk 36 / AGP más nuevo), `newpipe-extractor` v0.27.1                                                            |
| `settings.gradle.kts`                            | Repositorio JitPack, limitado al grupo `com.github.TeamNewPipe`                                                                                  |
| `app/proguard-rules.pro`                         | Reglas para el extractor y Rhino en builds minificados                                                                                           |
| `.phrasey/schema.toml`, `i18n/*.toml`            | `YouTube`, `SearchYouTube`, `YouTubeHint`, `YouTubeSearchFailed`, `Search`, `Retry`, `History`, `Saved`, `ClearHistory`, ...                     |

## Limitaciones conocidas

- Calidad máxima la que YouTube entregue sin anuncios a este cliente (480p en las pruebas).
- Necesita internet en el carro; con red lenta el video puede pausar para cargar.
- Los botones de carpeta anterior/siguiente durante YouTube saltan a carpetas de la biblioteca local.
- Sin transmisiones en vivo (usan HLS y se filtran de los resultados).
- Un video de YouTube no puede ir a Favoritos de la biblioteca; para eso está Guardados.

## Verificación

- Prueba de escritorio (JVM) con NewPipeExtractor v0.27.1: búsqueda OK (20 resultados), streams
  separados de video (480p) y audio; GET con `Range` devuelve 206, también a mitad del archivo.
- Prueba de velocidad (escritorio): una descarga larga 184 KB/s; rangos de 1 MB ~9.5 MB/s.
- Teléfono (SM-S938B, Wi-Fi), 2026-12-12: búsqueda OK, el video se ve, el espectro reacciona al audio
  de YouTube, cola 1/20; durante ~1 min la posición avanzó 57 s en 56 s de reloj (sin pausas).
- Pendiente: probar en el carro con su conexión.
- Teléfono, 2026-12-12: búsqueda y reproducción desde la fuente YouTube OK; el marcador agrega a
  Guardados; Guardados sobrevive a reiniciar la app; Historial registra el video reproducido (tras
  corregir `Started`).
- Recuperación ante 403: compilada e instalada; el 403 no se repitió en las pruebas siguientes, así
  que el camino de recuperación todavía no se vio en acción. Buscar en logcat
  `YouTubeEngine: recovering`.
- Búsqueda cancelable y sugerencias: compiladas e instaladas; el teléfono estaba bloqueado con PIN,
  **pendiente** verlas en pantalla (teléfono y carro).

Commit: d91887f.

## 2026-12-12 — Cierre "Something went horribly wrong" en el carro (Android antiguo)

**Síntoma:** en el carro, el primer intento de YouTube después de cerrar la app a la fuerza mostraba
la pantalla roja de error con
`NoSuchMethodError: No static method encode(String, Charset) in class java.net.URLEncoder`,
desde `org.schabi.newpipe.extractor.utils.Utils.encodeUrlUtf8` (al cargar sugerencias / buscar).

**Causa:** NewPipeExtractor usa `URLEncoder.encode(String, Charset)`, que Android solo trae desde
la API 33. El teléfono la tiene; la unidad del carro no. Además el error es un `Error` (no una
`Exception`), así que los `catch (err: Exception)` no lo atrapaban y tumbaba la app.

**Arreglo:**

- *Core library desugaring* activado (`isCoreLibraryDesugaringEnabled = true` en
  `app/build.gradle.kts`, dependencia `coreLibraryDesugaring(libs.desugar.jdk.libs.nio)`,
  versión `desugar-jdk-libs = "2.1.4"` en `gradle/libs.versions.toml`; la variante `_nio` es la
  que usa la app NewPipe). El compilador reescribe la llamada a `j$/net/URLEncoder.encode`
  (verificado con `dexdump` en el APK), que funciona en cualquier versión de Android.
- Defensa extra: en `services/youtube/YouTube.kt` (búsqueda, sugerencias, `tryOrEmpty`, videos
  relacionados) y en `YouTubeEngine.load` (`services/radio/RadioEngine.kt`) se atrapa `Throwable`
  en lugar de `Exception`, después del `catch` de cancelación. Si en el futuro falta otro método
  del JDK, la búsqueda falla con mensaje o la canción da error, sin cerrar la app.

**Verificación:** compila, el teléfono arranca en frío sin cierres. Pendiente confirmar en el carro.

Commit: d91887f.

## 2026-12-13 — Búsqueda con desplazamiento infinito

**Problema:** una búsqueda mostraba como mucho unos 20 videos. `SearchInfo.getInfo` solo trae la
primera página de YouTube, y la app nunca pedía la siguiente (a veces eran menos de 20 porque se
descartan directos, canales y listas).

**Solución:** se guardan el `SearchQueryHandler` y el token `nextPage` de la búsqueda actual. Al
acercarse al final de la lista de resultados, se pide la página siguiente con
`SearchInfo.getMoreItems` y se agrega al final, con un indicador de carga como última fila. Se
detiene cuando YouTube ya no devuelve página siguiente.

- Una búsqueda nueva o Cancelar descarta la página que se estuviera cargando (`moreJob` +
  `searchGeneration`).
- Si una página no trae nada reproducible (solo directos o repetidos), se pide la siguiente, hasta
  `MORE_PAGES_PER_LOAD` páginas por carga, para que la lista no se quede atascada al final.
- Si falla una página, se conserva lo que hay; al alejarse del final y volver se reintenta.
- Se quitan los IDs repetidos entre páginas.
- Solo aplica a resultados de búsqueda; Sugerencias, Historial y Guardados no cambian.

| Archivo / valor                            | Cambio                                                          |
| ------------------------------------------ | --------------------------------------------------------------- |
| `services/youtube/YouTube.kt`              | `SearchState.Done(hasMore, loadingMore)`, `loadMoreResults()`   |
| `ui/view/home/YouTube.kt`                  | `YouTubeVideoList(onNearEnd, loadingMore)`, fila de carga final |
| `LOAD_MORE_THRESHOLD` (`ui/view/home`)     | 4 filas antes del final                                         |
| `MORE_PAGES_PER_LOAD` (`services/youtube`) | 3 páginas como máximo por carga                                 |

**Verificación:** en el teléfono, búsqueda "bachata": al desplazar siguen apareciendo títulos
nuevos mucho más allá de los primeros 20 (tres rondas de desplazamiento, títulos distintos en cada
una).

Commit: d91887f.

## 2026-12-13 — Tipos de búsqueda: Videos, Canciones, Listas, Álbumes

**Qué hace:** debajo del campo de búsqueda hay una fila de chips que elige qué busca YouTube:

- **Videos:** como antes (filtro `videos`).
- **Canciones:** búsqueda de YouTube Music (`music_songs`): pistas oficiales con título y artista
  limpios. Siguen siendo IDs de video de YouTube, así que se reproducen, guardan y envían a la TV
  igual que un video.
- **Listas de reproducción:** listas de YouTube (`playlists`).
- **Álbumes:** álbumes de YouTube Music (`music_albums`).

Las listas y los álbumes aparecen como filas con miniatura, nombre, autor / artista y una insignia
con el ícono y el número de elementos. Al tocar una se abre en la misma pestaña: encabezado con
Atrás, título y autor, un botón **Reproducir todo** en su propia fila y la lista de videos con
desplazamiento infinito (`PlaylistInfo.getMoreItems`). Tocar un video reproduce la lista desde ese
video. Atrás (botón o gesto) vuelve a los resultados.

- El chip elegido se recuerda (`youtube_search_kind`). Cambiarlo con una búsqueda en pantalla la
  repite con el tipo nuevo.
- Las entradas "[Private video]" / "[Deleted video]" de las listas se descartan.
- Una búsqueda nueva o Cancelar cierra la lista abierta.
- Sugerencias, Historial y Guardados no cambian (siempre videos).

**Tamaños de letra:** YouTube usaba estilos más grandes que las otras fuentes (título `titleLarge`,
segunda línea `titleMedium`, campo de búsqueda `headlineSmall`). Ahora usa los mismos que Radio:
título `titleMedium` en negrita, segunda línea `bodyMedium`, campo de búsqueda `titleMedium`. La
escala de letra global (Ajustes) se aplica igual a todas las fuentes.

| Archivo / valor                       | Cambio                                                                           |
| ------------------------------------- | -------------------------------------------------------------------------------- |
| `services/youtube/YouTube.kt`         | `SearchKind`, `Collection`, `ListState`, `openList` / `loadMoreList`             |
| `services/Settings.kt`                | `youtubeSearchKind` (`youtube_search_kind`, por defecto `Videos`)                |
| `ui/view/home/YouTube.kt`             | `YouTubeKindChips`, `YouTubeCollectionList`, `YouTubeOpenList`                   |
| `ui/view/home/YouTube.kt`             | `LoadMoreEffect` compartido por resultados, listas y álbumes                     |
| `i18n/*.toml`, `.phrasey/schema.toml` | Clave nueva `YouTubeVideos`; reutiliza `Songs`, `Playlists`, `Albums`, `PlayAll` |

**Verificación (teléfono):** Canciones "romeo santos" devuelve pistas con artista; Álbumes devuelve
álbumes y "Fórmula, Vol. 3" abre sus pistas; Listas "bachata clasica" muestra listas con número de
videos y abre la de 45; Atrás vuelve a los resultados; cambiar de chip repite la búsqueda. No se
probó Reproducir todo para no cambiar la cola del teléfono en uso.

Commit: d91887f.

## 2026-12-13 — Chips compactos, "Listas" y botón de búsqueda a la altura del campo

- Chips de tipo de búsqueda más bajos para dejar más espacio a la lista: altura 48dp → 36dp, texto
  `titleMedium` → `labelLarge`, separación 10dp → 8dp, espacio debajo 8dp → 4dp.
- El chip de listas usa la clave nueva `YouTubeKindPlaylists` ("Listas" en español); la clave
  `Playlists` ("Listas de reproducción") sigue igual en el resto de la app.
- El botón de buscar medía 64dp fijos y quedaba más alto que el campo de texto. Ahora la fila usa
  `height(IntrinsicSize.Min)` y el botón `fillMaxHeight()`, así toma la altura del campo. Lo mismo
  en la búsqueda de radio (`InternetRadio.kt`, antes 60dp).
- Las miniaturas de las filas respetan el ajuste "Miniaturas de las listas" (ver
  `docs/biblioteca.md`): ancho `YOUTUBE_THUMB_FRACTION` (0.4) y tope `YOUTUBE_THUMB_MAX_WIDTH`
  (260dp), ambos multiplicados por la escala.

**Verificación:** en el teléfono, chips "Videos · Canciones · Listas · Álbumes" más bajos; botón y
campo de búsqueda con la misma altura.

Commit: d91887f.

## 2026-12-13 — "Guardados" pasa a "Favoritos" con estrella

**Qué cambió:** la pestaña "Guardados" de YouTube se llama ahora "Favoritos" y usa la estrella, igual
que las canciones locales y las radios (antes: marcador / bookmark). En Ahora suena, el botón de un
video de YouTube es una estrella (rellena y en color de acento si ya está en Favoritos).

| Lugar                      | Antes                        | Ahora                              |
| -------------------------- | ---------------------------- | ---------------------------------- |
| Pestaña de YouTube         | "Guardados", `Bookmark`      | "Favoritos", `Star`                |
| Botón en Ahora suena       | `Bookmark` / `BookmarkAdded` | `Star` / `StarFilled`              |
| Mensaje con la lista vacía | "…toca el marcador…"         | "Toca la estrella en Ahora suena…" |

- No cambia lo guardado: la lista sigue en el mismo archivo (`SAVED_FILE`, `youtube.saved`) y el
  valor `YouTubePage.Saved` se mantiene porque es el que se recuerda como última pestaña.
- Textos: se quitaron `Saved` y `YouTubeSavedEmpty` (solo los usaba YouTube); nuevos
  `YouTubeFavorites` y `YouTubeFavoritesEmpty` (9 idiomas + schema).
- Archivos: `ui/view/Sources.kt` (`YouTubePage`), `ui/view/nowPlaying/BottomBar.kt`,
  `ui/view/home/YouTube.kt`.

**Verificación:** en el teléfono, la barra de YouTube muestra "Favoritos" con estrella y Ahora suena
la estrella para el video actual.

Commit: d91887f.

## 2026-12-13 — Con el video apagado YouTube descarga solo el audio

**Qué cambió:** antes, con el video apagado ("Espectro" o "Solo imagen"), YouTube seguía
descargando la pista de video aunque no la mostrara. Ahora, con el video apagado, se baja solo el
audio, así se ahorran datos móviles y batería en el carro.

| Situación                                        | Qué hace `YouTubeEngine`                                                                          |
| ------------------------------------------------ | ------------------------------------------------------------------------------------------------- |
| La canción empieza con el video apagado          | Carga solo el stream de audio (sin `MergingMediaSource`)                                          |
| La canción empieza con el video encendido        | Audio + video como antes                                                                          |
| Se apaga el video a mitad de canción             | Desactiva la pista de video (`setTrackTypeDisabled`): deja de bajarla y el audio sigue sin cortes |
| Se enciende el video y había video cargado       | Reactiva la pista de video                                                                        |
| Se enciende el video y la canción era solo audio | Recarga la canción con video en la misma posición (pausa breve mientras carga)                    |

- Archivo: `services/radio/RadioEngine.kt` (`YouTubeEngine`: `hasVideoSource`, `videoSettingJob`,
  `applyShowVideo`, `load`). Escucha `Settings.showVideo` mientras el motor vive y deja de
  escuchar en `release()`.
- La canción siguiente que ya estaba preparada también se recarga si se enciende el video.

**Verificación:** en el teléfono, con "Solo imagen" el proceso solo abrió el decodificador de audio
(`c2.android.aac.decoder`) y ninguno de video. Al pasar a "Video" registró "video turned on:
reloading", abrió `c2.qti.avc.decoder` y mostró la imagen del video, sin ANR. Se probó con la
canción en pausa; no se midió el consumo de datos ni se probó en el carro.

Commit: d91887f.

## 2026-12-13 — Base común con SoundCloud (`NewPipeSource`)

Para agregar SoundCloud sin duplicar código, casi todo `services/youtube/YouTube.kt` pasó a la clase
abstracta `services/youtube/NewPipeSource.kt` (búsqueda, listas, sugerencias, Historial, Favoritos,
`resolve`, inicialización de NewPipe). `YouTube` queda solo con lo propio de YouTube. El motor
`YouTubeEngine` se llama ahora `NewPipeEngine` y recibe la fuente. `SearchKind`, `StoredVideo`,
`SearchState`, `ListState` y `Collection` ahora son `NewPipeSource.*`. Los nombres de los archivos
guardados y de los ajustes de YouTube no cambian, así que el Historial y los Favoritos se
conservan. Detalle en [soundcloud.md](soundcloud.md).

- Cambio de comportamiento: al encender el video, una canción de YouTube que no tiene stream de
  video ya no se recarga para nada (`videoAvailable` en `NewPipeEngine`).

Commit: e75696a.

## 2026-12-13 — Duraciones de una hora o más como "1h33"

En las filas de resultados, una duración de una hora o más se muestra como "1h33" en lugar de
"01:33:05" (`badgeDuration` en `ui/view/home/YouTube.kt`), y la etiqueta nunca se parte en varias
líneas. Se hizo por las portadas cuadradas de SoundCloud ([soundcloud.md](soundcloud.md)), pero
aplica igual a YouTube.

Commit: e75696a.

## 2026-12-14 — Sugerencias sin fin

**Problema:** al elegir YouTube, la página que abre (Sugerencias) mostraba unas 20 filas y ahí
terminaba: las sugerencias eran solo los "relacionados" del último video reproducido (como mucho
`MAX_SUGGESTIONS`, 30) y nunca se pedían más, igual que pasaba antes con la búsqueda.

**Arreglo:** las sugerencias ahora siguen cargando al acercarse al final, como los resultados de una
búsqueda. Se toma la siguiente sugerencia de la lista que todavía no se usó como semilla, se piden
sus relacionados (`StreamInfo.relatedItems`) y se agregan los que no estaban, como encadena YouTube
la reproducción automática. Si una semilla no aporta nada nuevo, se prueba la siguiente (hasta
`MORE_PAGES_PER_LOAD` por carga). Termina al llegar a `MAX_SUGGESTIONS_TOTAL` o si no quedan
semillas. Al reproducir algo, la lista vuelve a empezar desde sus relacionados (como antes). Solo se
guardan en disco las primeras `MAX_SUGGESTIONS`. Vale también para SoundCloud (código compartido).

| Archivo                             | Cambio                                                                            |
| ----------------------------------- | --------------------------------------------------------------------------------- |
| `services/youtube/NewPipeSource.kt` | `loadMoreSuggestions()`, `suggestionsLoadingMore`, `suggestionsHasMore`, semillas |
| `ui/view/home/YouTube.kt`           | Sugerencias con `onNearEnd` y fila de "cargando más", como la búsqueda            |

| Constante                                 | Valor | Uso                                                  |
| ----------------------------------------- | ----- | ---------------------------------------------------- |
| `MAX_SUGGESTIONS_TOTAL` (`NewPipeSource`) | 500   | Largo máximo de la lista de sugerencias              |
| `MAX_SUGGESTIONS`                         | 30    | Sugerencias guardadas en disco (sin cambio)          |
| `MORE_PAGES_PER_LOAD`                     | 3     | Semillas a probar por carga si no aportan nada nuevo |

**Verificación:** compila limpio. No se pudo probar en el teléfono (no estaba conectado a la PC):
pendiente que el usuario confirme que al desplazar las sugerencias siguen apareciendo videos.

Commit: pendiente.
