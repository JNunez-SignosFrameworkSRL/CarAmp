# Arreglos pendientes (lista en Nextcloud)

## 2026-12-16 — Pantalla oculta "Arreglos pendientes"

### Para qué

Mientras usa la app, el usuario anota arreglos que no puede pedir en el momento. Quedan en un archivo
de Nextcloud que Claude lee para trabajarlos. Cuando un arreglo se publica en una versión, Claude lo
**borra** de la lista (decisión del usuario): la lista solo tiene lo que falta, y el historial de lo
hecho queda en `version.txt` (notas de cada versión).

### Dónde está la lista

- Archivo `PendingFixes.md` en la carpeta **`Pendientes`**, dentro de la carpeta de releases de
  Nextcloud.
- La carpeta tiene su **propio enlace con permiso de edición** (`CARAMP_FIXES_URL` en
  `secrets/secrets.txt`, compilado en `BuildConfig.FIXES_SHARE_URL`). Ese enlace solo llega a
  `Pendientes`: aunque alguien lo saque del APK, no puede tocar los releases. Se acepta que quien tenga
  el APK pueda leer o editar las notas.
- El enlace de solo lectura de los releases también deja **leer** `Pendientes` (es una subcarpeta);
  al usuario no le importa.

### Formato del archivo (Markdown, editable también desde la web de Nextcloud)

```
<!-- comentario de cabecera (se conserva tal cual) -->

## 2026-12-16 10:32:05 · Galaxy S25 Ultra
Texto del arreglo, una o varias líneas.

## 2026-12-15 22:10:41 · uis7862a
...
```

- Cada arreglo empieza con `## <yyyy-MM-dd HH:mm:ss> · <equipo>`. La fecha y hora es también su
  identificador (para editar o borrar). El equipo es el nombre del dispositivo
  (`Settings.Global device_name`) o el modelo.
- Más nuevo arriba. Lo que está antes del primer `## ` se conserva.

### Cómo se abre

Configuración → **mantener presionado "Actualizaciones" 5 segundos**. Mientras se mantiene no se
muestra nada (a pedido del usuario se quitó el círculo de progreso); al cumplirse los 5 s vibra corto y
abre la pantalla. Un toque normal sigue abriendo la
página de Actualizaciones, y soltar después de abrir la lista no cuenta como toque.

### La pantalla

- Arriba: cuadro de texto "Nuevo arreglo…" y botón **Agregar**.
- Debajo: una tarjeta por arreglo, del más nuevo al más viejo, con fecha · equipo, el texto y los
  botones **Editar** (edita en la misma tarjeta: Guardar / Cancelar) y **Borrar** (pide confirmación).
- Botón de recargar arriba a la derecha. Barra de progreso mientras sincroniza.
- Solo funciona en el release (el debug no lleva el enlace).

### Sincronización

- Cada cambio (agregar, editar, borrar) se guarda primero en una **cola local**
  (`Settings.pendingFixesQueue`, clave `pending_fixes_queue`), se muestra de inmediato y después se
  sube.
- Para subir: se lee el archivo con su **ETag**, se aplican los cambios de la cola y se guarda con
  `If-Match: <ETag>` (o `If-None-Match: *` si el archivo no existe). Si otro equipo guardó en el medio,
  Nextcloud responde **412**: se vuelve a leer y se reaplica la cola (hasta 4 intentos). Así el
  teléfono y el carro no se pisan. Probado contra el servidor: ETag viejo → 412, ETag actual → 204,
  crear cuando ya existe → 412.
- **Sin internet** (el carro): los cambios quedan en la cola, las tarjetas dicen "sin subir" y aparece
  el aviso en rojo. Se suben al abrir otra vez la pantalla o al iniciar la app (`Core.onCoreReady` →
  `pendingFixes.uploadQueued()`).

### Archivos

| Archivo                               | Cambio                                                                                   |
| ------------------------------------- | ---------------------------------------------------------------------------------------- |
| `services/PendingFixes.kt`            | Nuevo: leer / interpretar / escribir el Markdown, cola local, ETag e If-Match            |
| `ui/view/PendingFixesView.kt`         | Nuevo: pantalla con cuadro de texto y tarjetas                                           |
| `ui/view/Settings.kt`                 | `UpdatesTile`: toque abre Actualizaciones; 5 s presionado abren la lista (sin indicador) |
| `ui/view/Base.kt`                     | Ruta `PendingFixesViewRoute`                                                             |
| `Core.kt`                             | `pendingFixes`; sube la cola al iniciar                                                  |
| `services/Settings.kt`                | `pendingFixesQueue`                                                                      |
| `app/build.gradle.kts`                | `FIXES_SHARE_URL` desde `CARAMP_FIXES_URL`                                               |
| `i18n/*.toml`, `.phrasey/schema.toml` | 10 textos `PendingFixes*` en los 9 idiomas                                               |

### Verificación

- El enlace de `Pendientes` tiene permisos `RGDNVCK`. Se creó `PendingFixes.md` solo con el comentario
  de cabecera.
- Compila (`:app:compileReleaseKotlin`). Publicado en la `26.1216.0033` (el APK lleva solo los enlaces
  de lectura de releases y de `Pendientes`, no el de subida). Pendiente: probarlo en el teléfono (no
  estaba conectado al publicar).

Commit: 0da66fd.

## 2026-12-16 — Fotos en los arreglos pendientes

### Pedido (lista de pendientes)

"Permitir tomar fotos con el celular al registrar una mejora pendiente, como soporte visual."

### Cómo funciona

- Junto a **Agregar** hay dos botones: **cámara** (solo si el equipo tiene cámara: usa la app de
  cámara del sistema vía `TakePicture` y el `FileProvider` existente) e **imagen** (selector de fotos
  del sistema, útil para capturas de pantalla). También al editar un arreglo, y cada miniatura tiene una
  ✕ para quitarla.
- La foto se gira según su EXIF, se achica a 1600 px de lado mayor y se guarda como JPEG 85 %
  (`PendingFixes.preparePhoto`, con `ImageDecoder`) en `filesDir/pending-photos/`, con nombre
  `foto-<fecha>-<n>.jpg`.
- En el archivo, las fotos van debajo del texto del arreglo como líneas `![foto](foto-….jpg)`, y los
  archivos se suben a la misma carpeta `Pendientes` **antes** de guardar la lista que los nombra (sin
  conexión esperan en el equipo, como el texto). Al borrar un arreglo, o quitar una foto, el archivo
  también se borra del servidor.
- Las tarjetas muestran las fotos como miniaturas; tocar una la abre a pantalla completa.
- Un arreglo puede ser solo fotos, sin texto.
- Del lado de Claude: al leer la lista se bajan esas fotos y se miran junto con el texto.

| Archivo                               | Cambio                                                                            |
| ------------------------------------- | --------------------------------------------------------------------------------- |
| `services/PendingFixes.kt`            | `Fix.photos`, `Edit.photos`; preparar, subir y borrar fotos; formato `![foto](…)` |
| `ui/view/PendingFixesView.kt`         | Botones cámara / imagen, miniaturas con ✕, vista a pantalla completa              |
| `res/xml/update_paths.xml`            | Carpeta `pending-photos/` en el `FileProvider`                                    |
| `cli/icons/gen-faicons.mjs`           | Icono `Camera`                                                                    |
| `i18n/*.toml`, `.phrasey/schema.toml` | `PendingFixesTakePhoto`, `PendingFixesAddImage`, `PendingFixesPhotoFailed`        |

Compila. Publicado en 26.1216.1315; pendiente: probarlo en el equipo.

Commit: pendiente.
