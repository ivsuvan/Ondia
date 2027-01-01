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

## El color de la portada y las once ediciones

En Original (Ondia en iOS), el orden de las fundas sigue la cola de reproducción. Al reordenar una canción o activar el modo aleatorio, cada lado se resuelve por posición. Si se alcanza un extremo, ese lado queda libre salvo que esté activa la repetición de la cola.

| Plataforma | Cómo se adapta la luz al reproductor |
|---|---|
| Android 2.4.11 y Mac 2.5.5 | En Original y Pulso se toma una muestra de la imagen central ya cargada. Se desenfoca una sola vez por cambio, con menos intensidad hacia los controles. Se respeta el contraste alto, la transparencia reducida y el movimiento reducido. |
| iOS 2.5.0 | Ondia, Prisma, Brisa y Pulso usan la miniatura de la pista actual. SwiftUI adapta cada diseño al ancho, la orientación y el tamaño de letra. [Ver las once ediciones](../iOS/README.md#reproductor-en-desarrollo). |
| Windows 2.4.5 | El fondo se compone con los colores de distintas zonas de la imagen. Se ajusta la intensidad según el diseño y se desactiva en contraste alto. Se suman Prisma, Pulso y Cinta. |

En Android y Mac se puede comprobar el cambio con `python3 tools/test_cover_light.py`. Requiere Playwright con Chromium y un JDK. Se puede definir `ONDIA_APK` para leer los recursos de un APK ya firmado. La prueba retiene deliberadamente una portada, salta a la siguiente y entrega la imagen pendiente. Comprueba el color final del fondo, la geometría de las fundas, la ausencia de imagen y la respuesta a los ajustes de accesibilidad.

## Android 2.4.10

El reproductor conserva el color de acento, la tipografía, la barra de navegación y los gestos de cada edición. El cambio de composición se aprecia con la reproducción en pausa. Las medidas se calculan sobre el espacio entre las barras del sistema.

| Edición | Cambio en el reproductor |
|---|---|
| Original | Carrusel con las portadas contiguas de la cola, título sobre el dial y una fila «Después» que abre la cola cuando hay sitio y una próxima canción. |
| Surco | El brazo y el vinilo mantienen el mismo eje descentrado. Debajo se extiende la regla de tiempo y destaca el mando central de latón. |
| Prisma | Portada a pantalla completa con forma de onda a lo ancho y controles sobre la imagen. |
| Brisa y Linde | Postal y marco propios con crédito del álbum, tiempo en ambos extremos y controles según la edición. |
| Pulso | El cartel aprovecha el ancho del reproductor en vertical. Las teclas quedan debajo del título y de la escala. |
| Cinta | El visor del tema queda sobre el casete y el contador junto a las teclas. |
| Cyberpunk | La ficha de la pista encabeza la carátula y el título queda unido a los controles. |
| 8 bits | Tiempo en la parte superior de la pantalla de juego y cruceta ampliada en vertical. |
| iPod | Portada ampliada, posición en la cola sobre el título y control del tiempo en azul. |
| Winamp | Título al principio del visor y seguimiento de la pista activa en la lista corta. |

En Ajustes, al entrar desde la barra inferior se muestran las categorías cerradas. La búsqueda filtra filas y cuenta resultados por categoría. Tocar el encabezado o pulsar Intro o Espacio alterna su contenido. Se conserva el estado de cada grupo al modificar una preferencia.

## Las nueve bibliotecas

| Proyecto | Decisión para Ondia |
|---|---|
| [Motion](https://motion.dev/docs/animate) | Integrado mediante `motion/mini`. Una secuencia corta mueve las filas que cambian de posición. En Android se utiliza también al cambiar manualmente de tiempo transcurrido a restante, durante 160 ms. Funciona directamente con el DOM y evita montar un árbol de componentes adicional. |
| [dnd kit](https://github.com/clauderic/dnd-kit) | Su adaptador DOM merece una segunda evaluación si se unifican los clientes. Hoy duplicaría la gestión del puntero, el desplazamiento, la entrada de archivos y la validación del orden. |
| [NumberFlow](https://github.com/barvian/number-flow) | La versión para JavaScript serviría para un contador ocasional. En la escucha interesa poder leer el tiempo exacto al buscar y no hay un contador que necesite interpolación. |
| [Bézier Easing](https://github.com/gre/bezier-easing) | El navegador y Motion ya aceptan los cuatro parámetros de la curva. |
| [Animate UI](https://github.com/imskyleen/animate-ui) | Se adapta el patrón de respuesta al pulsar y de indicación de apertura de categorías a los botones existentes con CSS y aria-expanded. Se prescinde de React y Tailwind. |
| [Magic UI](https://github.com/magicuidesign/magicui) | Se adapta la lectura de progreso al dial existente. La parte ya escuchada usa el color de acento. Sin análisis del audio aparece una línea con la posición real. |
| [affectUI](https://github.com/flohoeller/affectui) | Sus componentes React de interacción con agentes no encajan en el flujo de preparar, escuchar e interrumpir una locución. |
| [React Bits](https://github.com/DavidHDev/react-bits) | Los tratamientos de texto y fondo distraerían de las letras sincronizadas y de la carátula. |
| [Liquid Glass React](https://github.com/rdev/liquid-glass-react) | Mantener el material del sistema en iOS. Los filtros adicionales en la interfaz web complicarían el contraste durante los cambios de portada. |

## Coste y accesibilidad

Se incluye el módulo compilado y su licencia MIT en cada cliente web. Son 16 435 bytes de JavaScript, 6 674 bytes con gzip en esta revisión. La aplicación no necesita una CDN. El módulo queda fuera del reloj de audio y de la actualización de la forma de onda.

Se omite el desplazamiento si la lista cambia de página, el trayecto supera 24 posiciones, alguna fila no está visible, la ventana queda oculta, falta soporte del navegador o se solicita reducir el movimiento. La operación de cola funciona también sin el módulo. Un nuevo cambio cancela la animación anterior. El desplazamiento no altera la posición de escucha.

## Reproducción de las pruebas

Desde `tools/queue-motion`, con Node y npm, ejecutar `npm ci --ignore-scripts` y `npm run check`. Para regenerar los dos recursos locales a partir de `queue.js`, ejecutar `npm run build` antes de comprobarlos. Las aplicaciones se compilan con los recursos ya incluidos.

Desde la raíz, con Playwright para Python y Node y un Chromium disponible, ejecutar las siguientes pruebas. `CHROMIUM_BIN` permite indicar un navegador ya instalado.

La prueba de la franja del DJ necesita `java` y `javac` en la ruta de ejecución. Compila el filtro de recursos de Android, comprueba los enlaces del HTML y las hojas de estilo y carga la interfaz con ese filtro. Para comprobar los archivos que se distribuyen, ejecutar `ONDIA_APK=/ruta/a/Ondia.apk python3 Ondia/extras/test-gestures/dj_strip.py`. Si se omite la variable, se usan los recursos del árbol de fuentes.

```sh
python3 tools/queue-motion/test.py
python3 Ondia/extras/test-gestures/queue_order.py
python3 Ondia/extras/test-gestures/dj_strip.py
python3 Ondia/extras/test-gestures/settings_groups.py
node --test Ondia/extras/test-sleeves/queue.test.cjs
node Ondia/extras/test-dial/dial.cjs
python3 Ondia/extras/test-gestures/gestures.py
python3 Ondia/extras/test-transitions/transitions.py
python3 Ondia/extras/test-vinyl-ui/spin.py
node Mac/test/queue-reorder.cjs
```

Las pruebas de navegador montan la interfaz real con un puente de prueba. En dispositivo conviene repetir con TalkBack o VoiceOver, tamaño de texto ampliado y movimiento reducido. En Surco, comprobar el freno a 33⅓ y 45 rpm, el giro en ambos sentidos, la salida con impulso, el cambio de pista y la vuelta desde segundo plano.
