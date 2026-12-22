# Actualizaciones automáticas (Nextcloud)

## 2026-12-14 — CarAmp se actualiza solo desde la carpeta de Nextcloud

### Qué hace

Cada release se guarda en una carpeta compartida de Nextcloud con el nombre
`CarAmp-YY.MDD.HHMM.apk` (por ejemplo `CarAmp-26.1214.2242.apk`). Al abrir la app (si "Buscar
actualizaciones" está activo, que ahora es lo predeterminado) CarAmp lista esa carpeta, toma el
archivo de versión más alta y, si es más nuevo que la versión instalada, muestra el diálogo
**"Nueva versión disponible"** con **Actualizar** / **Más tarde**:

1. Descarga el APK a la caché (`cache/updates/`) con barra de progreso.
2. Comprueba que el APK es `com.junior0310.caramp` y que está firmado con **la misma clave** que la
   app instalada; si no, lo borra y avisa ("no está firmado con la clave de CarAmp"). Esto importa
   porque el enlace público permite subir archivos a cualquiera que lo tenga.
3. Abre el instalador de Android. Android **siempre pide confirmar** la instalación; actualizar sin
   preguntar solo es posible con root o como app de administración del dispositivo.
4. La primera vez en cada equipo, Android pide permitir que CarAmp instale apps ("Instalar apps
   desconocidas"); la app abre esa pantalla y avisa que después hay que tocar Actualizar otra vez
   (el APK ya descargado no se vuelve a bajar). En la caja de TV puede pedir el PIN.

En Ajustes → Actualizaciones, el botón **"Buscar actualizaciones ahora"** revisa en el momento y
muestra el estado (versión instalada, revisando, ya tienes la última, hay una nueva, error).
Reemplaza el interruptor de Symphony "Notificarme sobre las actualizaciones", que consultaba
releases de GitHub de un repositorio que no existe.

Solo las compilaciones **release** se actualizan (el debug es otro paquete con otra clave), y solo si
el APK se compiló con el enlace de la carpeta.

### Historial de versiones (`version.txt`)

`releases/version.txt` (en git) se publica en la carpeta como `version.txt`. Formato: una línea con
solo la versión (`26.1214.2353`) y debajo sus cambios con `- `; la más nueva arriba; las líneas con
`#` no se muestran. `Updater.loadHistory()` lo lee (404 = sin notas) y `Updater.parseHistory()` lo
ordena de la más nueva a la más vieja. El updater ignora este archivo al buscar APKs.

- **Ventana "Nueva versión disponible"** (`UpdateDialog`): título en dos líneas centradas, el texto y
  debajo solo la versión nueva (mismo tamaño que el título, color de acento); el cuerpo dice "Versión actual …" y, bajo
  **Novedades**, los cambios de todas las versiones más nuevas que la instalada.
- **Historial de actualizaciones** (`UpdateHistoryDialog`): todas las versiones con sus cambios; la
  instalada aparece marcada "· Instalada".
- Ambas usan `ReleaseNotesList` (`ui/components/ReleaseNotes.kt`).

### Configuración → Actualizaciones

Grupo nuevo al final de Configuración (dice solo "Actualizaciones", sin subtítulo), que abre
`UpdateSettingsView`:
"Buscar actualizaciones al abrir la app" (interruptor), "Buscar actualizaciones ahora" (con el estado)
y "Historial de actualizaciones". Se quitó la tarjeta de Symphony "considera contribuir".

### Menú ⋮ de la pantalla principal

Al final del menú de tres puntos, debajo de Reescanear y Ajustes y separada por una línea, queda
**Versión 26.1215.0005** (la instalada): abre el diálogo **Versión** con la versión, el tipo de
compilación (release / debug), el paquete, cuándo se instaló y el estado de las actualizaciones, con el
botón **Buscar actualizaciones**.

En la `26.1214.2309` / `2353` el menú también tenía "Buscar actualizaciones" e "Historial de
actualizaciones"; desde la `26.1215.0005` (pedido del usuario) esas dos viven solo en Configuración →
Actualizaciones, y esa página ya no tiene la opción "Versión …" (está en el menú).

Buscar actualizaciones desde Configuración o desde el diálogo Versión muestra un aviso cuando no hay
nada nuevo ("Ya tienes la última versión"), cuando falla, o cuando la app no es release.

### Comparación de versiones

`YY.MDD.HHMM` se compara parte por parte como números: `26.1214.2242` < `26.1215.0900` <
`27.105.0830` (dentro de un año, enero `105` < diciembre `1214`).

### El enlace no está en git

La misma carpeta tiene **dos enlaces públicos**, los dos en `secrets/secrets.txt` (la carpeta
`secrets/` está en `.gitignore`):

- `CARAMP_UPDATE_URL`: enlace de **solo lectura** (permisos `RG`). La compilación lo pone en
  `BuildConfig.UPDATE_SHARE_URL`; es el único que va dentro del APK.
- `CARAMP_UPLOAD_URL`: enlace con permiso de **subir y borrar** (`RGDNVCK`). Solo se usa para publicar
  y **nunca** va en el APK: cualquiera que reciba la app podría sacarlo y borrar los releases.

Desde la `26.1214.2340` el APK lleva solo el de lectura (verificado buscando los dos tokens en los
`classes*.dex`). Las versiones anteriores (2242 a 2309) traían el de escritura; leen la misma carpeta,
así que se actualizan igual y quedan con el de lectura. La app usa el WebDAV público de Nextcloud: `PROPFIND <servidor>/public.php/dav/files/<token>/` para listar y
`GET` del mismo camino + nombre para descargar, sin usuario ni contraseña.

### Publicar una versión

Después de `assembleRelease` (ver `instalacion-y-firma.md`), el APK universal se sube a la carpeta
**dos veces**, con el token de `CARAMP_UPLOAD_URL`:

```bash
curl -T APK/CarAmp-<versión>.apk "<servidor>/public.php/dav/files/<token>/CarAmp-<versión>.apk"
curl -T APK/CarAmp.apk "<servidor>/public.php/dav/files/<token>/CarAmp.apk"
curl -T releases/version.txt "<servidor>/public.php/dav/files/<token>/version.txt"
```

Antes de subir, se agrega arriba en `releases/version.txt` el bloque de la versión nueva con sus
cambios (la versión se conoce al terminar de compilar).

- `CarAmp-<versión>.apk`: el historial; de ahí lee el updater (solo nombres con versión).
- `CarAmp.apk`: siempre la última. Se **sobrescribe** con el mismo nombre en la misma carpeta, así
  Nextcloud lo guarda como versión nueva del mismo archivo y el **enlace fijo** que el usuario
  compartió de ese archivo sigue funcionando (sirve para instalar en un equipo nuevo). Borrarlo,
  renombrarlo o moverlo rompe ese enlace. El updater lo ignora.
- Primera subida de `CarAmp.apk`: 2026-12-14, con la `26.1214.2309`.
- Enlace permanente para instalar la última versión (descarga directa, por el enlace de solo
  lectura): `<servidor>/public.php/dav/files/<token de lectura>/CarAmp.apk`, acortado como
  https://tinyurl.com/2aenzk9t. Se puede dar a otras personas.

### Archivos

| Archivo                                           | Cambio                                                                                      |
| ------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| `services/Updater.kt`                             | Nuevo: lista la carpeta, compara versiones, descarga, verifica la firma, abre el instalador |
| `ui/components/VersionDialog.kt`                  | Nuevo: diálogo "Versión" (información y Buscar actualizaciones)                             |
| `ui/view/Home.kt`                                 | Menú ⋮: "Versión …" al final, con una línea arriba                                          |
| `ui/components/UpdateDialog.kt`                   | Nuevo: diálogo "Nueva versión disponible" con progreso y errores                            |
| `ui/view/Base.kt`                                 | Muestra `UpdateDialog` sobre toda la app                                                    |
| `ui/view/settings/UpdateSettingsView.kt`          | Botón "Buscar actualizaciones ahora" con el estado, en lugar del interruptor del aviso      |
| `Core.kt`                                         | `updater`; `checkVersion()` usa el updater en lugar de GitHub                               |
| `services/Settings.kt`                            | `checkForUpdates`: clave `check_for_updates_v2`, activado por defecto                       |
| `AndroidManifest.xml`, `res/xml/update_paths.xml` | Permiso `REQUEST_INSTALL_PACKAGES` y `FileProvider` `${applicationId}.updates`              |
| `app/build.gradle.kts`                            | `UPDATE_SHARE_URL` desde `CARAMP_UPDATE_URL`; `versionCode` = minutos desde 2025-01-01      |
| `i18n/*.toml`, `.phrasey/schema.toml`             | 14 textos `Update*` y 6 `Version*` en los 9 idiomas                                         |

`versionCode` pasó de un `115` fijo a los minutos transcurridos desde 2025-01-01 al compilar
(`26.1214.2242` → `1026642`), así cada compilación es mayor que la anterior y Android siempre la
acepta como actualización.

### Verificación

- El servidor responde al `PROPFIND` público (HTTP 207) sin contraseña; permisos del enlace
  `RGDNVCK` (lee y además permite subir y borrar).
- Release `26.1214.2242` instalado en el teléfono **encima** de `26.1214.2231` sin desinstalar
  (misma clave nueva). Abre sin errores; con la carpeta vacía no muestra el diálogo.
- Pendiente: subir los APK a la carpeta y probar el ciclo completo (diálogo, descarga, permiso,
  instalador) con una versión más nueva.

Commit: 0da66fd.

## 2026-12-15 — Corregido: pantalla de error roja al tocar Actualizar

### Problema

Cada vez que se tocaba **Actualizar**, CarAmp mostraba su pantalla de error roja (`ErrorActivity`)
aunque el permiso de instalar apps estaba dado; la actualización igual terminaba instalándose porque el
instalador de Android ya se había abierto. Logcat: `UnknownFormatConversionException: Conversion =
'End of String'` en `String.format`.

### Causa

El texto de progreso era `"Descargando… {x}%"`. phrasey convierte `{x}` en `%1$s` y el código
generado (`Translation.g.kt`) pasa el texto por `String.format`, así que el `%` suelto del final es un
formato inválido y la app se cae al empezar la descarga.

### Cambio

- `i18n/*.toml`: `UpdateDownloadingX` ya no lleva `%` (`"Descargando… {x}"`, en los 9 idiomas).
- `UpdateDialog.kt`, `VersionDialog.kt`, `UpdateSettingsView.kt`: pasan el porcentaje ya armado,
  `"${percent}%"`.
- **Regla:** ningún texto de `i18n/*.toml` con parámetros puede llevar un `%` literal; el `%` va dentro
  del valor que se pasa.

### Verificación

- El JSON generado queda `"UpdateDownloadingX":"Descargando… %1$s"`; compila.
- Pendiente: confirmar en el teléfono al actualizar a la `26.1215.0017` (o la siguiente) que ya no
  aparece la pantalla roja. La ventana de actualización que se ve al pasar a la 0017 la dibuja la
  versión instalada, así que la pantalla roja puede salir una última vez si se actualiza desde una
  anterior.

Commit: 0da66fd.

## 2026-12-16 — Corregido: con muchas novedades el diálogo de actualización tapaba el botón

### Pedido (lista de pendientes)

"Cuando la lista de mejoras en la actualización es muy larga crece demasiado y se sale del área
visible, no permitiendo tocar el botón de actualizar."

### Causa y arreglo

El problema estaba en `ScaffoldDialog`, el marco de todos los diálogos. Su alto máximo era el 90 % de
`screenHeightDp`, que está en dp sin escalar, pero el contenido se dibuja dentro de
`ProvideScaledDensity` (escala de la interfaz: ×1,2 en el auto, por el tamaño elegido por el usuario).
Ese 90 % medido en dp escalados era más alto que la pantalla, y con `requiredHeightIn` ignoraba el
límite de la ventana: el diálogo crecía y los botones quedaban afuera. Ahora el alto máximo se divide
por la escala (`LocalUiScale`) y se usa `heightIn`, que además respeta el límite de la ventana. El
contenido (las novedades) se desplaza y los botones quedan siempre visibles. Arregla cualquier diálogo
largo, no solo el de actualización.

| Archivo                           | Cambio                                         |
| --------------------------------- | ---------------------------------------------- |
| `ui/components/ScaffoldDialog.kt` | Alto máximo dividido por la escala; `heightIn` |

Compila. Publicado en 26.1216.1315; pendiente: probarlo en el equipo.

Commit: pendiente.


## 2026-12-16 — Historial y aviso de versión a todo el ancho

### Pedido

En el teléfono el Historial de actualizaciones ocupaba casi todo el ancho, pero en el auto quedaba
centrado con márgenes enormes a los lados.

### Causa

Android limita el ancho de un diálogo (unos 560 dp) cuando usa su ancho por defecto. En el teléfono
eso es casi toda la pantalla; en el auto y la TV, una columna angosta.

### Cambio

`ScaffoldDialog` tiene un parámetro nuevo `wide`: con `DialogProperties(usePlatformDefaultWidth =
false)` y `fillMaxWidth(WIDE_FRACTION)` (0.9 del ancho de pantalla). Lo usan
`UpdateHistoryDialog` (`ui/components/ReleaseNotes.kt`) y el aviso de nueva versión
(`ui/components/UpdateDialog.kt`), que también muestra listas largas de novedades. Los demás diálogos
no cambian.

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1216.2051; falta verlo en el auto.

Commit: pendiente.
