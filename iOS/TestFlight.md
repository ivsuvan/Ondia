# Ondia 2.5.0 beta 4 · Pruebas de TestFlight

**Compilación 7 · iOS y iPadOS 17 o posterior · Xcode 26.2 o posterior**

Consulta la [validación en Mac](README.md#abrir-en-el-mac) y la [guía de propinas](Propinas.md). Los textos siguientes son una propuesta para la ficha de pruebas.

## Descripción para TestFlight

Ondia convierte tu colección de música en una radio personal. Puedes escuchar las tres maquetas incluidas, añadir archivos y conectar tu servidor de música. El DJ prepara sus entradas con antelación y la mezcla adapta el ritmo y el volumen. Para escuchar sin cobertura puedes guardar una sesión completa con las intervenciones del DJ.

## Qué probar

- En el diseño Ondia, escucha **Kilómetro azul** en medio de las tres maquetas. Desliza la carátula a izquierda y derecha. Comprueba que las fundas se enderezan al avanzar y que **Reducir movimiento** evita ese desplazamiento.
- Abre la cola con el icono o deslizando la portada hacia arriba. Pausa el tema actual, edita sus etiquetas, salta a una pista anterior y arrastra el borde superior de la hoja para ampliarla. Con un viaje activo comprueba que no se puede alterar el orden.
- En una cola larga, toca el contador de pistas para volver al tema actual. Reordena solo las siguientes. Cuando repitas una canción, comprueba que el pie indique **Se repite**. Con el DJ activo, verifica que se puede silenciar y que los mandos siguen en su sitio.
- En modo horizontal y en la ventana dividida del iPad, comprueba que se puede acceder a la cola y al menú del tema. Con letra muy grande, desliza en vertical para leer y usa los botones de la cabecera para abrir la cola y minimizar.

- En **Ondia**, crea una cola con temas repetidos, muévelos y prueba el orden aleatorio. Compara los laterales con la cola, incluidos los extremos con y sin repetición.
- En **Surco**, sujeta el disco a mitad de una canción local. Comprueba el freno, el sonido en ambos sentidos y el impulso al soltar. Repite a 33⅓ y 45 rpm. Prueba la pausa, un cambio de pista y la desconexión de auriculares durante el gesto.
- Con una carpeta de prueba en iCloud Drive, conecta Mac y iPhone, escucha en ambos, sincroniza dos veces y comprueba los totales. Intenta conectar con contraseña errónea y verifica que no se sustituya ningún archivo. Desconecta, reinicia y verifica que sigue el historial local.

- Alterna **En el aire**, **Mi DJ**, **Biblioteca**, **Radio FM** y **Ajustes**. Al volver al reproductor comprueba que la canción sigue en su posición y que la cola conserva el orden.
- Abre la paleta mientras suena una pista. Compara los once diseños, gira la pantalla y activa letra grande. En Prisma, comprueba los créditos con una portada blanca. En Cyberpunk, prueba los botones laterales. En 8 bits, prueba las cuatro direcciones.
- Comprueba que cada traducción aparezca debajo del original entre paréntesis, también con texto grande. Ocúltala y muéstrala de nuevo. Toca la traducción de un estribillo repetido y comprueba el salto. Cambia de pista durante una petición y revisa que no aparezcan traducciones de la pista anterior.
- Repite la prueba con letra sin tiempos. Cambia el idioma de la app o del dispositivo y comprueba que la siguiente traducción use esa preferencia.
- En la letra sincronizada, pausa y vuelve a reproducir sin cerrar la pantalla. Desplázate y recupera la línea activa. Prueba los gestos verticales cuando la pantalla necesite desplazamiento.
- Abre Wrapped sin conexión. Escucha el fragmento de cada historia y comprueba el título, la pausa, el silencio y el regreso a la cola. Prueba una pista ausente y la desconexión de los auriculares.

- Busca una emisión HTTPS, guárdala y vuelve a tu cola. Comprueba los controles de la pantalla bloqueada, el modo avión y el cambio de salida de audio.
- Escucha varias pistas, adelanta una, pausa y comprueba el historial en Biblioteca. Recorre las cinco pantallas de Wrapped y comparte una imagen. Comprueba la salida al finalizar.
- Guarda y busca una etiqueta. Prueba la rueda de iPod Classic y comprueba que la aguja de Surco se detiene antes de la etiqueta.
- Si usas un guionista autorizado, pídele una lista por ambiente y comprueba que todos los temas estén en tu biblioteca. Abre la letra, pulsa **Traducir** y comprueba el idioma automático antes de confirmar. Estas dos funciones pueden generar cargos del proveedor.

1. Pulsa **Probar la radio** y escucha el paso del primer tema al segundo. Fíjate en cuándo entra el DJ y si la música recupera su volumen al terminar la voz.
2. Abre **Ajustes → Personalizar** mientras suena una canción. Prueba dos diseños y vuelve al reproductor desde la barra inferior. Comprueba que la carátula y el título cambian al saltar de tema.
3. En **Biblioteca**, busca un álbum o artista, mantén pulsado un tema y elige **Reproducir después**. Abre la cola y cambia el orden. Bloquea el dispositivo y prueba los mandos de los auriculares.
4. Si tienes suficiente música, prepara un viaje de una hora. En **Revisar la sesión**, cambia dos intervenciones. Cuando termine la descarga, escucha la sesión en modo avión.
5. Si tienes una copia de Ondia, comprueba cómo recupera tus listas al volver a importar las canciones.
6. En **Biblioteca → Temas**, borra la búsqueda y elige **Todas las fuentes**. Con una canción o más, abre la sugerencia del café. Activa el modo avión y toca **Quitar el banner gratis**. Vuelve a abrir la app y comprueba que la sugerencia sigue oculta.
7. Con conexión, ve a **Ajustes → Apoyar a Ondia**. Comprueba los precios de los dos cafés, cancela una compra y prueba a completar otra. En TestFlight las compras se simulan sin cargos reales.

Si algo falla, indica el modelo de dispositivo, la versión del sistema, el origen de la pista y el instante en que ocurrió. No envíes claves, contraseñas ni copias de seguridad junto con tus comentarios.

## Notas para App Review

Ondia permite probar la radio sin iniciar sesión. En una instalación nueva, pulse **En el aire → Probar la radio** para escuchar tres maquetas instrumentales originales. El guionista local y la voz del sistema funcionan sin claves de API. Bloquee la pantalla para comprobar la reproducción en segundo plano y los controles.

Abra **Ajustes → Apoyar a Ondia** para revisar **Un café para Ondia** (`es.ivsu.ondia.tip.one`) y **Dos cafés para Ondia** (`es.ivsu.ondia.tip.two`). Son propinas voluntarias de tipo consumible. Se pueden repetir y no desbloquean funciones ni generan suscripciones.

Tras añadir las maquetas, **Biblioteca → Temas** muestra un banner propio de Ondia si la búsqueda está vacía y no hay filtros. El banner abre la misma pantalla de propinas. Puede ocultarlo gratis con la **×** o con **Quitar el banner gratis**, incluso sin conexión. Una compra verificada también lo oculta. La pantalla de propinas sigue accesible desde Ajustes.

## Comprobaciones antes de enviar

- [ ] En Xcode 26.2 o posterior, compilar **Ondia** y **Ondia CarPlay** para simulador. Archivar **Ondia** para dispositivo. Comprobar el equipo, la versión 2.5.0, la compilación 7, los recursos, la firma y la validación de Organizer.
- [ ] Probar los dos consumibles en **Ondia Propinas**. Verificar por separado el cierre con **×**, la retirada gratuita sin conexión y la ocultación tras una compra verificada. Confirmar que **Ondia** y **Ondia CarPlay** tienen desactivada la configuración local de StoreKit.
- [ ] Probar la navegación en iOS 17, la barra lateral en iPadOS 18 o posterior, los menús Liquid Glass en iOS 26 y el minirreproductor integrado a partir de iOS 26.1. Comprobar que solo aparece un minirreproductor y que los gestos cambian de canción o abren el reproductor.
- [ ] Verificar iPhone pequeño y grande, iPad en multitarea, horizontal, letras grandes, VoiceOver, Reducir movimiento, Reducir transparencia y Aumentar contraste. Probar los once diseños en claro y oscuro con portadas reales y ausentes. Revisar títulos largos, transiciones y controles de Surco.
- [ ] Buscar por varias palabras sin tildes, alternar entre portadas y lista, filtrar por servidor y abrir dos álbumes homónimos de artistas distintos. Comprobar que la cola conserva la selección al marcar favoritos o renombrar listas.
- [ ] Cambiar el guionista y la voz por separado. Guardar, probar y cancelar una locución. Probar los perfiles del ecualizador y devolver una banda a cero con un doble toque. Comprobar la nivelación y el volumen independiente del DJ.
- [ ] Probar con una instalación limpia, voces no descargadas, denegación de red local y falta de espacio. Comprobar arranque y reproducción en modo avión.
- [ ] Escuchar el cruce entre canciones con voz temprana y tardía, un tema de 44,1 kHz y otro de 48 kHz. Probar un archivo mono. Verificar que la intervención no tape al cantante y que el volumen regrese al terminar.
- [ ] Reordenar la cola mientras se genera una locución. Probar avances rápidos, bloqueo, pausa desde auriculares, interrupción telefónica, desconexión de Bluetooth y AirPlay.
- [ ] Abrir una carpeta con audio, portada y LRC. Comprobar el acceso posterior sin depender de la carpeta original. Probar Subsonic y Nextcloud con una cuenta de prueba.
- [ ] Preparar un viaje con frecuencia fija, al azar y según los cambios de estilo. Editar las intervenciones en la vista previa y confirmar que las voces del viaje se solicitan solo al pulsar **Descargar**. Comprobar también un viaje sin DJ.
- [ ] Descargar una hora de viaje, cancelar una segunda sesión, vaciar la caché, desconectar la red y reproducir la primera. Comprobar letras, carátulas, intervenciones elegidas y eliminación independiente del viaje.
- [ ] Exportar una copia de prueba en cada sistema y restaurarla en los otros dos. Verificar contraseña errónea y archivo truncado sin cambios de datos. Revisar la cola con una canción ausente, añadirla después y comprobar su posición.
- [ ] Revisar el texto de privacidad y los servicios activados, la información de cifrado, los derechos de distribución, el correo de soporte y los datos de contacto reales de revisión.
- [ ] Para el esquema del coche, verificar el permiso aprobado, la conexión y desconexión de CarPlay y la continuidad entre teléfono, pantalla bloqueada y coche.

## Alcance de las pruebas locales

Las pruebas portables cubren las reglas de distribución de las once ediciones, la selección y el control de los fragmentos de Wrapped con una salida simulada, el [intercambio de copias](../docs/copias.md), la cola y el estado de la radio con reproducción simulada, el motor Rust y la búsqueda y ordenación en un catálogo de 5.000 temas. La interfaz, la reproducción real y las integraciones con el sistema requieren comprobaciones en Xcode y dispositivos Apple. Sigue la [guía de envío](README.md#primera-subida-a-testflight) después de validar la compilación.
