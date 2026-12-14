# Biblioteca: vista Árbol y carátula por defecto

## 2026-12-12 — Navegador de carpetas en la pestaña Árbol

Pedido: navegar las carpetas jerárquicamente, con un ícono para ir al inicio que muestre las
carpetas de adentro, y al entrar a una mostrar sus pistas o subcarpetas.

Antes la pestaña Árbol era `SongTreeList`: una lista plana agrupada por carpeta, sin subir ni bajar
de nivel. Ahora `TreeView` es un navegador:

- **Inicio** = la primera carpeta de la biblioteca que tiene canciones o más de una subcarpeta (se
  saltan cadenas como `storage/emulated/0`).
- Barra superior: botón **Inicio**, botón **Subir** (deshabilitado en el inicio) y la ruta desde el
  inicio como botones (tocar uno salta a esa carpeta; la última va resaltada en el color de acento).
- Contenido: primero las subcarpetas (orden alfabético, con "N carpetas · N canciones" contando lo
  que hay debajo y un botón ▶ que reproduce todo lo de adentro, subcarpetas incluidas), después las
  canciones de la carpeta (orden de canciones del usuario). Tocar una canción reproduce las de esa
  carpeta desde ella.
- Atrás del sistema sube un nivel; en el inicio hace lo normal.
- La carpeta abierta se recuerda en `tree_browser_path` (ruta relativa a la raíz, "a/b/c"), también
  al reiniciar. Si la carpeta ya no existe tras un reescaneo, vuelve al inicio.
- El árbol se reconstruye cuando cambia la biblioteca (`groove.song.id`), igual que en Carpetas.
- `SongTreeList` y `last_disabled_tree_paths` quedan sin uso en esta pestaña.

## 2026-12-12 — Carátula por defecto en el color de acento

Pedido: la imagen central (la que se ve al reproducir algo sin carátula) era naranja fijo; debe
cambiar con el color de acento de la app.

- La carátula por defecto ya no se carga del recurso `artwork_placeholder.xml` (gradiente naranja
  fijo). `Assets.placeholderBitmap()` la dibuja en tiempo de ejecución: gradiente de arriba abajo
  (acento aclarado 35 %, acento, acento oscurecido 55 %) con las mismas 9 barras blancas del ícono,
  512 × 512, en caché mientras el acento no cambie.
- `Assets.accent` (estado de Compose) lo actualiza `CoreTheme` con `colorScheme.primary` (también
  con Material You). Como las imágenes leen ese estado al armar su petición, se redibujan al cambiar
  el acento.
- `createHandyImageRequest` cambia la uri del recurso (canciones sin carátula) y el fallback por el
  bitmap; `createPlaceholderImageRequest` (carpetas, listas) y `RadioArtworkCacher` (notificación)
  usan el mismo bitmap.
- Hasta que la UI arranca se usa el naranja original (`DEFAULT_ACCENT`). La uri que se pasa a la
  sesión multimedia (`getDefaultArtworkUri`) sigue apuntando al recurso naranja.

### Archivos y valores clave

| Archivo                                | Qué                                                                       |
| -------------------------------------- | ------------------------------------------------------------------------- |
| `ui/view/home/Tree.kt`                 | Navegador de carpetas (`FolderBrowserBar`, `FolderContents`, `FolderRow`) |
| `services/Settings.kt`                 | `tree_browser_path`                                                       |
| `ui/helpers/Assets.kt`                 | `accent`, `placeholderBitmap()`, `isPlaceholderUri`, `isPlaceholderId`    |
| `ui/helpers/UserInterface.kt`          | `createHandyImageRequest` usa el bitmap del acento                        |
| `ui/theme/Theme.kt`                    | `CoreTheme` actualiza `Assets.accent`                                     |
| `services/radio/RadioArtworkCacher.kt` | Carátula por defecto de la notificación = bitmap del acento               |
| `.phrasey/schema.toml`, `i18n/*.toml`  | `FolderUp`                                                                |

### Verificación

- Compila e instala. El teléfono estaba bloqueado con PIN: **pendiente** ver el navegador y la
  carátula en otro color de acento.

Commit: pendiente.

## 2026-12-13 — Título y artista en una línea con desplazamiento

**Qué cambió:** en las filas de canciones, el título y el artista ocupan una sola línea cada uno.
Si el texto es más ancho que su espacio, se desplaza de lado (marquesina), cada línea por su
cuenta; si cabe, queda quieto. Antes se partían en dos líneas o se cortaban con "…".

Aplica a las tres fuentes para que se vean igual:

| Fila                                    | Archivo                         |
| --------------------------------------- | ------------------------------- |
| Canciones de la biblioteca (`SongCard`) | `ui/components/SongCard.kt`     |
| Emisoras de radio (`RadioStationRow`)   | `ui/view/home/InternetRadio.kt` |
| Videos / canciones de YouTube           | `ui/view/home/YouTube.kt`       |
| Listas y álbumes de YouTube             | `ui/view/home/YouTube.kt`       |

- Componente nuevo `ui/components/MarqueeText.kt`: `Text` de una línea, sin ajuste, con
  `basicMarquee` infinito. `MARQUEE_DELAY_MS` = 1500 ms de pausa antes de empezar y entre vueltas.
- El encabezado de una lista / álbum abierto sigue en dos líneas (no es una fila de canción).

**Verificación:** en el teléfono, resultados de YouTube: los títulos largos se desplazan y los
cortos ("Bachata", "Bachata MIX 2026") quedan quietos; el artista se desplaza aparte. Biblioteca y
radio usan el mismo componente (compila; no revisado en pantalla).

Commit: pendiente.

## 2026-12-13 — Ajuste "Miniaturas de las listas"

**Qué hace:** en Configuración → Apariencia → Tamaños de texto e interfaz hay un control nuevo,
"Miniaturas de las listas", de ×0.5 a ×1.5 en pasos de 0.25 (por defecto ×1). Cambia el tamaño de
las miniaturas en las filas de canciones de las tres fuentes, para dejar más espacio al texto o
ver más grande la imagen. "Reiniciar" también lo vuelve a ×1.

| Fila                                    | Tamaño a ×1                        |
| --------------------------------------- | ---------------------------------- |
| Canciones de la biblioteca (`SongCard`) | 45dp                               |
| Emisoras de radio (`RadioStationRow`)   | 64dp                               |
| Videos / listas / álbumes de YouTube    | 40% del ancho, máximo 260dp (16:9) |

- Ajuste `listThumbnailScale` (`list_thumbnail_scale`) en `services/Settings.kt`.
- `UiSizeSlider` (`AppearanceSettingsView.kt`) acepta ahora rango y pasos propios; los demás
  controles siguen en ×0.5–×3.
- Clave de texto nueva `SizeThumbnails`.

**Verificación:** en el teléfono, a ×0.5 las miniaturas de YouTube quedan a la mitad y los
títulos ganan ancho. Biblioteca y radio no revisadas en pantalla. A ×0.5 la etiqueta de duración
tapa buena parte de la miniatura de YouTube.

Commit: pendiente.
