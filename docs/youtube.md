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

Commit: 0da66fd.

## 2026-12-16 — Al limpiar la búsqueda, el cursor queda en el cuadro

### Pedido (lista de pendientes)

"En el buscador de YouTube, si ya tenía algo escrito y le doy a la X para limpiar, el foco debería
quedar en el cuadro de texto para escribir sin tener que tocarlo de nuevo."

### Cambio

Después de buscar, el cuadro pierde el foco (se cierra el teclado), y la X solo borraba el texto. Ahora
la X borra, devuelve el foco al cuadro (`FocusRequester.requestFocus()`) y abre el teclado
(`LocalSoftwareKeyboardController.show()`). Se aplicó igual en todos los buscadores con X:

| Archivo                         | Cuadro                               |
| ------------------------------- | ------------------------------------ |
| `ui/view/home/YouTube.kt`       | Búsqueda de YouTube y SoundCloud     |
| `ui/view/home/InternetRadio.kt` | Búsqueda de radio y filtro de países |
| `ui/view/Search.kt`             | Búsqueda de la biblioteca            |

En `Search.kt` el `FocusRequester` ahora va en `remember` (antes se creaba uno nuevo en cada
recomposición).

### Verificación

- Compila. Pendiente: probarlo después de publicar.

Publicado en 26.1216.0124. Commit: pendiente.

## 2026-12-16 — Descargar canciones y videos a la biblioteca (YouTube y SoundCloud)

### Pedido

Una opción **Descargar** en el ⋮ de abajo de Reproduciendo (donde están Favoritos, Reproducir
siguiente…) para canciones que no son locales: solo audio o el video completo, a una subcarpeta de la
música local, elegible en cada descarga y recordando la última. Formato de audio: .m4a (sin
convertir). Subcarpeta por defecto: "Descargas".

### Cómo funciona

- **Dónde aparece:** en el menú de canción (`SongDropdownMenu`), solo para canciones de YouTube o
  SoundCloud: el ⋮ de abajo de Reproduciendo y el menú de la canción en la cola. Radio no (es en
  vivo).
- **Diálogo:** "Solo audio (.m4a)" y, en YouTube, "Video completo (.mp4)"; abajo la carpeta con
  "Cambiar". El tipo y la carpeta elegidos la última vez vienen preseleccionados
  (`download_kind`, `download_folder`).
- **Carpeta:** selector propio (grande, escalado), con las carpetas de la biblioteca como raíces;
  se entra en subcarpetas, se crean nuevas ("Nueva carpeta", sugiere "Descargas") y "Guardar aquí".
  La biblioteca solo tiene permiso de **lectura** sobre sus carpetas, así que la primera vez que se
  usa una se abre el selector del sistema en esa carpeta para dar permiso de **escritura** (tocar
  "Usar esta carpeta"; se guarda para siempre). La primera vez que se elige carpeta entra directo a
  `Descargas` (la crea si falta). Si la carpeta no está dentro de la biblioteca, avisa que no va a
  aparecer en la música local.
- **Descarga** (`services/download/Downloads.kt`), de a una, en orden:
  1. pide URLs nuevas (`NewPipeSource.resolveDownload`): YouTube = el mismo video H.264 hasta 1080p y
     el audio AAC que se reproducen; SoundCloud = el progresivo, o HLS prefiriendo MP3;
  2. baja en rangos de 1 MB (YouTube frena las descargas sin rango, igual que en
     `ChunkedDataSource`), con reintentos; HLS: une los segmentos (rechaza HLS cifrado);
  3. `MediaMuxer`: video + audio en un .mp4; el .m4a de YouTube (MP4 fragmentado, DASH) se reescribe
     como .m4a normal para que la duración se lea bien;
  4. escribe título, artista y portada (miniatura pasada a JPEG) con TagLib: función nueva
     `writeMetadata` en metaphony (`AudioMetadataParser.cpp`, regla `-keep` agregada);
  5. copia a la carpeta como "Artista - Título.m4a/.mp4" (si el título ya trae " - ", solo el
     título) y agrega **ese archivo** a la biblioteca sin reescanear (`MediaExposer.addFile`; su ruta
     es el id del documento, la misma que arma un escaneo completo).
