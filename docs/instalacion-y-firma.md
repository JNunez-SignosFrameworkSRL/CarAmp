# Instalación, firma y ajustes que se conservan

## 2026-12-12 — Clave de firma debug fija

### Síntoma

Tras instalar la versión nueva en el carro, el tamaño de las barras de volumen y de los botones
volvió al de fábrica: se perdieron los ajustes.

### Causa

Los APK debug se firmaban con `~/.android/debug.keystore`, que es de cada máquina. Al reinstalar el
toolchain (2026-12-07) se generó una clave nueva. Un APK con otra firma no se puede instalar encima
del anterior: Android obliga a desinstalar, y desinstalar borra los datos de la app (ajustes,
historial, cola). Los nombres de los ajustes no cambiaron.

### Cambio

- `app/build.gradle.kts`: config de firma `pinnedDebug` con `secrets/debug.keystore` (copia de la
  clave del 2026-12-07, contraseña y alias estándar de debug: `android` / `androiddebugkey`). El
  build `debug` la usa si el archivo existe; si no, cae a la clave normal de la máquina.
- `secrets/` está en `.gitignore`: la clave no se sube. Si se clona en otra máquina hay que copiar
  `secrets/debug.keystore` o las actualizaciones volverán a pedir desinstalar.
- SHA-256 del certificado: `ecfe3b0676f2598146c100ad8c99cfd8acd5d151e6cf87b42f7eb6c65bf6fe91`
  (verificar con `apksigner verify --print-certs`).

### Consecuencia

La versión instalada hoy en el carro ya está firmada con esta clave, así que las siguientes se
instalan encima y conservan todos los ajustes. Los ajustes que se perdieron esta vez hay que
volver a ponerlos una vez.

### Verificación

- `apksigner verify --print-certs` del APK nuevo: el SHA-256 coincide con la clave del 2026-12-07.
- Instalación en el teléfono con `adb install -r` sobre la versión anterior: correcta (sin
  desinstalar).

Commit: pendiente.

## 2026-12-13 — APK para Android de 32 bits y entrada en la pantalla de inicio de la TV

### Por qué

La caja de TV de Altice (ADOBox 4K / Sagemcom DIW377) tiene CPU de 64 bits pero corre Android TV 12
de **32 bits** (AIDA64: "ARM de 64 bits (Modo de 32 bits)"). El APK solo traía código nativo
`arm64-v8a`, así que no se podía instalar ahí.

### Cambio

- `app/build.gradle.kts` (`splits.abi`) y `metaphony/build.gradle.kts` (`ndk.abiFilters`): se
  compila también `armeabi-v7a`. El **APK universal** (`app-universal-debug.apk`) lleva los dos y
  Android elige el que corresponde al instalar; es el que se comparte ahora como `CarAmp.apk`
  (unos 70 MB). Siguen saliendo también los APK por arquitectura.
- `AndroidManifest.xml`: categoría `LEANBACK_LAUNCHER` en `MainActivity`, `android:banner`
  (`res/drawable/tv_banner.xml`, 320×180, el ícono naranja con las barras) y `uses-feature`
  `android.software.leanback` / `android.hardware.touchscreen` con `required="false"`, para que el
  mismo APK sirva en teléfono, carro y TV.
- En la TV se instala con la app Downloader (permitir "orígenes desconocidos" para Downloader puede
  pedir el PIN de la caja).

### Verificación

- El APK universal contiene `lib/arm64-v8a` y `lib/armeabi-v7a` (más los `x86` mínimos de
  `androidx.graphics.path`, que ya venían). Instalado encima en el teléfono sin desinstalar.
- Pendiente: instalarlo en la caja de TV.

Commit: pendiente.
