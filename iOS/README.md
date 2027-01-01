# Ondia para iPhone y iPad

**2.5.0 beta 4 · Compilación 7 · iOS y iPadOS 17 o posterior · Xcode 26.2 o posterior**

El paquete incluye el proyecto y las bibliotecas de Rust. Consulta las [pruebas y notas para TestFlight](TestFlight.md) antes de firmar y enviar esta compilación desde el Mac.

## Cuentas del DJ en desarrollo

Abre **Mi DJ → Cuentas y consumo**. Conecta un servicio o guarda su clave. **Comprobar acceso al catálogo** consulta los modelos sin generar ni texto ni audio. Elige un guionista y una voz por separado. En **Mi DJ → Voz** puedes buscar la voz por nombre. Activa **Usar los servicios elegidos** y pulsa **Guardar**. La prueba de voz sí genera audio y puede consumir cuota.

| Acceso | Guion, listas y traducción | Voz |
| --- | --- | --- |
| [ChatGPT](https://developers.openai.com/siwc/token-sharing-open-source/sign-in) | Con tu plan si la cuenta y el espacio son aptos. Puedes elegir un modelo al consultar el catálogo. | Usa Apple u otro proveedor |
| [Gemini](https://aistudio.google.com/apikey) | Gemini 3.8 Flash con clave de AI Studio o acceso autorizado a Google Cloud | 30 voces de Gemini 3.8 Flash TTS |
| [Grok](https://console.x.ai/) | Grok 4.7 con clave de xAI | 28 voces en español de España |
| [OpenAI API](https://platform.openai.com/api-keys) | Modelo de texto configurable | 10 voces de Realtime 2.1 Mini |

Gemini, Grok y OpenAI API aplican la cuota del proyecto del desarrollador o de la clave. Los planes personales de las aplicaciones de chat tienen condiciones de uso propias. ChatGPT usa el navegador del sistema y la autorización para proyectos de código abierto. Puedes añadir varias cuentas, elegir la activa, renovar el permiso o cerrar sesión. Una denegación nunca cambia el servicio al de una clave de pago. Si falla una presentación durante la emisión, Ondia conserva la voz de respaldo de Apple.

**Cuentas y consumo** muestra las solicitudes de texto y voz, errores y tokens comunicados por el proveedor. Cada acceso permite poner un tope diario de solicitudes de generación en este dispositivo. Incluye la preparación de viajes, las traducciones y las pruebas de voz. Se reinicia a medianoche. Para consultar el saldo global y los límites reales, abre el enlace del proveedor. Si se alcanza un límite, Ondia espera el plazo de reintento comunicado. Cuando falta ese dato, comprueba el panel y reanuda manualmente.

En **Mi DJ → Guion → Variedad de guiones**, **Automática** usa **Ahorro** al quedar un máximo de dos solicitudes o un 20 % del cupo, y **Máxima variedad** por encima del 60 %. Entre esos extremos y cuando se desconoce el margen elige **Equilibrada**. Compara el tope diario local y los datos de solicitudes del proveedor de los últimos 60 segundos. Ahorro permite reutilizar un guion hasta cinco veces. Equilibrada permite una vez, tras cuatro intervenciones distintas del guion elegido. Máxima variedad solicita siempre texto nuevo. El historial local evita repetir la frase anterior e influye en el estilo de las presentaciones de dispositivo. El texto se guarda en memoria solo para el mismo contexto musical y perfil. La locución se genera por separado y puede tener coste aunque el texto se reutilice.

Las claves de API se guardan en el llavero y entran en la copia cifrada de Ondia. Las sesiones OAuth se guardan aparte en el llavero de este dispositivo y quedan fuera de la copia. Al restaurar una copia, vuelve a autorizar el uso de servicios externos.

### Configuración opcional de acceso a Google

Por defecto se puede usar la clave de AI Studio. Para añadir el botón de Google, configura en Xcode las variables de compilación `ONDIA_GOOGLE_CLIENT_ID` y `ONDIA_GOOGLE_PROJECT` con un cliente OAuth de iOS registrado para el identificador de esta app y el ID del proyecto que contabilizará el uso. Habilita la [API de Gemini](https://ai.google.dev/gemini-api/docs/oauth) y configura el consentimiento para el permiso de Google Cloud `cloud-platform`. La cuenta necesita permiso para consumir servicios en ese proyecto. El retorno usa el esquema del ID de cliente invertido y la ruta `/oauth2redirect`. Los ajustes son identificadores públicos. Nunca incrustes secretos de cliente ni claves en el paquete.

Las pruebas de **AIAccountsTests** usan datos locales y respuestas simuladas. El inicio de sesión completo, el llavero y el audio del proveedor quedan pendientes de una prueba en un iPhone con cuentas autorizadas.

## Reproductor en desarrollo

En **En el aire**, toca el logotipo para cambiar el diseño. En **Ondia**, la portada central deja ver en diagonal el tema anterior y el siguiente según el orden de la cola, incluso en aleatorio. Desliza la portada para cambiar de pista. Si hay espacio, la fila **Después** muestra qué sonará al terminar y abre la cola. En un teléfono pequeño puedes abrirla siempre desde el botón superior.

**Ondia**, **Prisma**, **Brisa** y **Pulso** iluminan el fondo con los colores de la portada. El color se atenúa bajo los controles y se desactiva al aumentar el contraste o reducir la transparencia en los ajustes de accesibilidad del dispositivo.

| Diseño | Qué cambia |
|---|---|
| Ondia | Fundas en diagonal, onda a todo lo ancho y controles circulares. |
| Surco | Título sobre el vinilo descentrado y botón de latón. Toca el disco para frenarlo, gira en ambos sentidos y suéltalo para continuar. |
| Pulso | Cartel naranja con el tempo de la canción o su posición en la cola. |
| Prisma | Portada panorámica con los créditos sobre un degradado. En horizontal o con texto grande, el título se separa de la imagen. |
| Cinta | Carátula en la etiqueta de la casete, bobinas y visor de tiempo. |
| Cyberpunk | Título en mayúsculas, cortes diagonales y teclas de alto contraste. |
| Brisa | Foto enmarcada y mandos redondos en tonos cálidos. |
| 8 bits | Pantalla de consola con el tiempo arriba y cruceta de control. |
| Linde | Página de lectura con botón de reproducción en forma de hoja. |
| Winamp | Visor de tiempo, teclas de equipo de música y posición en la cola. |
| iPod Classic | Portada en perspectiva, barra azul y rueda de navegación. |

## Novedades de la beta 4

En la rama de desarrollo, cada uno de los once diseños tiene su propio dial. Toca el contador para ver cuánto queda de canción. Mientras arrastras la aguja verás el tiempo de destino y, al soltarla, la canción saltará a ese punto. Si aún no hay datos para dibujar la onda, puedes seguir usando la escala de tiempo.

En **Radio FM**, las emisoras favoritas y recientes forman un dial de canales ordenados por nombre. Arrastra para consultar una emisora y suelta para escucharla. El orden se mantiene aunque cambie la última emisora escuchada.

En **Mi DJ → Voz**, ElevenLabs admite un identificador de voz personalizado, cuatro modelos y tres modos de interpretación. Para conservar los ajustes del proveedor, selecciona **Mi voz en ElevenLabs** y deja el ritmo en 1× si el modelo permite cambiarlo. Las pruebas de voz desde la aplicación consumen créditos.

En **En el aire**, usa AirPlay para elegir la salida y pulsa los tres puntos junto al título para abrir el temporizador y las opciones de la canción.

Debajo de los mandos están **Letra**, **Mezcla** y **Sonido**. Cuando Ondia ha medido el tempo, el botón de mezcla muestra los BPM. Si hay espacio, verás **A continuación**. Mientras habla el DJ puedes silenciar su intervención desde ese mismo sitio. En pantallas pequeñas el botón para silenciarlo aparece en la cabecera.

Para abrir la **Cola**, toca la lista de la esquina superior derecha o desliza la portada hacia arriba si la pantalla no necesita desplazamiento. Puedes volver a un tema anterior, tocar el actual para pausar y reanudar, y pulsar **Pista** para encontrarlo si te has desplazado por la lista. **Editar** permite reordenar lo que queda por escuchar. Los viajes conservan su orden.

## Novedades de la beta 3

**Letras bilingües.** Cada verso conserva la letra original. Debajo aparece su traducción entre paréntesis, en un tamaño menor. El idioma se toma de la preferencia de Ondia en iOS o del dispositivo. Puedes ocultar y volver a mostrar las traducciones durante la canción sin repetir la petición.

## Novedades de la beta 2

- **Ondia** muestra las carátulas anterior y siguiente de la cola. Cambian al reordenar y al activar el modo aleatorio. El primer y el último tema se enlazan si repites la cola.
- **Surco** comparte el motor de scratch de Android. En la paleta puedes elegir 33⅓ o 45 rpm. Con música en reproducción, mantén el dedo en el disco para frenarlo, gira hacia delante o hacia atrás y suelta para retomar la pista. El motor trabaja con las muestras de la canción en una ventana de ocho segundos a cada lado. En streaming, el sonido del scratch necesita que la pista esté disponible en el dispositivo. Durante las mezclas y la voz del DJ el gesto está desactivado.
- En **Biblioteca → Estadísticas → Sincronizar escuchas** elige la misma carpeta de iCloud Drive y contraseña que en el Mac. Es opcional. Se comprueba al abrir Ondia y cada dos minutos en primer plano. Se pueden combinar escuchas sin duplicarlas y recuperar copias compatibles sin eliminar las actuales. [Cómo funciona el historial](../docs/copias.md).

## Apoyar a Ondia

En **Ajustes → Apoyar a Ondia** puedes dejar una propina. Hay dos opciones, **Un café para Ondia** y **Dos cafés para Ondia**. StoreKit muestra el precio de cada una en la moneda de tu tienda. Cada compra es voluntaria, sin suscripción ni ventajas.

En **Biblioteca → Temas** verás una sugerencia de Ondia cuando tengas al menos una canción y no haya búsquedas ni filtros activos. Puedes quitarla gratis, incluso sin conexión. Pulsa la **×** del banner o ábrelo y toca **Quitar el banner gratis**. Una propina verificada también oculta la sugerencia. La opción de Ajustes sigue disponible.

Para simular las compras en Xcode, elige el esquema **Ondia Propinas**. Para archivar usa **Ondia**. Consulta la [guía de StoreKit y validación](Propinas.md).

## Qué cambia en 2.5

**En el aire · Mi DJ · Biblioteca · Radio FM · Ajustes**. Cada pestaña conserva su propia navegación. Abre el reproductor desde la barra inferior o toca el minirreproductor para volver a la canción.

### Elige un diseño desde la canción

Toca la paleta de la cabecera. Desliza la portada o elige una miniatura para cambiar el diseño mientras escuchas. Selecciona **Sistema**, **Claro** u **Oscuro**. También puedes hacerlo en **Ajustes → Personalizar**.

| Diseño | Qué probar en el iPhone |
| --- | --- |
| Ondia | La portada tiñe el fondo. Desliza a izquierda y derecha para cambiar de tema. |
| Surco | El vinilo sale por la izquierda, con la carátula circular en el eje y la aguja a la derecha. Gira los surcos para hacer scratch o sujeta el disco para frenar. |
| Pulso | El título va arriba. La portada muestra el tempo medido o el número de pista. |
| Prisma | Los créditos se superponen a la imagen en vertical si hay espacio suficiente. |
| Cinta | Las bobinas giran durante la escucha. Las teclas quedan encima de la barra de tiempo. |
| Cyberpunk | En vertical, aleatorio y repetición se sitúan a la derecha de la portada. |
| Brisa | La carátula forma parte de una postal. Debajo de los mandos se ve el tiempo. |
| 8 bits | Pulsa la cruceta para cambiar de pista, repetir o activar la reproducción aleatoria. |
| Linde | El título precede al arco ilustrado. Los controles siguen ese mismo dibujo. |
| Winamp | La pantalla de texto, la forma de onda y los botones se agrupan en una consola. |
| iPod Classic | Gira la rueda para buscar una posición. Toca **MENU** para recorrer la cola y pulsa el centro para seleccionar. |

En horizontal y en ventanas anchas los mandos pasan a la derecha. Si necesitas letra grande, la pantalla permite desplazarse. Cuando hay contenido que desplazar, usa el botón superior izquierdo para minimizar.

### Biblioteca, radio y letras

- **Biblioteca** adapta las filas y las portadas al diseño. En la vista de lista de Ondia, con más de cuatro temas, puedes recuperar escuchas recientes o las últimas incorporaciones. El menú de filtros permite forzar la lista o las portadas.
- **Radio FM** tiene pestaña propia. Busca una emisora de internet, revisa tus favoritas o añade la URL HTTPS de la emisión. Sal de la radio para volver a la cola.
- **Letra** incluye pausa, avance y progreso. Desliza para leer otra estrofa y toca **Seguir la letra** para volver al verso actual.
- **Estadísticas** está en la barra superior de Biblioteca. Wrapped busca un fragmento de ocho segundos para cada una de sus cinco historias en la música local, los viajes o la caché. Si la pista no está disponible, la historia puede continuar en silencio. Compartir crea una imagen sin sonido. Al cerrar, solo se recupera una cola que Wrapped haya pausado y que siga intacta.

### Más funciones

- En **Mi DJ → Pedir una lista al DJ** puedes describir el ambiente, un artista o un estilo. Configura y guarda el guionista en **Guion** y autoriza el servicio. Las peticiones incluyen títulos, artistas, géneros, etiquetas, hora y personalidad. Las bibliotecas grandes se consultan por lotes y el proveedor puede cobrar por cada petición. Revisa la selección antes de guardarla o reproducirla.
- **Letra → Traducir** muestra el idioma de destino y te pide permiso para enviar las líneas al guionista. En una letra sincronizada, toca el verso o la traducción para saltar a ese punto. Los estribillos conservan sus marcas y los versos idénticos se traducen una sola vez.
- En el menú de una canción, **Editar etiquetas** permite añadir hasta 16 nombres. Usa el buscador o el menú de filtros para localizarlos. Las etiquetas y emisoras favoritas se guardan en la copia común. El historial de escucha se conserva en la extensión de iOS.
- **Navegación y controles.** Desde iOS 26, los menús y los controles usan Liquid Glass. Desde iOS 26.1, el minirreproductor se integra en la barra de pestañas. En versiones anteriores aparece en su propia banda. Desliza sobre él hacia arriba para volver a la canción o hacia los lados para cambiar de tema. En iPad, desde iPadOS 18, las pestañas pueden convertirse en barra lateral.
- **Biblioteca.** Busca combinando palabras del título, artista, álbum o estilo. El menú de filtros permite elegir la fuente, ordenar los temas y cambiar entre lista y portadas. Mantén pulsada una canción para abrir su álbum, añadirla a una lista o elegir entre reproducirla después y dejarla al final de la cola.
- **Mi DJ.** En **Emisión** elige la frecuencia de las intervenciones. En **Guion** ajusta la personalidad. En **Voz** selecciona el proveedor y prueba el resultado. Puedes buscar estos ajustes y los de sonido desde **Ajustes**.
- **Sonido y mezcla.** Ajusta el volumen del DJ y la nivelación de la música. El ecualizador de cinco bandas incluye ocho perfiles. Toca dos veces el valor en dB de una banda para devolverla a cero.

### Controles del reproductor

Desliza la portada hacia un lado para ver el tema adyacente y suéltala para cambiar. Si el contenido cabe en la pantalla, desliza hacia abajo para volver a la última pestaña.

En **Surco** el plato queda a la vista sin funda cuadrada. Para cambiar de tema desliza el dedo desde el centro de la etiqueta, desplazado a la izquierda, o desde el título. En los surcos puedes frenar y girar en ambos sentidos. La aguja sigue la posición real de la pista. Con VoiceOver, ajusta el plato deslizando hacia arriba o abajo para avanzar o retroceder una vuelta. **Reducir movimiento** detiene la animación automática de la carátula y conserva el giro manual.

La imagen y el título siguen el progreso del fundido. La barra de tiempo muestra la energía medida en la canción cuando se completa el análisis. Puedes pulsar una línea de letra sincronizada para escucharla desde ese punto o desplazarte y pulsar **Seguir la letra** para volver a la voz.

![Tres carátulas procesadas con cinco estilos](../docs/portadas-ios.jpg)

De izquierda a derecha, tratamiento de la imagen de origen con Ondia, 8 bits, Brisa, Cyberpunk y Linde. La muestra procede del procesador de carátulas y se tomó antes de añadir los marcos y los controles en SwiftUI.

### Preparar un viaje sin conexión

1. En **Biblioteca → Viajes → Preparar un viaje**, elige entre 1 y 24 horas de música de la biblioteca, los favoritos o una lista. La duración es aproximada y depende de la música disponible.
2. Activa **Con DJ** y elige una frecuencia fija, al azar o según los cambios de estilo. En **Revisar la sesión**, toca un tema para añadir o quitar su intervención. Puedes recuperar la propuesta inicial.
3. Pulsa **Descargar** para preparar las voces y guardar la música, las letras y las carátulas disponibles. Los servicios externos que hayas elegido pueden generar cargos. Mantén Ondia abierta durante la preparación.
4. Vuelve a **Biblioteca → Viajes** para escuchar la sesión. El orden permanece fijo para que cada voz acompañe al tema elegido.

## Abrir en el Mac

1. Descomprime el paquete completo. Abre Xcode 26.2 o posterior una primera vez para instalar el SDK de iOS y los componentes que pida.
2. En la raíz del proyecto ejecuta **Preparar-Ondia.command**. También puedes abrir Terminal en esa carpeta y escribir `bash Preparar-Ondia.command`. La comprobación compila las pruebas portables, los tres esquemas de simulador y la versión de dispositivo sin firma. Al terminar abre el proyecto. El registro queda en **iOS/.build/Comprobacion.log**.
3. También puedes abrir **iOS/Ondia.xcodeproj** directamente. Elige el esquema **Ondia**, un simulador de iPhone y pulsa ⌘R. En **En el aire → Probar la radio** hay tres maquetas del proyecto. No se requiere cuenta de Ondia, servidor, clave de IA ni instalación de Rust.
4. Para probar en un dispositivo real añade tu cuenta en **Xcode → Settings → Apple Accounts**. En **Ondia → Signing & Capabilities** selecciona el equipo de Apple en todas las configuraciones que vayas a utilizar. Si compilas una variante propia, usa un identificador de app de tu equipo. La firma es automática. El paquete se distribuye sin certificados ni perfiles.

Se han incluido las bibliotecas de Rust para dispositivo arm64 y simulador arm64/x86_64. El puente llama a los archivos de ritmo, mezcla y nivelación que utiliza el resto del proyecto. Se añade la inferencia del detector vocal de Ondia. La reproducción usa AVAudioEngine, AVPlayer y AVSpeechSynthesizer. La interfaz está escrita en SwiftUI con ciclo de vida UIKit y una única sesión de audio compartida por todas las escenas.

### Comparar los once diseños en el simulador

Abre **Ver-disenos.command** en la carpeta principal. Requiere un simulador de iPhone con iOS 26.1 o posterior instalado en Xcode. Compila en modo de depuración, crea un simulador temporal, carga las maquetas en pausa y guarda una captura por diseño en **iOS/.build**. Al terminar abre la carpeta de imágenes y elimina solo el simulador que ha creado. Para comparar la versión clara, ejecuta `bash Ver-disenos.command Claro`. No firma ni envía una compilación.

## Migrar tu configuración

En la app de origen abre **Ajustes → Copia de seguridad** y exporta un archivo con extensión **.ondia**. Guarda la contraseña por separado. Pasa el archivo al iPhone por Archivos o AirDrop.

En Ondia abre **Ajustes → Copias de seguridad → Importar**. Elige el archivo, escribe la contraseña y revisa el resumen de servidores, claves, listas y cola. Confirma la sustitución únicamente si confías en la procedencia. Comprueba en **Mi DJ** qué proveedores quieres usar. Tras restaurar, los servicios de IA externos y las búsquedas de letras quedan desactivados hasta que los autorices en este dispositivo.

Si importas una copia de Android o Mac, Ondia reconstruye los identificadores de servidor y permite añadir tus archivos o carpetas desde Archivos. Solo se enlaza automáticamente una coincidencia local inequívoca. Las referencias pendientes se conservan. Puedes consultar el [formato común y sus pruebas](../docs/copias.md).

## Primera subida a TestFlight

### Desde el Mac con el lanzador

El asistente de este repositorio comprueba que el identificador de la app sea **es.ivsu.ondia**. Para una variante con otro identificador, sigue el [procedimiento manual](#procedimiento-manual-y-comprobaciones-de-la-beta).

Abre Xcode 26.2 o posterior e instala los componentes de iOS. En **Xcode → Settings → Apple Accounts** inicia sesión con la cuenta del equipo de Apple Developer. Ejecuta **Subir-a-TestFlight.command** desde la carpeta principal o abre Terminal en esa carpeta y escribe `bash Subir-a-TestFlight.command`.

El lanzador compila en Release para iPhone y iPad, comprueba los recursos y usa el esquema **Ondia**. La integración con CarPlay se mantiene en su esquema propio. Si falta el equipo de firma, se abre el proyecto. Elige el proyecto azul **Ondia → TARGETS → Ondia → Signing & Capabilities → All → Team**, selecciona tu equipo de pago y deja activada la firma automática. Guarda con ⌘S, vuelve a Terminal y pulsa Intro. Aparecerá la ruta al archivo una vez verificada la firma.

- Si falta la ficha o quieres revisar el envío, pulsa Intro. En Organizer selecciona **Distribute App → App Store Connect → Upload**. Si Xcode te pide crear la ficha, comprueba el identificador **es.ivsu.ondia** y los datos de la app.
- Si ya tienes la ficha de **es.ivsu.ondia**, responde **S** para que Xcode envíe el archivo a Apple desde Terminal. Puede ajustar el número de compilación. Si se interrumpe el envío, comprueba antes si la compilación ya figura en App Store Connect. Conserva el archivo para reabrirlo en Organizer.
- En **App Store Connect → Ondia → TestFlight** espera al final del procesamiento y comprueba si Apple pide información sobre cifrado. El lanzador no invita a nadie ni solicita revisión para vender la app.

Cada ejecución guarda el registro y, si llega a archivarse, el archivo firmado en una subcarpeta privada de **iOS/.build**. No compartas la carpeta. Si necesitas ayuda, copia solo el primer mensaje de error y omite identificadores personales. Guarda el archivo de cada versión que distribuyas junto con sus símbolos.

Para comprobar solo la compilación de dispositivo, usa `bash Subir-a-TestFlight.command --comprobar`. Con `--organizador` el envío siempre se completa en Xcode. Con `--subir` se intenta el envío directo una vez verificado el archivo. Esta última opción requiere una ficha existente. El proceso de subida solo usa las herramientas de Apple en el Mac. No hay que pegar contraseñas ni claves en el lanzador.

### Procedimiento manual y comprobaciones de la beta

1. Confirma la activación del Apple Developer Program y el acceso a App Store Connect. Usa el equipo de pago asociado a la ficha. No hace falta compartir contraseñas ni certificados con nadie.
2. Registra el identificador de la app en tu equipo si aún no existe. En [App Store Connect](https://appstoreconnect.apple.com/apps) crea una app de iOS con el mismo identificador, nombre disponible y español de España. Puedes usar **ONDIA-IOS-001** como SKU si está libre en la cuenta.
3. Sigue las [pruebas de la beta](TestFlight.md) en un dispositivo real y revisa la [configuración de las propinas](Propinas.md). Comprueba que el archivo corresponda a la versión 2.5.0 y a la compilación 7 prevista.
4. Para la primera subida elige **Ondia** y **Any iOS Device (arm64)**. Usa **Product → Archive**. En Organizer selecciona **Validate App** y después **Distribute App → App Store Connect → Upload**. Si quieres invitar a participantes externos, evita la opción **TestFlight Internal Only**. El archivo firmado también se puede crear desde Terminal con **iOS/Tools/archive.sh**, indicando TEAM_ID y, si hiciera falta, BUNDLE_ID y BUILD_NUMBER. El script no sube la app.
5. Tras el procesamiento, abre **TestFlight** en App Store Connect. Resuelve el cuestionario de cifrado según el binario real, que incluye HTTPS, llavero y copias cifradas. Revisa las declaraciones de privacidad, los permisos de los recursos y la licencia antes de distribuir. Completa la información de beta y el correo de contacto. Para la prueba interna crea el grupo y asigna la compilación. Para pruebas externas usa un grupo externo y envía la compilación a revisión beta cuando lo solicite Apple.
6. Incrementa el número de compilación en cada envío de la misma versión. Comprueba que coincida en las configuraciones de archivo.

### CarPlay

El esquema **Ondia CarPlay** compila el navegador del coche y la pantalla de reproducción de Apple. Cuenta con favoritos, listas, viajes y biblioteca. El esquema normal utiliza los controles del sistema y AirPlay. Solo el esquema del coche añade la escena y el permiso **com.apple.developer.carplay-audio**. [Solicita acceso a CarPlay](https://developer.apple.com/carplay/) para el identificador de Ondia. Cuando esté aprobado, comprueba los perfiles y ensaya la conexión en el simulador y en un coche antes de distribuir ese esquema. No abras una segunda ficha.

## Alcance de esta beta

- Archivos y carpetas, portadas y letras locales, búsqueda, favoritos, listas, cola editable y reproducción aleatoria por estilos o tempo.
- Subsonic, Nextcloud Music y servidor Ondia por HTTPS. Subsonic clásico permite iniciar la pista antes de completar la descarga. Las conexiones que requieren cabeceras privadas o POST esperan a tener un fichero local. Se pueden precargar canciones y vaciar la caché. Los ajustes permiten configurar un servidor principal. Si la copia incluye ambos tipos de servidor, se conservan también las referencias y credenciales del servidor secundario.
- DJ de dispositivo con presentaciones, datos documentados y voces de Apple. El campo libre de personalidad requiere un guionista de IA. Además de las cuentas anteriores, se conserva el guion con una API compatible y la voz independiente con ElevenLabs, Magnific o VoiceStudio por HTTPS. Las llamadas son opcionales y pueden generar cargos. No se han probado con cuentas reales.
- Fundidos, pulso, compás estimado, detector de voz al principio y al final, ganancia, ecualizador, temporizador, controles en pantalla bloqueada, reproducción en segundo plano y AirPlay. La planificación del DJ depende de estimaciones y de los tiempos de generación. La primera intervención en la nube puede retrasar la entrada.
- La pantalla bloqueada y la isla dinámica usan los controles multimedia del sistema. Esta beta prescinde de una Live Activity independiente.
- Quedan fuera de esta beta Google Cast, la descarga de modelos de voz pesados, el entrenamiento local de perfiles y el control de otros reproductores mediante el DJ universal de Android. No se importa música de servicios con DRM.

## Desarrollo

El proyecto ya está generado. Si añades fuentes, regenera con **python3 iOS/Tools/project.py** desde la raíz y revisa la firma del equipo. Para cambiar los manifiestos modifica **iOS/Tools/metadata.py**. Las pruebas de Swift en macOS se lanzan con **bash iOS/Tools/check-mac.sh**. En Linux se puede comprobar el coordinador con **bash iOS/Tests/Radio/run.sh**. Esta prueba usa una reproducción simulada y un perfil temporal vacío.

Para recompilar las bibliotecas instala Rust con rustup, añade los destinos con **rustup target add aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios** y ejecuta **bash iOS/Tools/build-rust.sh**. Verifica los cálculos y la ABI con **bash iOS/Tests/EngineTests.sh**. El crate de iOS no necesita descargar dependencias de terceros.

[Requisitos del SDK](https://developer.apple.com/support/upcoming-requirements/) · [Crear una ficha](https://developer.apple.com/help/app-store-connect/create-an-app-record/add-a-new-app) · [TestFlight](https://developer.apple.com/testflight/) · [Guía de CarPlay](https://developer.apple.com/documentation/carplay/integrating-your-audio-app-with-carplay)