- **En segundo plano:** `DownloadService` (servicio en primer plano tipo `dataSync`, permiso
  `FOREGROUND_SERVICE_DATA_SYNC`) mantiene la app viva mientras hay descargas, con la notificación de
  progreso ("Descargando: …", %, cuántas en cola). Al terminar: notificación y aviso "Descargado: …"
  o "No se pudo descargar: …".

### Archivos

| Archivo                                                   | Cambio                                                                |
| --------------------------------------------------------- | --------------------------------------------------------------------- |
| `services/download/Downloads.kt`                          | Nuevo: cola, descarga por rangos / HLS, mux, tags, guardado SAF       |
| `services/download/DownloadService.kt`                    | Nuevo: servicio en primer plano mientras hay descargas                |
| `services/download/DownloadNotifier.kt`                   | Nuevo: canal y notificaciones de progreso y fin                       |
| `ui/components/DownloadDialog.kt`                         | Nuevo: diálogo, selector de carpeta y helpers SAF (`DownloadFolders`) |
| `ui/components/SongCard.kt`                               | "Descargar" en `SongDropdownMenu` para canciones en línea             |
| `services/youtube/NewPipeSource.kt`                       | `resolveDownload`, `pickDownload`, `Streams.audioSuffix`              |
| `services/youtube/YouTube.kt`, `soundcloud/SoundCloud.kt` | Sufijo del audio; SoundCloud prefiere MP3 en HLS para descargar       |
| `services/groove/MediaExposer.kt`                         | `addFile(uri)`: agrega un archivo sin escaneo completo                |
| `metaphony/.../AudioMetadataParser.cpp` y `.kt`           | `writeMetadata` / `AudioMetadataParser.write`                         |
| `services/Settings.kt`, `Core.kt`                         | `download_folder`, `download_kind`; `core.downloads`                  |
| `AndroidManifest.xml`                                     | Permiso `FOREGROUND_SERVICE_DATA_SYNC` y el servicio                  |
| `cli/icons/gen-faicons.mjs`                               | Iconos `Download`, `FileAudio`, `FileVideo`, `FolderPlus`             |
| `i18n/*.toml`, `.phrasey/schema.toml`                     | 16 cadenas `Download*` en los 9 idiomas                               |

### Verificación

- Compila (Kotlin y la parte nativa; `libmetaphony.so` trae `writeMetadata` en arm64 y armv7).
- Pendiente: probarlo en el teléfono después de publicar (descarga de audio, de video, permiso de
  carpeta, que aparezca en la música local con portada).

Publicado en 26.1216.0124. Commit: pendiente.

## 2026-12-16 — Más buffer y lo cargado se ve en la barra de progreso

### Pedido (lista de pendientes)

"Que YouTube haga buffering de la canción para evitar interrupciones, y mostrar en la barra de progreso
hasta dónde tocó y el buffer atenuado en la misma barra."

### Cambio

- **Buffer:** `NewPipeEngine` (YouTube y SoundCloud) cargaba hasta 2 minutos por delante. Ahora
  `MIN_BUFFER_MS` = `MAX_BUFFER_MS` = 15 minutos: con solo audio (≈1 MB por minuto) es en la práctica
  la canción entera, así que un corte de señal largo no la frena. Con video el tope es
  `TARGET_BUFFER_BYTES` = 64 MB (`setPrioritizeTimeOverSizeThresholds(false)`), unos minutos de 1080p,
  para no gastar demasiada memoria (el valor por defecto de ExoPlayer para video era 128 MB).
- **Barra:** `RadioEngine.bufferedPosition` (nuevo, -1 por defecto = no aplica: archivos locales y
  radio en vivo); `NewPipeEngine` lo copia de `player.bufferedPosition` en el mismo sondeo de 100 ms que
  la posición. `RadioPlayer.PlaybackPosition` lleva `buffered` y `bufferedRatio`, y la barra de
  Reproduciendo dibuja lo cargado en el color de acento con transparencia (`BUFFERED_ALPHA` = 0,35)
  debajo de lo reproducido.

| Archivo                             | Cambio                                                 |
| ----------------------------------- | ------------------------------------------------------ |
| `services/radio/RadioEngine.kt`     | `bufferedPosition`; buffer de 15 min con tope de 64 MB |
| `services/radio/RadioPlayer.kt`     | `PlaybackPosition.buffered` y `bufferedRatio`          |
| `ui/view/nowPlaying/BodyContent.kt` | La barra dibuja lo cargado atenuado                    |

