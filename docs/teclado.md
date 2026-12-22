# Teclado de CarAmp

## 2026-12-12 — Teclado propio (IME) con altura de teclas y tamaño de letras ajustables

### Por qué

El carro trae Microsoft SwiftKey como teclado del sistema, y ni con su ajuste de tamaño las letras
quedan legibles. Gboard tampoco permite agrandar las letras sin agrandar la tecla. CarAmp ahora
trae su propio teclado, que Android puede usar como teclado predeterminado en todas las apps.

### Qué hace

- CarAmp aparece en Ajustes de Android → Idiomas y entrada → Teclados como un teclado más. Hay que
  activarlo y elegirlo como predeterminado **una vez, a mano** (Android no deja que una app se
  ponga sola como teclado sin root ni adb). Android muestra su aviso estándar de que el teclado
  "puede recopilar el texto que escribes".
- Ajustes → Teclado (nueva página):
  - "Activar el teclado de CarAmp": abre los ajustes de teclados de Android; debajo muestra el
    estado (desactivado / activado pero no predeterminado / predeterminado), revisado cada segundo.
  - "Cambiar de teclado": abre el selector de teclados de Android (también: mantener pulsada la
    barra espaciadora).
  - "Vibrar al tocar".
  - "Altura de las teclas" y "Tamaño de las letras": deslizadores independientes, en dp.
  - Abajo, fijo al borde inferior, el mismo teclado como vista previa para escribir y probar. Igual
    que el teclado real, **crece hacia arriba** al subir la altura; los ajustes de arriba se
    desplazan en el espacio que queda (como el teclado no pasa de media pantalla, siempre queda la
    otra mitad para ellos).
