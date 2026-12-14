# Pantalla dividida (split screen) en Now Playing

## Síntoma

En el carro, con CarAmp compartiendo la pantalla 50/50 con otra app (p. ej. el mapa arriba), la
ventana de CarAmp queda ancha y baja, así que Now Playing usa el layout horizontal: carátula a la
izquierda y controles a la derecha. Los controles solo tenían la mitad del ancho:

- los botones (carpeta anterior / anterior / play / siguiente / carpeta siguiente) se salían por el
  borde derecho y no se podían tocar;
- la fila inferior (letra, repetir, aleatorio, favorito, "5/704") quedaba cortada por abajo.

Había que agrandar la ventana para poder usarlos. Con más alto (layout vertical) todo funcionaba.

## Cambio

1. **Layout compacto sin carátula.** En horizontal, si la mitad del ancho no alcanza para la fila
   de botones, se oculta la carátula y los controles usan todo el ancho. El ancho necesario se
   calcula a partir de los mismos tamaños con los que se dibujan los botones (incluye la escala
   "Tamaño de botones", los botones de adelantar/retroceder si están activos, el padding lateral y
   la barra de brillo del borde derecho), así que sigue siendo correcto si se cambian esos ajustes.
   Con una ventana horizontal lo bastante ancha, el layout con carátula no cambia.
2. **Columna de controles con scroll vertical.** Debajo de la barra superior, el bloque de título,
   botones, barra de progreso y fila inferior puede desplazarse verticalmente. Mientras todo cabe se
   ve alineado abajo igual que antes; si la ventana es muy baja, la fila inferior se alcanza con
   scroll en vez de quedar cortada.

## Archivos y valores clave

| Archivo                                   | Qué                                                                                                         |
| ----------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| `ui/view/nowPlaying/Body.kt`              | Decisión compacto / con carátula; `NowPlayingLandscapeControls` (columna con scroll); `EDGE_BAR_WIDTH` 40dp |
| `ui/view/nowPlaying/BodyContent.kt`       | `nowPlayingControlsMinWidth()`; `NowPlayingControlButtonSize.baseSize` (44 / 58 / 82 dp); `MinControlsGap`  |

Condición: `ancho_ventana / 2 < nowPlayingControlsMinWidth(...) + EDGE_BAR_WIDTH` → layout compacto.

## Verificación

Pendiente: no hay toolchain de Android en esta máquina, no se compiló ni se probó. Probar en el carro
con split 50/50 (botones completos y tocables, sin carátula), con split más alto (layout vertical sin
cambios) y en pantalla completa.

Commit: pendiente.