Compila. Publicado en 26.1216.1315; pendiente: probarlo en el equipo.

Commit: pendiente.


## 2026-12-16 — Descargas rechazadas (HTTP 403) hasta reiniciar la app

### Problema

Después de un rato de uso, todas las descargas terminaban en "No se pudo descargar". En el log del
teléfono: `Downloads: retrying after HTTP 403` tres veces y luego el fallo. Al cerrar y volver a abrir
la app, la misma descarga funcionaba.

### Causa

Desde la PC (por el mismo hotspot del teléfono) los mismos enlaces y encabezados funcionaban, así que
no era la red ni la forma del pedido. Lo que un reinicio borra es el estado en memoria de NewPipe
Extractor: el código del reproductor JavaScript de YouTube ya descargado (funciones de firma y del
parámetro `n`), su caché de parámetros y la versión del cliente. Cuando YouTube cambia su reproductor,
ese estado queda viejo y todos los enlaces nuevos salen rechazados con 403.

### Cambio

- `NewPipeSource.resetSession()`: borra los streams cacheados. `YouTube` además llama a
  `YoutubeJavaScriptPlayerManager.clearAllCaches()` y `YoutubeParsingHelper.resetClientVersion()`
  (como mucho una vez cada `MIN_RESET_GAP_MS` = 20 s).
- Descargas (`Downloads.kt`): un 403 lanza `Refused` (sin reintentar el mismo enlace). `run()` reinicia
  la sesión, borra lo bajado y vuelve a empezar **una vez** con enlaces nuevos. Cada intento está en
  `download()`. Un 403 deja en el log host, protocolo, parámetros del enlace (sin firmas),
  encabezados y el inicio de la respuesta (`logRefusal`).
- El aviso de fallo dice el paso y el motivo, p. ej. "(audio: HTTP 403 at byte 0)".
- Reproducción (`RadioEngine.kt`, `NewPipeEngine.onPlayerError`): si el error es un 403
  (`isRefused`), reinicia la sesión en vez de solo invalidar la canción, y reintenta aunque la canción
  no haya llegado a empezar (hasta `MAX_RECOVERIES`).

### Archivos

| Archivo                             | Cambio                                                      |
| ----------------------------------- | ----------------------------------------------------------- |
| `services/youtube/NewPipeSource.kt` | `resetSession()`                                            |
| `services/youtube/YouTube.kt`       | `resetSession()` con los cachés de NewPipe Extractor        |
| `services/download/Downloads.kt`    | `Refused`, reintento con sesión nueva, `step`, `logRefusal` |
| `services/radio/RadioEngine.kt`     | `isRefused`; recuperación tras 403 también al inicio        |

### Verificación

Compila (`compileReleaseKotlin`). Sin probar en el teléfono: el fallo aparece solo después de un rato
de uso. Publicado en 26.1216.2051.

Commit: pendiente.


## 2026-12-16 — La carga sigue después de que vuelve internet

### Pedido

Una canción de YouTube cargó por delante, se cortó internet y siguió sonando con lo cargado, pero al
volver la conexión no siguió cargando.

### Causa

Al reconectar, el teléfono recibe otra IP pública, y YouTube ata cada enlace de stream a la IP que lo
pidió. ExoPlayer reintenta el mismo rango cada 5 s para siempre, pero con el enlace viejo cada intento
recibe 403, así que el buffer no crece. Solo cuando se agotaba lo cargado saltaba el error y la
recuperación de `onPlayerError` volvía a resolver (con corte).

### Cambio

- `ChunkedDataSource`: nueva `LinkRefresher` y `Links` (compartida por todas las fuentes de una carga,
  vía `Factory(refresher = ...)`). Si abrir un rango da 403, pide un enlace nuevo del mismo stream y
  abre el mismo rango con él; los rangos siguientes ya usan el nuevo (`Links.current`). Como mucho un
  cambio cada `MIN_REFRESH_GAP_MS` = 10 s por enlace; si no hay reemplazo, el error sigue como antes.