- Distribución de 4 filas en todas las páginas:
  - Letras: `qwertyuiop` / `asdfghjklñ` / mayúscula + `zxcvbnm` + retroceso / `?123` `,` espacio
    `.` Intro. **Sin números** en las teclas de letras.
  - `?123`: la **fila de números** `1234567890` arriba, luego `@#$%&-+()/`, luego `=\<` +
    `*"':;!?` + retroceso, y `ABC` abajo.
  - `=\<`: `` ~`|•√π÷×¶∆ ``, `€£¥^°={}\_`, `?123` + `©®™[]<>` + retroceso, y `ABC` abajo.
- Mayúscula: un toque = una letra, doble toque o mantener = bloqueo. Mayúscula automática al
  empezar una oración (según lo que pida el campo). Retroceso que se repite al mantenerlo.
- Mantener pulsada una tecla muestra alternativas encima; se desliza el dedo para elegir y se
  suelta: acentos (`a` → á à ä â ã ª, `e` → é è ë ê €, `n` → ñ…), `.` → … ? ! ¿ ¡, `$` → € £ ¥ ¢,
  etc.
- La tecla Intro cambia de ícono según el campo (buscar, enviar, ir/siguiente, listo o salto de
  línea) y ejecuta esa acción.
- Las teclas de función (mayúscula, retroceso, `?123` / `ABC` / `=\<`) van con el ícono o texto en
  el color de acento; Intro tiene el fondo de acento con el ícono en blanco.
- Usa el color de acento y el estilo de íconos de CarAmp; los cambios en Ajustes se aplican en
  vivo aunque el teclado esté abierto en otra app.
- **Altura máxima: media pantalla.** Si la altura elegida × 4 filas no cabe en la mitad de la
  pantalla, las teclas se achican hasta caber (el deslizador conserva el valor elegido).
- Las letras, etiquetas e íconos nunca se salen de la tecla: el tamaño elegido se limita al ancho y
  alto de cada tecla (`?123` no parte en varias líneas).
- **Después de actualizar CarAmp:** Android quita el teclado reinstalado como predeterminado y
  vuelve al anterior (en Samsung no regresa solo). Si el teclado de CarAmp se estaba usando, al
  abrir CarAmp tras la actualización aparece un aviso y el selector de teclados para volver a
  elegirlo con un toque (una sola vez por actualización).

### Cómo funciona

- `CarKeyboardService` (`InputMethodService`) dibuja `CarKeyboard` con Compose. Como no es una
  Activity, el servicio implementa `LifecycleOwner` y `SavedStateRegistryOwner` y los asigna al
  `decorView` de la ventana del teclado y al `ComposeView`.
- El servicio corre **sin `Core`** (que vive con `MainActivity`): lee las preferencias `settings`
  directamente por clave (`KeyboardPrefs`) y escucha sus cambios con
  `OnSharedPreferenceChangeListener`. `Settings.kt` declara las mismas claves para la página de
  ajustes.
- `CarKeyboard` es un solo componente para el teclado del sistema y para la vista previa. La vista
  previa usa la densidad real de la pantalla (sin la escala de interfaz de CarAmp), para que se vea
  igual que el teclado del sistema.
- Tope de media pantalla: el alto de la pantalla sale de `WindowManager.maximumWindowMetrics`
  (API 30+) o `defaultDisplay.getRealMetrics` (API 28/29, por si el carro es Android 10), dividido
  por la densidad real. No sirve `displayMetrics` del contexto del teclado: describe la ventana del
  teclado, no la pantalla. Alto de tecla = `min(altura elegida, (tope − KEY_GAP) / filas)`.
- Ajuste del texto: `fitLetter` = `min(tamaño elegido, ancho × LETTER_FIT_WIDTH, alto ×
  LETTER_FIT_HEIGHT)`; los íconos usan `ICON_FIT` y las etiquetas se limitan a
  `ancho / (letras × LABEL_CHAR_EM)`, en una sola línea.
- Gestos por tecla con `pointerInput`: toque rápido = escribir; pasado `longPressTimeout` = mostrar
  alternativas (o la acción larga de mayúscula / espacio). Las alternativas se dibujan dentro del
  propio teclado (no en un `Popup`), una tecla por encima de la pulsada.
- Mayúscula automática: en `onStartInputView` y `onUpdateSelection` se consulta
  `getCursorCapsMode(inputType)`.
- Retroceso: si hay texto seleccionado lo borra; si no, envía `KEYCODE_DEL` (borra bien emojis y
  funciona en apps que escuchan teclas).
- Campos numéricos / teléfono / fecha abren directamente en la página `?123`.
- Restaurar tras actualizar (`KeyboardSystem`): cada vez que el teclado se abre
  (`onStartInputView`) guarda la hora en `keyboard_last_active_at`. En `MainActivity.onStart`,
  `restoreAfterUpdate` compara esa hora con `packageInfo.lastUpdateTime`: si el teclado se usó
  antes de la última actualización, sigue activado pero ya no es el predeterminado, y esa
  actualización no se atendió aún (`keyboard_restore_handled_for`), muestra el aviso
  `KeyboardRestoreHint` y abre el selector tras 1,2 s.

### Archivos

| Archivo                                           | Cambio                                                                                          |
| ------------------------------------------------- | ----------------------------------------------------------------------------------------------- |
| `services/keyboard/CarKeyboardService.kt`         | Nuevo: el servicio de teclado (IME)                                                             |
| `services/keyboard/KeyboardPrefs.kt`              | Nuevo: claves, valores por defecto y rangos; lee estilo, acento e íconos                        |
| `services/keyboard/KeyboardSystem.kt`             | Nuevo: estado (apagado / activado / predeterminado), selector y restaurar tras actualizar       |
| `ui/keyboard/CarKeyboard.kt`                      | Nuevo: el teclado en Compose (distribuciones, gestos, alternativas, tope de media pantalla)     |
| `ui/view/settings/KeyboardSettingsView.kt`        | Nuevo: Ajustes → Teclado con vista previa fija abajo                                            |
| `ui/view/Settings.kt`, `ui/view/Base.kt`          | Entrada "Teclado" y ruta `KeyboardSettingsViewRoute`                                            |
| `services/Settings.kt`                            | `keyboardKeyHeight`, `keyboardTextSize`, `keyboardVibrate`                                      |
| `MainActivity.kt`                                 | `onStart` llama a `KeyboardSystem.restoreAfterUpdate`                                           |
| `AndroidManifest.xml`, `res/xml/car_keyboard.xml` | Servicio con `BIND_INPUT_METHOD` y metadatos `android.view.im`                                  |
| `cli/icons/gen-faicons.mjs`, `ui/icons/*`         | Íconos `KeyBackspace`, `KeyShift`, `KeyShiftOn`, `KeyCapsLock`, `KeyEnter`, `KeySend`, `KeyGo`, |
|                                                   | `Keyboard`, `KeyHeight`, `Vibrate`                                                              |
| `.phrasey/schema.toml`, `i18n/*.toml`             | `Keyboard`, `KeyboardEnable`, `KeyboardStatusDefault`, `KeyboardStatusEnabled`,                 |
|                                                   | `KeyboardStatusOff`, `KeyboardChoose`, `KeyboardChooseHint`, `KeyboardKeyHeight`,               |
|                                                   | `KeyboardTextSize`, `KeyboardVibrate`, `KeyboardPreview`, `KeyboardRestoreHint`                 |

### Ajustes

| Preferencia (clave)            | Por defecto | Rango     | Uso                                             |
| ------------------------------ | ----------- | --------- | ----------------------------------------------- |
| `keyboard_key_height`          | 80 dp       | 40–200 dp | Altura de tecla (limitada por media pantalla)   |
| `keyboard_text_size`           | 32 dp       | 14–96 dp  | Tamaño de letra (limitado por la tecla)         |
| `keyboard_vibrate`             | sí          | —         | Vibración al tocar                              |
| `keyboard_last_active_at`      | —           | —         | Interna: última vez que se abrió el teclado     |
| `keyboard_restore_handled_for` | —           | —         | Interna: actualización ya atendida por el aviso |

| Constante (`CarKeyboard.kt`)             | Valor                                          |
| ---------------------------------------- | ---------------------------------------------- |
| `KEY_GAP` / `KEY_RADIUS`                 | 6 dp / 8 dp                                    |
| `MAX_SCREEN_SHARE`                       | 0.5 (alto máximo = media pantalla)             |
| `ICON_SCALE` / `FN_LABEL_SCALE`          | 0.8 / 0.6 del tamaño de letra                  |
| `LETTER_FIT_WIDTH` / `LETTER_FIT_HEIGHT` | 0.8 / 0.7 (letra máxima respecto a la tecla)   |
| `ICON_FIT`                               | 0.6 (ícono máximo respecto a la tecla)         |
| `LABEL_CHAR_EM`                          | 0.68 (ancho estimado por carácter de etiqueta) |
| `PRESSED_MIX`                            | 0.45 (mezcla con el acento al pulsar)          |
| `REPEAT_DELAY_MS` / `REPEAT_INTERVAL_MS` | 400 / 50 ms (retroceso)                        |
| `DOUBLE_TAP_MS`                          | 400 ms (doble toque en mayúscula)              |

En el carro (densidad 1, 1080 × 1920 px) 1 dp = 1 px: con 10 teclas por fila cada tecla mide unos
108 px de ancho, y la media pantalla (960 px) admite hasta unos 235 dp por fila, así que el tope de
200 dp del deslizador nunca se recorta allí. Una altura de 100–130 dp y letras de 48–60 dp son un
buen punto de partida.

### Limitaciones

- Sin predicción, autocorrección, escritura por deslizamiento ni dictado por voz (para dictar:
  mantener la barra espaciadora y cambiar a otro teclado).
- Una sola distribución (QWERTY con ñ), sin cambio de idioma.
- Los campos de texto de CarAmp usan el teclado del sistema que esté elegido; si es el de CarAmp,
  también lo usan.
- Tras cada actualización hay que volver a elegirlo en el selector (limitación de Android; el
  aviso lo abre solo).

### Verificación

- Teléfono (Samsung, 780 dp de alto, densidad 4): activado y puesto como predeterminado; escribe
  en la búsqueda de Google y en la vista previa; mayúscula automática; alternativas deslizando;
  retroceso mantenido; Intro cambia a buscar / salto de línea; el estado de la página se actualiza
  solo; tope de media pantalla = 390 dp (confirmado en log); página `?123` con la fila de números;
  teclas de función en color de acento; la vista previa queda fija abajo y crece hacia arriba; el
  aviso + selector aparecen al abrir CarAmp tras reinstalar.
- Pendiente: probarlo en el carro.

Commit: d91887f.

## 2026-12-13 — El aviso tras actualizar solo sale si el teclado de CarAmp era el predeterminado

### Síntoma

Después de volver a SwiftKey a propósito, la siguiente actualización de CarAmp igual mostró el
aviso y el selector de teclados.

### Causa

La regla miraba "el teclado de CarAmp se usó alguna vez antes de la actualización"
(`keyboard_last_active_at`), un dato que nunca se borraba al cambiar a otro teclado.

### Cambio

- `KeyboardSystem`: nueva preferencia `keyboard_default_since` = desde cuándo el teclado de CarAmp
  es el actual. Se pone al mostrarse el teclado (`markActive`, solo si no estaba) y se **borra**
  cuando Android destruye el servicio (`markInactive` en `CarKeyboardService.onDestroy`): eso pasa
  al elegir otro teclado, mientras que una actualización mata el proceso sin ese aviso.
- `restoreAfterUpdate` usa esa preferencia y la borra al mostrar el aviso: si en el selector se
  elige CarAmp, se vuelve a poner al abrirse; si se elige otro, no hay aviso en la próxima
  actualización. La clave vieja `keyboard_last_active_at` se borra al verla.

### Verificación

- Teléfono: con SwiftKey elegido a propósito, actualizar CarAmp ya no muestra el aviso.

Commit: d91887f.


## 2026-12-21 — Tecla para ocultar el teclado

### Pedido (lista de pendientes)

Poder ocultar el teclado con una tecla abajo a la izquierda; al tocar de nuevo el cuadro de texto,
vuelve a aparecer.

### Cambio

- `CarKeyboard`: nueva tecla `Fn.Hide` (ícono `KeyHide`, `keyboard-down` de FontAwesome) a la izquierda de
  la fila inferior en las tres páginas. Toma una unidad de la barra espaciadora (5 → 4), así la fila
  mantiene su ancho.
- `KeyboardActions.hide()` (por defecto no hace nada, para la vista previa); `CarKeyboardService` llama
  a `requestHideSelf(0)`. El cuadro de texto conserva el texto y el foco; Android vuelve a mostrar el
  teclado al tocarlo.
- `cli/icons/gen-faicons.mjs`: entrada `KeyHide` (regenerado).

### Verificación

Compila (`compileReleaseKotlin`). Publicado en 26.1221.2223.

Commit: pendiente.
