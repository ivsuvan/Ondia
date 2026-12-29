# Ondia · dirección de interfaz

La referencia es la escucha. En pocos segundos se debe poder encontrar el tema, identificar quién está hablando, pausar la música y ver qué va a sonar. La interfaz toma sus datos de la sesión actual. Si no conocemos el tempo, Pulso indica la posición de la pista. Si hay una pausa programada al finalizar la tanda, las fundas de Original no anticipan canciones de la tanda siguiente.

## Once maneras de manejar la misma emisora

| Diseño | Escucha | Biblioteca y navegación | Tipografía de referencia |
| --- | --- | --- | --- |
| Original | La carátula principal deja ver las siguientes fundas. | Lista compacta con prioridad para la búsqueda. | Space Grotesk |
| Surco | Plato con control de velocidad, etiqueta giratoria y ficha de edición. | Discos por álbum y divisiones numeradas en ajustes. | Fraunces |
| Pulso | El título, el tempo y el avance componen un cartel. | Pistas numeradas, secciones de alto contraste y transporte lateral en el móvil vertical. | Barlow Condensed |
| Prisma | La portada llena la escena y los créditos se leen sobre una sombra. | Mosaico de portadas y navegación horizontal en escritorio. | Jost |
| Cinta | Las bobinas siguen el tiempo. El contador pertenece al reproductor. | Índice de pistas, visores de texto y teclas de pletina. | DM Mono |
| Cyberpunk | Cartel impreso con cambio diagonal. | Lomo, trama y numeración de pista. | Volt |
| Brisa | Panorámica con bordes pintados. | Cielo, nubes y títulos en cursiva. | Folio |
| 8 bits | Pantalla LCD con cambio por bandas. | Consola portátil, mandos en relieve y textos de píxeles. | Chip |
| Linde | Medallón con transición de eclipse. | Orlas vegetales y capítulos de un cancionero. | Elder |
| Winamp | LCD de siete segmentos, espectro de audio, ecualizador y lista acoplada. | Visores negros, botones en relieve y cursor dorado. | Chip, Panel y Tahoma |
| Classic | Rueda táctil y dial azul en una pantalla LCD. | Menús anidados y controles con relieve metálico. | Helvetica y Roboto |

## Dial de reproducción y radio por internet

El reloj y el selector de posición deben funcionar antes de que haya datos de audio. El lector local de Android devuelve 192 intervalos de energía por pista. La vista adapta las columnas al ancho disponible. Original muestra puntos, Surco trazos finos, Prisma segmentos inclinados y Linde rombos. Conserva los gestos específicos de la carátula, el plato y la rueda.

En el receptor de emisoras, los números indican la posición en las memorias ordenadas por nombre. Los cinco canales próximos comparten una escala táctil. Al arrastrar se previsualiza la selección, al soltar se inicia la conexión y al cancelar se conserva la emisora activa. La rejilla es un dibujo estático del altavoz.

## Al cambiar el tamaño de la ventana

La distribución responde al espacio que recibe la vista después de descontar las barras del sistema, el teclado y los recortes de pantalla. Mantén el mismo documento al cambiar de orientación. El menú lateral se activa en apaisado amplio y en ventanas casi cuadradas. Al dividir la pantalla, calcula el centro a partir de la ventana completa y deja margen a ambos lados. Es una adaptación por proporciones. No se presupone que todo dispositivo ancho tenga una bisagra física en el centro.

## Al añadir una función

1. Usa los mismos eventos de reproducción y claves de preferencias en todos los diseños. Cambiar de interfaz debe conservar la cola, el tema, la posición, el guion y el motor de voz.
2. Dibuja el control en el lugar donde se usa. Una opción con estado visible debe leerse también con teclado o lector de pantalla. Usa texto y forma, además del color.
3. Revisa el espacio que queda con el minirreproductor, la cola o la barra de viaje abiertos. Mantén una alternativa a cada gesto de navegación.
4. Prueba una portada luminosa, otra oscura y una canción sin ilustración. Comprueba los títulos largos, la mezcla en marcha y la preferencia de movimiento reducido.
5. Recorre biblioteca, búsqueda, cola, letras, Mi DJ y ajustes en claro y oscuro. Compara la disposición con el resto de diseños incluso sin la portada.

## Archivos

Las fuentes de terceros llevan sus licencias OFL. Ondia Chip es una fuente original de caja alta que incluye los acentos del español. El sistema visual se distribuye entre `identity.css` (tipos y materiales), `frame.css` (navegación y controles), `collections.css` (biblioteca), `desk.css` (Mi DJ y ajustes), `air.css` (escucha), `fitting.css` (selector) y `editions.css` (ilustraciones, encuadres y controles). Los módulos compartidos `scenes.js`, `air.js` y `titles.js` dibujan el soporte, leen la sesión y miden el espacio del texto. Conserva el orden de carga de estilos. Las reglas de interacción del vinilo y de las transiciones se aplican al final.

Se adaptaron los criterios de composición, finalidad de cada control y adaptación a pantallas pequeñas de [anti-slop](https://github.com/miqdadbadjuber/anti-slop) a una aplicación de música local. El reproductor funciona sin consultar ese repositorio.


## Cambio de canción

El reloj de la mezcla manda en `roller.js`. Si los temas no se solapan se usa una transición corta. El gesto, la pausa, la reconstrucción de la cola y la preferencia de movimiento reducido deben probarse juntos. Las capas temporales son inertes y se retiran al terminar. El progreso de la mezcla no depende de la duración de la animación.


## Carátulas locales

Cada funda creada con `cover` se identifica con `data-sleeve`. El selector de apariencia recibe su propio diseño mediante `data-design`. La interfaz usa `sleeves.js` y `sleeves.css` para componer la portada y sus miniaturas. El trabajador local `press.js` recibe solo los píxeles de la imagen ya cargada. La ruta alternativa usa el mismo algoritmo en la ventana. El máximo de imágenes reutilizables es de seis portadas y 64 miniaturas por ventana. Las miniaturas fuera de vista se liberan.

`wings.js` completa los laterales del área de reproducción manteniendo las proporciones. Las dos caras de la mezcla y el gesto de arrastre usan la misma imagen base que la escucha normal. Al recibir una respuesta de red se comprueba que la funda y el diseño sigan vigentes. Se revoca la dirección local del fondo anterior al cambiar de tema.

La sesión multimedia y la tarjeta de Android comparten una variante nativa ligera de 320 píxeles calculada con `AlbumPrint` en la cola de trabajo de las carátulas. La interfaz de vivo distingue la cápsula de su tarjeta y de la acción de la aplicación. La vista personalizada de Ondia pertenece a `PanelActivity`. El modo Isla Origin mantiene la notificación multimedia y no solicita un segundo aviso de progreso. Consultar [guía de acceso](https://dev.vivo.com.cn/documentCenter/doc/894), [diseño](https://dev.vivo.com.cn/documentCenter/doc/895) y [especificaciones](https://dev.vivo.com.cn/documentCenter/doc/896) para evaluar el servicio de notificaciones propio de vivo.