- `NewPipeEngine.freshLink` (`RadioEngine.kt`): reinicia la sesión (`resetSession`), resuelve de nuevo
  y devuelve el enlace equivalente (audio o video). Solo lo acepta si `itag` y `clen` coinciden (mismo
  archivo, mismos offsets); si no, devuelve null y queda la recuperación de siempre.
- SoundCloud en HLS no usa `ChunkedDataSource`, así que no cambia.

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1216.2051. Falta probar: reproducir, cortar internet hasta que
cambie la IP, reconectar y ver que la parte cargada (atenuada) de la barra vuelve a crecer.

Commit: pendiente.


## 2026-12-21 — Menú ⋮ por canción y listas propias con YouTube / SoundCloud

### Pedido (lista de pendientes)

- "Poder mover a play next en YouTube" (desde el S23 Ultra de Alexandra).
- Enviar la canción de YouTube o SoundCloud que suena a una lista propia; si no hay ninguna, pedir el
  nombre; si hay, elegir cuál. El usuario prefirió un ⋮ por canción en vez de mantener presionado.

### Cambio

- `YouTubeResultRow` (`ui/view/home/YouTube.kt`): un ⋮ en cada fila (resultados, Sugerencias,
  Historial, Favoritos y listas abiertas) abre `SongDropdownMenu`, el mismo menú de las canciones
  locales. Va en un círculo oscuro en la esquina superior derecha de la portada (la duración queda
  abajo): al final de la fila le quitaba demasiado ancho al título.
- `SongDropdownMenu` (`ui/components/SongCard.kt`): para canciones en línea, Favorito usa los
  Favoritos de su fuente (`toggleSaved`), como la estrella de Reproduciendo; antes iba a los Favoritos
  de la biblioteca, que solo guardan archivos locales, y no hacía nada.
  "Ver artista" y "Ver artista del álbum" no aparecen para canciones en línea: abrían una página
  vacía de la biblioteca local.
- Las listas guardan rutas de archivo. Una canción en línea tiene ruta `youtube/<id>` o
  `soundcloud/<id>`, que `Playlist.getSongIds` no reconocía, así que se perdía. Ahora:
  - `NewPipeSource.songIdOfPath` y `Core.onlineSongIdOfPath` convierten esa ruta en el id.
  - `NewPipeSource.keep` guarda título, artista y portada en `<fuente>_kept.json`, para que la lista
    las muestre después de reiniciar. Lo llama `PlaylistRepository.create` / `update`
    (`keepOnline`).
- `AddToPlaylistDialog`: sin listas, abre directo "Nueva lista"; la lista nueva se crea ya con la
  canción y el diálogo se cierra.
- En ese diálogo, el ⋮ de cada lista muestra solo Renombrar y Eliminar (`PlaylistDropdownMenu` con
  `picking = true`). Reproducir, cola, exportar y demás siguen en el ⋮ de la pantalla de listas.

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1221.2223.

Commit: pendiente.

## 2026-12-21 — Búsqueda de música compartida (Local, YouTube, SoundCloud)

### Pedido (lista de pendientes)

Una búsqueda de música se comparte entre Música local, YouTube y SoundCloud; la radio tiene su
búsqueda propia. Al cambiar de pestaña busca solo (decisión del usuario).

### Cambio

- `Core.musicQuery`: el texto compartido. `NewPipeSource.query` y `setQuery` usan ese flujo en vez de
  uno propio por fuente; la búsqueda local (`ui/view/Search.kt`) empieza con él y lo actualiza al
  escribir. La radio (`Stations.query`) no cambia.
- `NewPipeSource.lastSearched` recuerda lo último buscado en esa fuente. `followSharedQuery()`, llamado
  al abrir la búsqueda de YouTube / SoundCloud, busca si el texto cambió en otra pestaña, o vuelve a las
  sugerencias si se borró.

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1221.2223.

Commit: pendiente.

## 2026-12-21 — Las sugerencias no cambian al agregar a la cola

La canción siguiente se resuelve por adelantado y eso reemplazaba las sugerencias mientras se elegían
canciones. Ahora `NewPipeSource.resolve` las cambia solo si la canción es la que suena; las demás esperan
en `relatedAhead` hasta que se reproducen (`recordPlayed`).

Commit: pendiente.
