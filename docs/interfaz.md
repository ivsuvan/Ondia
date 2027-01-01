# Ondia · Reproductor y cola

## Dónde mejora la experiencia

Al colocar una pista tres puestos más abajo, las tres canciones que le ceden el sitio suben una posición. Si aparecen dos veces en la cola, cada copia mantiene su identidad. Tras confirmar el orden, la fila desplazada permanece encima de las demás durante 150 ms. El foco y el aviso de la nueva posición permiten hacer la misma operación sin seguir la animación.

En Surco, la carátula circular, el giro y la aguja comparten un eje desplazado al 32 % del ancho del plato. El borde izquierdo queda fuera del escenario. La lectura de velocidad se mantiene a la derecha en el reproductor web. En el móvil, deslizar desde la etiqueta permite navegar. Los surcos quedan disponibles para frenar y girar.

En Android, la pestaña Mi DJ sigue dando acceso a los controles del locutor. La franja del reproductor solo ocupa espacio cuando hay una intervención que atender o un viaje en curso. En Windows se conserva la entrada lateral. En Mac la superficie del DJ permite cambiar el estado y pedir una intervención desde el reproductor. En iOS ya había una única pestaña.

## Arquitectura

| Cliente | Vista y controles | Decisión |
|---|---|---|
| Android | Java y WebView con HTML, CSS y JavaScript local. El puente confirma el orden de la cola. | Aplicar Motion mini después de la confirmación. Mantener el arrastre táctil, los botones y el servicio de audio. |
| Mac | Electron, DOM y CSS. La cola admite archivos externos, filas repetidas y ventanas parciales. | Usar el mismo módulo tras la operación del reproductor. Conservar el arrastre e incorporar el menú y Opción + ↑ o ↓. |
| iOS | SwiftUI sobre UIKit, con sus propios gestos, controles y preferencias de accesibilidad. | Mantener las vistas nativas. Compartir la geometría del dibujo y las zonas de interacción. |
| Windows | WPF, XAML y C#. | Dibujar Surco con primitivas nativas y mover la aguja según la posición. |

Los cuatro clientes conservan sus fuentes, colores y escala de controles. El ajuste visual se limita a Surco y al espacio recuperado del DJ. Cada edición conserva su propia composición y su transición entre pistas.

## Las nueve bibliotecas

| Proyecto | Decisión para Ondia |
|---|---|
| [Motion](https://motion.dev/docs/animate) | Integrado mediante `motion/mini`. Una secuencia corta mueve las filas que cambian de posición. Funciona directamente con el DOM y evita montar un árbol de componentes adicional. |
| [dnd kit](https://github.com/clauderic/dnd-kit) | Su adaptador DOM merece una segunda evaluación si se unifican los clientes. Hoy duplicaría la gestión del puntero, el desplazamiento, la entrada de archivos y la validación del orden. |
| [NumberFlow](https://github.com/barvian/number-flow) | La versión para JavaScript serviría para un contador ocasional. En la escucha interesa poder leer el tiempo exacto al buscar y no hay un contador que necesite interpolación. |
| [Bézier Easing](https://github.com/gre/bezier-easing) | El navegador y Motion ya aceptan los cuatro parámetros de la curva. |
| [Animate UI](https://github.com/imskyleen/animate-ui) | Los controles React y Tailwind repetirían botones y selectores propios, con estilos y gestos distintos según la edición. |
| [Magic UI](https://github.com/magicuidesign/magicui) | El dial ya permite buscar, mostrar posición y alternar el tiempo restante. Una barra visual adicional duplicaría esa función. |
| [affectUI](https://github.com/flohoeller/affectui) | Sus componentes React de interacción con agentes no encajan en el flujo de preparar, escuchar e interrumpir una locución. |
| [React Bits](https://github.com/DavidHDev/react-bits) | Los tratamientos de texto y fondo distraerían de las letras sincronizadas y de la carátula. |
| [Liquid Glass React](https://github.com/rdev/liquid-glass-react) | Mantener el material del sistema en iOS. Los filtros adicionales en la interfaz web complicarían el contraste durante los cambios de portada. |

## Coste y accesibilidad

Se incluye el módulo compilado y su licencia MIT en cada cliente web. Son 15 953 bytes de JavaScript, 6 499 bytes con gzip en esta revisión. La aplicación no necesita una CDN. El módulo queda fuera del reloj de audio y de la actualización de la forma de onda.

Se omite el desplazamiento si la lista cambia de página, el trayecto supera 24 posiciones, alguna fila no está visible, la ventana queda oculta, falta soporte del navegador o se solicita reducir el movimiento. La operación de cola funciona también sin el módulo. Un nuevo cambio cancela la animación anterior. El desplazamiento no altera la posición de escucha.

## Reproducción de las pruebas

Desde `tools/queue-motion`, con Node y npm, ejecutar `npm ci --ignore-scripts` y `npm run check`. Para regenerar los dos recursos locales a partir de `queue.js`, ejecutar `npm run build` antes de comprobarlos. Las aplicaciones se compilan con los recursos ya incluidos.

Desde la raíz, con Playwright para Python y Node y un Chromium disponible, ejecutar las siguientes pruebas. `CHROMIUM_BIN` permite indicar un navegador ya instalado.

La prueba de la franja del DJ necesita `java` y `javac` en la ruta de ejecución. Compila el filtro de recursos de Android, comprueba los enlaces del HTML y las hojas de estilo y carga la interfaz con ese filtro. Para comprobar los archivos que se distribuyen, ejecutar `ONDIA_APK=/ruta/a/Ondia.apk python3 Ondia/extras/test-gestures/dj_strip.py`. Si se omite la variable, se usan los recursos del árbol de fuentes.

```sh
python3 tools/queue-motion/test.py
python3 Ondia/extras/test-gestures/queue_order.py
python3 Ondia/extras/test-gestures/dj_strip.py
python3 Ondia/extras/test-gestures/gestures.py
python3 Ondia/extras/test-transitions/transitions.py
python3 Ondia/extras/test-vinyl-ui/spin.py
node Mac/test/queue-reorder.cjs
```

Las pruebas de navegador montan la interfaz real con un puente de prueba. En dispositivo conviene repetir con TalkBack o VoiceOver, tamaño de texto ampliado y movimiento reducido. En Surco, comprobar el freno a 33⅓ y 45 rpm, el giro en ambos sentidos, la salida con impulso, el cambio de pista y la vuelta desde segundo plano.
