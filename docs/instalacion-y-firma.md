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

Commit: d91887f.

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

Commit: d91887f.

## 2026-12-14 — Versión con la fecha de compilación y APK release

### Problema

- La app mostraba la versión `2024.12.115`: era el valor fijo que traía Symphony en
  `app/build.gradle.kts` y nunca se cambió, así que todos los APK decían "2024" y no había forma de
  distinguir una compilación de otra.
- Se compartía el APK `debug`. A partir de ahora se comparte el **release** (pedido del usuario).

### Cambio

- `app/build.gradle.kts` (`defaultConfig.versionName`): la versión es la fecha y hora de la
  compilación con el formato **`YY.MDD.HHMM`** (mes sin cero a la izquierda): 2026-12-14 22:14 →
  `26.1214.2214`; 2027-01-05 08:30 → `27.105.0830`. Patrón `yy.Mdd.HHmm`. La variable de entorno
  `APP_VERSION_NAME` sigue teniendo prioridad. `versionCode`: ver `actualizaciones.md` (minutos desde
  2025-01-01; antes un `115` fijo).
- `app/proguard-rules.pro`: reglas `-keep` para las clases `@Serializable` de la app (las rutas de
  navegación `*ViewRoute`), sus `$$serializer` y sus `Companion` / `INSTANCE` / `serializer()`. Sin
  ellas el release (minificado con R8) se cerraba al abrir: `Serializer for class 'Y' is not found`.
- Cómo compilar el release (firma con `secrets/signing_key.jks`, alias `caramp`; las variables salen
  de `secrets/secrets.txt`):

  ```bash
  set -a; . ./secrets/secrets.txt; set +a
  export JAVA_HOME="C:/Android/jdk21" ANDROID_HOME="C:/Android"
  ./gradlew :app:assembleRelease --no-daemon --console=plain
  ```

  Sale `app/build/outputs/apk/release/app-universal-release.apk` (unos 14 MB contra 70 MB del debug)
  y se copia como `APK/CarAmp.apk` (el que se sube para compartir) y además como
  `APK/CarAmp-<versión>.apk` (por ejemplo `CarAmp-26.1214.2219.apk`), que no se pisa: queda el
  historial de todas las versiones compartidas.

| Archivo                  | Valor                | Antes           | Ahora                                               |
| ------------------------ | -------------------- | --------------- | --------------------------------------------------- |
| `app/build.gradle.kts`   | `versionName`        | `2024.12.115`   | `yy.Mdd.HHmm` de la hora de compilación             |
| `app/build.gradle.kts`   | `versionCode`        | `115`           | minutos desde 2025-01-01 (ver `actualizaciones.md`) |
| `app/proguard-rules.pro` | clases serializables | sin regla       | `-keep` de `@Serializable` y serializers            |
| APK compartido           | `CarAmp.apk`         | universal debug | universal release                                   |

### Importante: el release es otra app

- El release es el paquete `com.junior0310.caramp`; el debug es `com.junior0310.caramp.debug`, y
  además están firmados con claves distintas. Se instalan **uno al lado del otro**: el release no
  actualiza al debug ni hereda sus ajustes, favoritos, historial ni la TV vinculada. Después de
  pasar todo al release, se desinstala el debug.
- **Clave nueva de CarAmp.** La clave que había en `secrets/signing_key.jks` tenía el certificado
  `CN=Zyrouge` (el autor de Symphony). A pedido del usuario se creó una propia antes de instalar el
  release en el carro y la TV: PKCS12, RSA 4096, alias `caramp`, `CN=CarAmp, O=Junior0310`, válida
  100 años (hasta 2126), SHA-256 `24c25655…3959f0f4`. La contraseña (aleatoria) está en
  `secrets/secrets.txt`. La anterior quedó como `secrets/signing_key.zyrouge.jks` /
  `secrets.zyrouge.txt`. Toda la carpeta `secrets/` está en `.gitignore`.
- **Hay que respaldar `secrets/signing_key.jks` y `secrets/secrets.txt` fuera del proyecto.** Si se
  pierden, ningún release nuevo puede actualizar al instalado: habría que desinstalar y perder los
  ajustes en el carro y la TV.

### Verificación

- `aapt`: `package=com.junior0310.caramp versionCode=115 versionName=26.1214.2231`; trae
  `lib/arm64-v8a` y `lib/armeabi-v7a`. `apksigner`: firmado con `CN=CarAmp, O=Junior0310`.
- Teléfono: el primer release se cerraba al abrir (serializers); con las reglas nuevas abre sin
  errores en logcat. No se probó más (el teléfono estaba en uso): falta probar en el release
  reproducción local, YouTube / SoundCloud (NewPipe + Rhino bajo R8), radio y la TV.

Commit: pendiente.
