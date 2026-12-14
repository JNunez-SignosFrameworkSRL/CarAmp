# SoundCloud dentro de CarAmp

## 2026-12-13 — SoundCloud como fuente

### Qué hace

**SoundCloud es una fuente más** (como Biblioteca, YouTube y Radio por internet): se elige con el
primer botón de la barra inferior ("Fuentes" → **SoundCloud**, ícono de nube con nota). Tiene las
mismas pestañas que YouTube: **Buscar**, **Historial** y **Favoritos**.

- **Buscar:** campo grande, chips **Pistas** / **Listas**, resultados con portada cuadrada, título,
  artista y duración. Desplazamiento infinito (páginas de 10). Al tocar un resultado se reproduce
  en Ahora suena con el resto de los resultados como cola. Una lista se abre y tiene "Reproducir
  todo".
- **Sugerencias** antes de buscar: pistas relacionadas con la última reproducida; si no hay, la
  lista "New & hot" de SoundCloud; si falla, una búsqueda "music".
- **Historial:** pistas reproducidas (máximo 100), con botón para borrarlo.
- **Favoritos:** la estrella de Ahora suena agrega o quita la pista de los Favoritos de SoundCloud.
- **Control remoto:** las pistas de SoundCloud viajan a la TV igual que los videos de YouTube
  (la TV necesita esta versión de CarAmp).
- Solo audio: en Ahora suena se ve la portada, con espectro si está activado. Los saltos de
  carpeta quedan atenuados, como con YouTube.

**Pistas "Go+" ocultas.** La mayoría de los lanzamientos de sellos grandes son "Go+": sin
suscripción SoundCloud solo entrega 30 segundos de vista previa, y reporta su duración como 30 s
exactos. Se ocultan de búsquedas, listas y sugerencias, porque una canción que se corta a los 30 s
en el carro parece un error. Una pista real de 30 s exactos también queda oculta (caso raro).

### Cómo funciona

Usa el mismo NewPipeExtractor que YouTube (`ServiceList.SoundCloud`), sin cuenta. Para no duplicar
código, la clase `YouTube` se partió en una base común y dos fuentes:

| Archivo                             | Qué tiene                                                                                                                         |
| ----------------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| `services/youtube/NewPipeSource.kt` | Base abstracta: búsqueda paginada, listas, sugerencias, Historial, Favoritos, `resolve`, inicialización única de NewPipe          |
| `services/youtube/YouTube.kt`       | Solo lo propio de YouTube: filtros de búsqueda, id de video, elección de streams H.264 + AAC                                      |
| `services/soundcloud/SoundCloud.kt` | Solo lo propio de SoundCloud: filtros `tracks` / `playlists`, clave desde el enlace, elección de stream, filtro de vistas previas |
| `services/radio/RadioEngine.kt`     | `YouTubeEngine` pasa a `NewPipeEngine(core, source, key, ...)`; reproduce HLS con `HlsMediaSource`                                |
| `ui/view/home/YouTube.kt`           | Las vistas reciben la fuente (`NewPipeSource`) en lugar de usar `core.youtube`; textos y forma de miniatura según la fuente       |

- **Ids:** `sc:<ruta del enlace>` (por ejemplo `sc:artista/pista`), uri `caramp-sc://track/<ruta
  codificada>`. La ruta sale del enlace de la pista: el id numérico de NewPipe para SoundCloud
  cuesta una petición de red por pista.
- **Streams:** se prefiere MP3 progresivo si existe; si no, HLS (AAC primero, luego MP3). En las
  pruebas de 2026-12 SoundCloud solo entregó **HLS AAC 96k** con segmentos fMP4 sin cifrar, que
  ExoPlayer reproduce con `media3-exoplayer-hls` (ya estaba incluido por la radio). Los enlaces
  firmados se guardan como máximo 10 minutos (parámetro `expires`); si un segmento falla a mitad
  de canción se vuelven a pedir y se retoma en la misma posición, igual que con YouTube.
- **Video:** con SoundCloud el motor nunca recarga al encender el video (`videoAvailable`), porque
  no hay video.
- **Ajustes nuevos:** `soundcloud_last_page` (última pestaña) y `soundcloud_search_kind` (Pistas por
  defecto). La fuente se guarda en `media_source` con el valor `SoundCloud`.
- **Archivos guardados:** `soundcloud_history.json`, `soundcloud_saved.json`,
  `soundcloud_suggestions.json` en `filesDir`. Los de YouTube no cambian de nombre.
- **Puntos de conexión:** `Core.soundcloud` y `Core.newPipeSourceOf(songId)` (YouTube, SoundCloud o
  nada), usados por `SongRepository.get` / `getArtworkUri`, `Radio.folderJumpSupported`, el escaneo
  de silencio (se salta), `RemoteClient` / `RemoteServer`, la estrella de `BottomBar` y
  `FullscreenSpectrum`.
- **Ícono:** `FaIcons.CloudMusic` (`cloud-music`, agregado al `MAP` de `cli/icons/gen-faicons.mjs`).
- **Textos (9 idiomas):** `SoundCloud`, `SearchSoundCloud`, `SoundCloudHint`,
  `SoundCloudSearchFailed`, `SoundCloudHistoryEmpty`, `SoundCloudFavoritesEmpty`, `SoundCloudTracks`.

### Ajustes de la lista tras probar en el teléfono

- **Duración que mostraba "0":** en la portada cuadrada (más angosta que la miniatura 16:9) el texto
  "05:15" se partía en varias líneas y solo se veía el primer "0". Ahora la etiqueta es de una sola
  línea (`maxLines = 1`, `softWrap = false`), y en portadas cuadradas usa `labelMedium` con menos
  margen.
- **Portada cuadrada más grande:** su ancho relativo a una miniatura 16:9 de la misma altura nunca
  baja de `SQUARE_THUMB_MIN_SCALE = 0.85` (antes 0.5625: quedaba muy chica).
- **Duraciones de una hora o más** se muestran como "1h33" (`badgeDuration`): "01:33:05" no cabía
  en la portada cuadrada. Aplica también a las filas de YouTube.
- **Etiqueta del botón de fuente:** se achica para caber (igual que las pestañas, `railLabelFit`) en
  lugar de cortarse como "SoundCl…" (`SourceButton` en `ui/view/Sources.kt`).

### Verificación

Teléfono (SM-S938B), 2026-12-13:

- Hoja Fuentes con SoundCloud; al elegirla, pestañas Buscar / Historial / Favoritos, chips Pistas /
  Listas y sugerencias ("New & hot") con portadas.
- Búsqueda "hugel": resultados con portada, artista y duración (incluidos sets de 1h33 y 3h01).
- Reproducción de una pista HLS: arrancó en pocos segundos, cola con el resto de los resultados
  (4/11), saltos de carpeta atenuados, adelantar a 2:39 funcionó, "siguiente" pasó a la pista 5/11.
- La estrella de Ahora suena agregó la pista a Favoritos de SoundCloud; Historial mostró las pistas
  reproducidas con la actual resaltada. Los Favoritos de YouTube siguen separados y sin cambios.
- YouTube siguió reproduciendo normal con la base común.
- El extractor también se probó en la PC (v0.27.1): búsqueda + página 2, streams (HLS AAC 96k, fMP4
  sin cifrar), relacionadas, listas y "New & hot".
- No probado: en el carro, envío a la TV, abrir una lista de SoundCloud en el teléfono.

Commit: pendiente.
