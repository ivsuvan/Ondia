# Ondia para Mac · 2.5.5

Puedes escuchar música guardada en el Mac, un catálogo Subsonic y un servidor de Ondia desde la misma ventana.

Si ya usabas una versión anterior, cierra Ondia con **⌘ Q** y sustituye la aplicación en **Aplicaciones**. El identificador se mantiene. Tus perfiles y el modelo VoxCPM2 de la versión 1.3 siguen disponibles. No hace falta volver a importar el audio ni instalar el modelo.

## Guionista, voz y consumo

En **Mi DJ → Cuentas y uso**, elige una conexión. Para escribir con tu plan de ChatGPT, pulsa **Continuar con ChatGPT** y autoriza a Ondia en el navegador. Consulta los modelos y activa el guion. Puedes combinarlo con una voz del Mac, de ElevenLabs o de otro proveedor. ChatGPT y la API de OpenAI tienen accesos independientes.

Gemini y Grok permiten escribir y hablar. Para Gemini puedes guardar una clave de AI Studio o conectar Google con tu proyecto y un cliente OAuth de escritorio. Para Grok guarda una clave de la consola de xAI. En **Voz** se elige el locutor. Tienes 30 voces de Gemini y 28 de Grok. La síntesis externa y la preparación anticipada pueden consumir saldo.

La tabla separa hoy y los últimos siete días. El tope diario es local, por conexión y compartido por los guiones y la voz de ese servicio. Para consultar el gasto total usa el enlace al proveedor. Los datos de acceso se protegen mediante el llavero y las sesiones de navegador quedan fuera de las copias.

En **Personalidad → Variedad de guiones**, Ahorro permite recuperar una presentación compatible tras oír otra. Equilibrada espera diez intervenciones. Máxima variedad solicita un texto nuevo y revisa hasta 32 intervenciones. Automática elige según el margen de solicitudes conocido o usa Equilibrada. La memoria de guiones se vacía al cerrar la aplicación o cambiar el acceso. Consulta la [guía de conexiones](../docs/cuentas.md).

## Dial de reproducción

Pulsa el reloj de la barra inferior para alternar entre el tiempo transcurrido y el que queda. Arrastra la aguja o pulsa en la escala para ir a otra parte del tema. Winamp conserva su contador y el iPod su rueda.

La forma de onda refleja la energía del audio. Para pistas locales de hasta 12 minutos y 32 MiB se intenta leer la canción completa. En otros casos, como el audio de un servidor, el dibujo crece al escuchar. Si faltan datos, la regla sigue disponible cuando se conoce la duración.

## Letras bilingües

Abre una letra y pulsa **Traducir**. Ondia elige el idioma preferido en el Mac, incluida la variante regional. Antes de enviar el texto al guionista seleccionado, muestra el idioma y pide confirmación. La consulta puede tener coste.

La traducción aparece debajo de cada verso, en letra más pequeña y entre paréntesis. Las marcas de tiempo y el resaltado de palabras corresponden al original. Pulsar sobre la traducción salta al principio del verso si tiene marca de tiempo. **Ocultar** y **Mostrar** permiten cambiar la vista sin repetir la petición mientras la letra siga abierta. Las líneas sin texto o que coincidan en ambos idiomas se muestran una sola vez. La letra guardada permanece intacta.

## Conservar y recuperar las escuchas

Antes de sustituir la aplicación, cierra Ondia con **⌘ Q**. Para conservar una copia del perfil anterior, usa **Ir → Ir a la carpeta** en Finder y abre `~/Library/Application Support/`. Copia la carpeta **Ondia** a un lugar privado. Ese perfil también puede contener datos personales.

Al abrir la versión 2.5, Ondia busca el historial local anterior y lo incorpora a `Escuchas/escuchas.sqlite` dentro del perfil. Actualiza la copia local `Escuchas/historial.json` cada dos minutos si hay cambios y al cerrar. Esta copia comparte el disco del Mac. Para protegerte de la pérdida de todo el perfil, conserva además una copia externa.

Si te faltan escuchas, ve a **Estadísticas → Sincronizar y recuperar**.

- En **Buscar en un perfil anterior** puedes seleccionar una copia anterior de la carpeta **Ondia** o **IndexedDB**, por ejemplo recuperada de Time Machine en otra ubicación. Conserva el perfil actual. Ondia lee una copia temporal y muestra el número de registros antes de combinar.
- **Abrir una copia** admite `historial.json` o un archivo cifrado `.ondia` que contenga escuchas. Solo recupera el historial. Las copias generales de Mac hasta la versión 2.4.1 omitían las escuchas.
- Para sincronizar, crea una carpeta dedicada en iCloud Drive. Elige la misma carpeta y contraseña en ambos dispositivos. En el iPhone ve a **Biblioteca → Estadísticas → Sincronizar escuchas**. Guarda la contraseña por separado. Desconectar mantiene intactos los archivos. Borrar el historial local también desconecta la carpeta. Volver a conectarla puede recuperar las escuchas externas.

## Biblioteca y emisoras

- Abre **Radio FM** para buscar por nombre en Radio Browser, explorar España o guardar una URL HTTPS directa de audio. Usa el corazón para marcar una favorita. La compatibilidad de cada emisión depende del formato y de la conexión.
- **Mi dial** numera por nombre las favoritas y las últimas 20 emisoras escuchadas. Son memorias de radio por Internet. Al arrastrar se previsualiza la emisora y solo se sintoniza al soltar. Puedes quitar una reciente con la ×.
- Al reanudar una emisora se vuelve al directo. **Reanudar mi música** cierra la emisión y reproduce la cola de canciones. La búsqueda se envía al directorio y al escuchar te conectas a la emisora. Las recientes se guardan en este Mac.
- En **Estadísticas**, consulta el historial, los minutos y las clasificaciones por tema, artista o género. Se cuentan los intervalos en que avanza la música, con un mínimo de un segundo acumulado por escucha. Las pausas, los saltos y las emisiones de radio web quedan fuera. El historial se mantiene en el Mac hasta que elijas compartirlo o hacer una copia externa.
- **Wrapped** muestra cinco pantallas. Toca los lados para avanzar o volver y usa Compartir para enviar la tarjeta visible como PNG. Si la música está en pausa, la presentación usa una base instrumental incluida. La imagen exportada no contiene audio.
- En el menú de cada canción encontrarás **Etiquetas**. Usa las de tu biblioteca o crea una nueva. Las etiquetas y emisoras favoritas viajan en la copia cifrada.
- Abre **Listas** y pide una selección al DJ. Por ejemplo, «Empieza con soul suave y acaba con rock de carretera, sin repetir artista». El modelo de guion recibe tu petición y una selección de metadatos de la biblioteca. Solo se admiten temas del catálogo. La acción **Traducir** de la letra comparte el texto con el guionista y conserva el original. Configura primero el guionista de OpenAI o Gemini. Las consultas pueden generar cargos del proveedor.
- En **Personalizar** encontrarás la rueda del iPod Classic, los nuevos diseños de Cyberpunk, Brisa, 8 bits y Linde, y el plato de Surco con una sola banda continua.

En la edición **Original**, la portada izquierda corresponde al tema anterior de la cola y la derecha al siguiente. Los extremos se enlazan al repetir la cola.

## Primera escucha

1. Descomprime **Ondia-Mac-2.5.5-arm64.zip** en Finder y arrastra **Ondia.app** a **Aplicaciones**. Esta versión es para Mac con chip de Apple y macOS 13 o posterior. Los modelos locales descargables Piper y Kokoro requieren macOS 14 o posterior.
2. Abre Ondia. Lleva firma ad hoc y carece de certificado Developer ID y de notarización de Apple. Si macOS avisa de que desconoce al desarrollador, consulta la [guía de Apple](https://support.apple.com/es-es/guide/mac-help/-mh40616/mac). Solo si confías en la descarga, después de intentar abrirla una vez, usa **Ajustes del Sistema → Privacidad y seguridad → Abrir igualmente**. Si macOS indica que el archivo está dañado o que contiene software malicioso, detente.
3. Pulsa **Reproducir** para escuchar las tres pistas de demostración. En **Mi DJ** puedes cambiar la voz, escuchar una muestra o pedirle que hable. El ajuste inicial utiliza una voz española instalada en el Mac. Si no tienes una, instálala en Accesibilidad o elige otro motor.
4. Arrastra una carpeta de música a la ventana o elige **Fuentes → Añadir carpeta**. Las muestras se retiran de la vista al incorporar tu música y vuelven si vacías el catálogo. Para trasladar la configuración desde Android usa una copia de seguridad.

## Copias de seguridad

En **Ajustes → Copia de seguridad**, elige **Exportar copia**, confirma una contraseña de ocho caracteres o más y guarda el archivo `.ondia` en Finder. Guarda la contraseña por separado. Sin ella no podrás abrir la copia.

**Importar copia** admite archivos de Mac, iOS y Android. Las escuchas se combinan con las que ya tenías. Antes de confirmar, comprueba los servidores y el resumen. Solo importa archivos de confianza. Se reemplazan las listas, los favoritos, la cola y los ajustes compatibles. Las credenciales incluidas se guardan en el llavero del Mac. Las ausentes se conservan.

Se trasladan la configuración del DJ y las referencias musicales. Entre dos Mac también se guardan la ventana, las preferencias de letras, las tandas, el historial del DJ, la ecualización y los análisis de ritmo y nivel. Si cambia la ubicación de tu música, elige sus carpetas en Finder para que Ondia compare título, artista y duración. Una coincidencia ambigua queda sin vincular. Los audios locales, muestras de voces, modelos descargados y cachés se quedan en el equipo de origen.

## Dónde está cada cosa

- **En el aire** (⌘1) reúne la portada y los controles de la emisora. Al pie de **Cola** puedes activar la mezcla o consultar el tempo.
- **Biblioteca** (⌘2) conserva los filtros y las listas. El lateral incluye accesos a Favoritas, Letras y Fuentes.
- **Mi DJ** (⌘3) agrupa **Intervenciones**, **Personalidad**, **Voz**, **Cuentas y uso** y **Emisora**. El guionista se elige en Personalidad. Puedes cambiar de voz por separado.
- **Ajustes** (⌘,) tiene buscador y accesos a cada apartado. Prueba «BPM», «ecualizador», «VoxCPM2» o «soul.md».

## Ordenar la cola

Arrastra una canción hasta la línea que indica dónde quedará. También puedes pulsar **⋯** o hacer clic secundario en la fila y elegir **Subir en la cola** o **Bajar en la cola**. Con el teclado, lleva el foco a la canción y pulsa **⌥ ↑** o **⌥ ↓**. El foco sigue a la canción, incluso si hay dos copias del mismo tema en la cola.

Al soltar una canción, [Motion](https://motion.dev/) desplaza brevemente las filas visibles que cambian de posición. Con **Reducir movimiento** en macOS, el cambio es inmediato. En ambos casos Ondia anuncia la posición nueva sin interrumpir la reproducción.

## Medir el pulso de una canción

En **Biblioteca**, abre el menú **⋯** del tema y elige **Medir BPM**. Es independiente del interruptor de mezcla. Ondia analiza hasta tres tramos del audio, compara las medidas y guarda el resultado en el dispositivo. Para música en streaming puede leer fragmentos del servidor. Si faltan los datos necesarios, prueba de nuevo cuando la canción esté descargada.

Una misma base puede escucharse a 81 o 162 BPM según qué golpes sigas. **÷2**, **Auto** y **×2** permiten elegir el pulso que se usará en las mezclas. Se conserva la velocidad normal de la canción y el archivo queda intacto. Pulsa **Volver a medir** para repetir el análisis. La entrada y la salida se estudian también por separado para sincronizar las transiciones.

## Del final de la canción al DJ

Cuando la voz está preparada, Ondia atenúa el final y da entrada al DJ con un fundido de hasta 1,35 segundos. El análisis local examina los últimos 20 segundos y descuenta el silencio final si puede medirlo. Si el servidor no ofrece lectura por tramos o el archivo no se puede analizar a tiempo, se utiliza la duración del reproductor. El ajuste para hablar sobre la intro del siguiente tema sigue siendo independiente.

## Diseños y controles

Abre **Ajustes → Personalizar**. Al elegir uno de los diez diseños cambia también la navegación, la biblioteca, el minirreproductor, la cola, las letras, Mi DJ y los ajustes. Puedes hacerlo mientras escuchas música.

- **Original** deja ver en diagonal la carátula anterior y la siguiente. Tanto en Original como en Pulso, el fondo toma los colores de la pista que suena. Puedes cambiar la forma de la portada.
- **Surco** permite frenar el plato y girar el vinilo con la mano. Los álbumes se presentan como una colección de discos.
- **Pulso** muestra los BPM o el número de pista sobre un cartel con la regla de tiempo.
- **Prisma** llena el reproductor con la imagen, anticipa el próximo título si hay espacio y presenta la biblioteca como un mosaico.
- **Cinta** muestra el tiempo transcurrido en el visor y mueve las bobinas al ritmo de la reproducción.
- **Cyberpunk** convierte el álbum en un cartel con trama de imprenta, número de pista y lomo bermellón.
- **Brisa** integra el álbum pintado en una panorámica de cielo y nubes.
- **8 bits** lleva la portada a una pantalla LCD de seis tonos y añade mandos en relieve.
- **Linde** enmarca la portada en un medallón. Una pequeña luna marca el progreso en la orla.
- **Winamp** recupera los paneles del reproductor clásico. Incluye un analizador de espectro con la señal de salida, un ecualizador de diez bandas y una lista de reproducción. En **Sonido y reproducción** puedes ajustar los niveles de las bandas, el balance y el preamplificador. El perfil se guarda por separado y al cambiar de diseño vuelves a la curva de cinco bandas. El ecualizador actúa sobre la música y conserva el volumen de la voz del DJ.

Los tratamientos de portada de Cyberpunk, Brisa, 8 bits y Linde se aplican en el dispositivo y funcionan sin conexión con las portadas guardadas. Si falta una imagen, se dibuja un paisaje a partir del identificador de la pista. Los archivos de música y las carátulas originales se conservan.

Puedes volver a Original, elegir un acento y usar el modo claro, oscuro o del sistema. Los diseños respetan la preferencia de movimiento reducido cuando está disponible.

### Títulos y mezclas

Cuando un título queda cortado, Ondia lo desplaza para que puedas leer ambos extremos. Los que caben se quedan quietos. Con movimiento reducido puedes desplazar los títulos largos manualmente.

Cada diseño tiene una transición propia. Original desplaza la canción hacia la izquierda y la desenfoca mientras entra la nueva desde la derecha. Surco gira la etiqueta del disco. Pulso hace un corte diagonal. Prisma funde las dos imágenes con un ligero acercamiento. Cinta conserva el rodillo. Cyberpunk recorta el cartel en diagonal. Brisa mueve las nubes sobre la imagen. En 8 bits cambia la pantalla por bandas y en Linde la portada aparece con un eclipse.

Con **Mezcla al ritmo** activa, las dos portadas y los títulos siguen el progreso del cruce de audio. Si pausas la mezcla, la transición se detiene. Si avanzas con los botones o el DJ se reserva la entrada, la app hace un cambio breve al entrar el nuevo tema. Las animaciones respetan la preferencia de movimiento reducido.

### Tocar el disco en Surco

El vinilo asoma por la izquierda. La portada queda en la etiqueta circular y el brazo sigue el avance de la canción.

1. Reproduce una canción y mantén el botón del ratón sobre el vinilo para frenarlo.
2. Arrastra el borde en sentido horario o antihorario. La marca del disco sigue tu mano. Cambia de sentido para hacer scratch.
3. Suelta en la posición que quieras. Si impulsas el borde hacia delante, el tema acelera y vuelve gradualmente a su velocidad.
4. En **Ajustes → Personalizar → Giro del plato** elige 33⅓ o 45 rpm. Cada vuelta recorre 1,8 o 1,33 segundos de audio respectivamente. Esta selección ajusta la sensibilidad y conserva la velocidad normal de escucha.

Puedes recorrer hasta ocho segundos a cada lado del punto donde has tocado el disco. El gesto se reserva para una sola canción en reproducción, fuera de las mezclas y las locuciones. El plato utiliza una memoria circular estéreo. Solo puedes escuchar hacia atrás la parte que ya ha sonado en Surco desde el último cambio de pista, de diseño o de posición. El impulso puede alcanzar 2,2 veces el tempo original.

## Aleatorio DJ

El botón de aleatorio del reproductor o de una lista activa una sesión musical. En **Ajustes → Mezcla al ritmo → Aleatorio DJ** puedes recuperar el aleatorio convencional. El orden por ambientes funciona con o sin voz, independientemente de la sincronización de BPM.

Con suficientes canciones, cada ciclo tiene apertura, subida, cima, respiro y cierre. En una cola corta solo verás los tramos que quepan. El gráfico de la cola representa la energía buscada, no el nivel de volumen. Pulsa un tramo para ir a su primera canción.

Ondia usa el estilo, la energía y los tempos conocidos, e intenta espaciar a los artistas. Los resultados dependen de las etiquetas y de la variedad de la biblioteca. El orden de las siguientes canciones se recalcula al saltar a otro tramo o editar la cola. Las canciones colocadas a mano tienen prioridad. Puedes modificar la lista activa sin detener la canción actual. La preparación del DJ, el audio y la caché siguen la cola nueva.

## Conexión y precarga

En **Ajustes → Conexión** elige 3 o 4 canciones o desactiva la precarga. El valor inicial es 4. Cuando arranca la reproducción, Ondia guarda temporalmente las pistas de servidor que hay en esas posiciones de la cola. Una canción local ya está disponible. El contador solo incluye pistas remotas y cuenta las que se han descargado enteras.

El límite es de 96 MiB por canción. Una pista más grande o que no se haya podido guardar seguirá necesitando conexión. La precarga utiliza datos y espacio temporal. La canción en reproducción y la preparación inmediata de la mezcla pueden usar la red incluso si desactivas la precarga.

## Mezcla al ritmo

Actívala en **Ajustes → Mezcla al ritmo**. En una instalación nueva está desactivada. Si ya la usabas, Ondia conserva tu preferencia. Una vez activada, Ondia mide los pulsos del final de la canción y del principio de la siguiente. Si encajan, hace coincidir un pulso de las dos, ajusta la velocidad de la entrante sin cambiar el tono y la devuelve suavemente a tu velocidad de escucha. Tu biblioteca y los archivos originales se mantienen intactos.

- **Duración**. Elige un cruce de hasta 4, 8, 12 o 16 segundos. La duración real depende de los pulsos, de la longitud de los temas y del tiempo que quede.
- **Margen**. Limita la variación de velocidad al 4, 8 o 12 %. Empieza con 8 segundos y 8 %. Si no se distingue el pulso, escucharás un fundido suave entre ambas. Con un ritmo libre o cambiante la estimación puede equivocarse.
- **Mezclar BPM muy distintos** viene activado dentro de la mezcla. Busca pulsos coincidentes a medio tiempo, doble tiempo u otras proporciones, como tres golpes por cada dos. Cuando no encajan en el margen, hace un relevo breve sobre el pulso. Si desactivas esta opción, los saltos grandes sin relación simple utilizan un fundido normal.
- **Intervenciones**. La mezcla de dos canciones deja paso al DJ cuando tiene una intervención prevista. El ajuste para hablar sobre la intro se mantiene separado. Un salto manual, una búsqueda o una falta de precarga pueden producir un cambio normal.
- **Streaming**. El detector trabaja en el propio dispositivo. En el servidor puede leer fragmentos para medir los pulsos, lo que supone tráfico adicional. La sincronización depende de que el formato permita analizar esos fragmentos y el servidor admita las lecturas parciales.

Si tienes a mano las muestras de Ondia, silencia al DJ un momento, desactiva el orden aleatorio y elige **8 segundos y 12 %**. Escucha el final de «Kilómetro azul» seguido de «Sal en el aire». La canción que entra baja de 122 a 108 BPM durante la mezcla y después recupera su velocidad. Para probar un salto mucho mayor, coloca «La luz del patio» justo antes de «Sal en el aire», activa **Mezclar BPM muy distintos** y selecciona el margen del 8 %. La canción de 122 BPM entra cerca de 126 para encajar tres pulsos en dos de la canción de 84 BPM. Después vuelve a su velocidad original.

## Personalidad del DJ

En **Mi DJ → Personalidad** elige el **Tono de partida**. En **Cómo quieres que te hable** puedes escribir hasta 1200 caracteres, en varias líneas, o partir de **Usar ejemplo**.

> Háblame como ese amigo que te graba una cinta para el viaje. Ve al grano, sin bromas. Si conoces una anécdota del grupo, cuéntamela.

Pulsa **Guardar** o **⇧ ⌘ Intro**. Ondia prepara de nuevo las próximas intervenciones y conserva la canción que está sonando. Usa **Habla ahora** para escuchar un guion, o **Probar voz** para oír una muestra sin pasar por el guionista. **Deshacer** descarta un borrador y **Borrar** recupera los ajustes de partida. La personalidad se guarda en este Mac, por separado del móvil.

El DJ local usa las pistas que aparecen bajo el campo para elegir entre sus guiones. Reconoce expresiones como «cercano», «tranquilo», «humor seco», «anécdotas», «al grano» y «sin bromas». No interpreta cualquier instrucción libre. La duración breve y el tiempo disponible para hablar siguen teniendo prioridad.

Para descartar una coletilla concreta, escribe por ejemplo **Evita «menudo temazo» y «sube el volumen»**. Verás cuántas expresiones ha detectado el DJ. Ondia revisa el guion, las frases recientes y las locuciones que se preparan a la vez. Compara el principio, el final y fragmentos del texto, dejando al margen los nombres de canciones, discos y artistas. Si un guion externo repite una frase o incumple una exclusión, puede usar el guion local con la misma voz. Con un servidor que entregue texto y audio juntos puede ser necesario usar la voz del Mac. Si la locución preparada ya no encaja al llegar su turno, continúa la música.

Con **ChatGPT**, **OpenAI**, **Grok**, **Gemini** o un **Servidor de Ondia** actualizado, el guionista recibe el texto de la personalidad para interpretar tus matices. Evita escribir datos personales o claves. La app omite el campo en las búsquedas de historias con fuentes y en las pruebas de voz. Cuando usas un servicio solo para la voz, recibe el guion final sin el campo de personalidad.

## Guion y voz por separado

1. En **Ajustes → Claves de API** guarda tu clave de ElevenLabs. Para escribir en línea, conecta también tu guionista en **Mi DJ → Cuentas y uso**. Cada servicio conserva la suya y puedes borrarlas por separado.
2. En **Mi DJ → Personalidad → Guion del DJ → Quién escribe** elige **DJ local** o tu servicio de guion. Con OpenAI puedes activar las historias con fuentes. Si el guionista externo falla, Ondia avisa y utiliza el texto local.
3. En **Mi DJ → Voz → Motor de voz** elige **ElevenLabs · Directo**. Busca tu voz en **Voces de mi cuenta** o abre **Usar un ID de voz**. Para consultar el catálogo necesitas acceso de lectura a las voces. Para sintetizar necesitas acceso a texto a voz y a la voz elegida. Cambiar la clave de ElevenLabs requiere volver a elegir una voz.
4. Escoge **Multilingual v2**, **Eleven v3**, **Eleven v4** o **Flash v2.5**, según la disponibilidad en tu cuenta. Escribe una frase y pulsa **Probar voz**. Para escuchar una presentación de la canción, pulsa **Habla ahora**.
5. Puedes cambiar de guionista y mantener la voz o combinar el guionista con otro motor. El **Servidor de Ondia** gestiona ambas tareas conjuntamente. **ElevenLabs · Magnific** sigue utilizando su propio catálogo y su propia clave.

La [consulta del catálogo](https://elevenlabs.io/docs/api-reference/voices/search) permite elegir una voz sin generar una muestra. Para la [síntesis](https://elevenlabs.io/docs/api-reference/text-to-speech/convert), ElevenLabs recibe el texto final, el identificador de la voz y el modelo. Las pruebas consumen créditos de voz y omiten al guionista. Las intervenciones preparadas en segundo plano pueden consumir saldo en ambos proveedores aunque saltes la canción.

## Conectar un servidor Subsonic

Abre **Fuentes → Conectar Subsonic** en el Mac. Escribe la URL de tu servidor. Si utilizas Music en Nextcloud, la dirección puede tener la forma `https://music.example.org/index.php/apps/music/subsonic`. Sustituye el dominio y la ruta por los de tu instalación.

Puedes dejar el puerto en blanco para usar el de la URL o el predeterminado del protocolo (443 para HTTPS). Si indicas otro puerto en su campo, tendrá prioridad.

Para obtener una clave de Music, abre la aplicación Music de tu servidor e inicia sesión. En sus ajustes, busca **Ampache o Subsonic** y genera una contraseña para la API llamada, por ejemplo, «Ondia Mac». Copia la clave cuando aparezca.

Con **Clave API de Music**, pega la clave generada y pulsa **Conectar**. La contraseña habitual de Nextcloud no sirve para este método. También puedes elegir acceso con usuario y clave de Music o Subsonic estándar. La aplicación conserva una conexión Subsonic y otra con el servidor propio de Ondia. Las conexiones se guardan tras leer correctamente el catálogo. Para el servidor propio, indica su dirección y el código de enlace.

Pulsa **Actualizar** en la fuente después de añadir canciones. Las pistas remotas necesitan conexión al reproducirse. Si el servidor devuelve un archivo completo, avanzar dentro de una pista larga puede tardar. Para archivos locales se consultan los originales. Si cambias la ubicación de una carpeta, vuelve a añadirla. Los formatos admitidos dependen del códec y de los conversores del Mac. Los temas protegidos por servicios de suscripción no funcionan como archivos locales.

## Estrenar el Estudio de voces

Abre **Mi DJ → Voz → Motor de voz → Estudio de voces**. Tus voces anteriores siguen disponibles. La actualización por sí sola no inicia descargas grandes ni cambia tu elección.

### VoxCPM2 en el Mac

1. En **Origen**, selecciona **VoxCPM2 en este Mac**. Puedes escuchar la referencia de Luna antes de instalar nada.
2. Pulsa **Instalar en este Mac**. Necesitas Apple Silicon y macOS 14 o posterior. Se recomiendan al menos 16 GB de memoria y 9 GB de disco libres para la instalación. El modelo ocupa 4,96 GB. Los demás componentes también requieren conexión durante la primera instalación. Ondia instala su propio Python 3.11 sin solicitar permisos de administrador. Deja la app abierta. Si detienes el proceso, puedes retomarlo. Se comprueba cada archivo del modelo antes de activarlo.
3. Selecciona **Luna**, **Bruno**, **Vera** o **Leo**, escribe una frase en **Texto de prueba** y pulsa **Probar voz**. La predeterminada es Luna. Al probar los demás perfiles por primera vez, el motor genera y guarda una referencia para mantener su timbre. El primer arranque es más lento. Ondia descarga de la memoria el motor tras ocho minutos de inactividad. Cuando lo vuelvas a usar, se cargará desde el disco.
4. Ajusta acento, interpretación y velocidad. La dirección del DJ adapta la lectura al tipo de intervención, por ejemplo una broma o la entrada de una tanda. La aplicación intenta preparar el audio mientras suena la canción anterior. Si no llega a tiempo, continúa la música. La síntesis se hace en el Mac. Para que el guion también se prepare localmente, deselige **OpenAI** en **Guion del DJ**.

**Probar voz** y **Habla ahora** tienen prioridad sobre la preparación automática de canciones. Al pedir una prueba, Ondia interrumpe la locución en segundo plano y la vuelve a preparar más tarde si aún corresponde a la cola. Junto al botón puedes ver el tiempo transcurrido y la fase del motor. **Cancelar prueba** mantiene el perfil que has elegido. También puedes cancelar la creación de una voz y volver a intentarlo con el mismo fragmento.

Si el motor deja de responder, Ondia detiene el proceso. Pulsa **Probar voz** para arrancarlo de nuevo. Si se indica falta de memoria, cierra aplicaciones que estén consumiendo mucha memoria en el Mac y vuelve a intentarlo. **Gestionar el modelo y mis perfiles → Liberar memoria** permite reiniciar el motor manualmente. Si compartes las voces con Android, tendrás que activar de nuevo la conexión con el móvil.

**Crear una voz propia** permite elegir timbre, edad aparente y matices, o importar una grabación propia o autorizada de hasta **2 minutos**. Usa una sola voz sin música de fondo. Ondia analiza la grabación en el Mac, busca un pasaje claro y lo ajusta automáticamente si hace falta. Puedes escuchar qué parte se usará y ver dónde se encuentra. Si hay varias, pulsa **Otro fragmento** para comparar. El archivo original permanece intacto. El acento es orientativo. Una referencia de España suele ser más útil que una descripción si buscas una variedad concreta. Pulsa **Generar prueba**, escucha el resultado y elige **Guardar y elegir**. Solo se conserva la referencia del perfil que guardes. Las voces son sintéticas y pueden cambiar de una toma a otra.

En **Gestionar el modelo y mis perfiles** puedes exportar la referencia de un perfil en WAV, eliminar perfiles o retirar el motor. Al quitar el modelo se conservan los perfiles. La referencia que apruebes se guarda en la carpeta privada de datos de la app. El llavero protege las claves de acceso. El archivo WAV que exportes contiene la voz y debes tratarlo como un archivo personal.

### Escuchar tus voces en Android

Conecta los dos dispositivos a la misma red privada de confianza o a una VPN que permita llegar al Mac. En **Compartir con Android**, elige una dirección privada de este Mac, pulsa **Compartir en esta red** y a continuación **Ver clave**. En Ondia para Android 1.10, abre **Ajustes → Estudio de voces → Conectar y usar** e introduce la dirección completa y la clave. Para esta conexión deja vacío el PIN de VoiceStudio. Elige una de las voces del Mac desde el móvil.

Mantén el Mac despierto y Ondia abierta. La aplicación comparte el catálogo y la síntesis en el puerto 3976 de la dirección elegida. El móvil envía el texto de cada intervención y recibe el audio. La clave da acceso a todos los perfiles compartidos, incluidas las voces que hayas creado. La conexión HTTP local carece de cifrado. No abras ese puerto a Internet. **Dejar de compartir**, **Liberar memoria** o cerrar la app con ⌘ Q invalida la clave. Vuelve a enlazar el móvil si reinicias la sesión.

También puedes exportar la referencia de una voz en WAV y transferirla al móvil por tu cuenta. En Android 1.10, OmniVoice necesita al menos 3 segundos. Si la referencia es larga, Ondia la recorta. Transcribe únicamente el fragmento que oigas en el móvil. La interpretación variará entre los dos motores.

### Si ya tienes VoiceStudio

Elige **Origen → VoiceStudio u otro servidor**. La dirección habitual de VoiceStudio en el mismo Mac es `http://127.0.0.1:3900`. Guarda la conexión, elige el motor activo o uno instalado en el servidor y selecciona un perfil. También puedes introducir su nombre o identificador. Usa HTTPS al salir de tu red privada. Las credenciales y los perfiles se gestionan por separado de tu servidor de música. El servidor de voz recibe el guion, que puede contener datos personales si incluyes dedicatorias. El teléfono que sirve la API móvil de VoiceStudio debe mantener abierta su pantalla de servidor.

Ondia incluye un cliente compatible con la API de VoiceStudio. El modo integrado usa [VoxCPM2](https://huggingface.co/openbmb/VoxCPM2) de OpenBMB, con licencia Apache 2.0. Puedes consultar los componentes y las versiones en [las notas del motor](studio/README.md).


## Mezcla de radio y volumen

- En **Mi DJ → Intervenciones → Voz sobre la música** puedes regular el volumen del DJ de −12 a +12 dB respecto a la voz original. Empieza en +6 dB. Prueba primero una voz con volumen general moderado. Puedes modificar su ganancia mientras está sonando.
- **Hablar sobre la intro** se aplica a presentaciones automáticas que estén preparadas al cambiar de tema. Se tiene en cuenta lo que dura realmente la locución. El DJ deja un margen previsto de 1,5 segundos antes de la voz del cantante y necesita al menos dos segundos aprovechables. Si la entrada es larga, empieza sobre su propio fondo y solo el final se mezcla con la canción. Durante esa mezcla la música baja 14 dB y recupera su nivel suavemente. Las pruebas manuales y **Habla ahora** conservan la pausa de la pista.
- El [detector de voz local](ui/VOCAL.md) estima la entrada del cantante en los primeros 30 segundos. Si hay una letra con tiempos, se aprovecha también su primera marca útil, incluido el desfase que hayas corregido. Se elige el momento más temprano de los disponibles. La cifra que ves en Mi DJ es una estimación. Una letra incorrecta, una guitarra o una voz enterrada en la mezcla pueden engañar al sistema. Si quieres que el DJ siempre termine antes de lanzar el tema, desactiva la opción.
- Sin una estimación o con una intro demasiado corta, la locución queda entre canciones. Si el DJ todavía no tiene lista la voz, empieza la música. En streaming se usan las marcas de la letra cuando las hay. El análisis acústico se reserva para los archivos locales.
- En **Ajustes → Sonido y reproducción → Nivelar volumen** se activa la corrección por canción. Está activada inicialmente. En lugar de modificar la grabación, Ondia guarda un ajuste y lo aplica al reproducir. El objetivo es una media RMS aproximada de −18 dBFS en las partes activas, con ajustes de −12 a +9 dB y un límite adicional según los picos medidos. No es una medición de sonoridad integrada de toda la obra. Los cambios de dinámica dentro de cada tema se conservan.
- **Ajustes → Análisis musical** muestra el avance y permite volver a calcular las medidas. El análisis toma fragmentos del principio y, si el tema es suficientemente largo, de dos puntos del interior. Se da prioridad a lo que estás escuchando y a las siguientes pistas. La primera pasada por una colección grande puede llevar tiempo. Las pistas aún sin medir o con un formato que no se pueda decodificar conservan el nivel original. Las canciones no se envían a ningún servicio para calcular el nivel o detectar la entrada del cantante. Para evitar el análisis automático, desactiva el análisis del ritmo, el nivelador y la mezcla sobre intros.

## Programar una sesión

- Abre la biblioteca, una lista o las favoritas y pulsa **Tandas del DJ** al pie de la cola. Puedes filtrar primero con el buscador. Elige estilo, energía o ambos, el tamaño aproximado de cada tanda y el grupo inicial. La opción **Sorpréndeme** deja la elección al DJ.
- El DJ intenta alternar intérpretes. Usa las etiquetas de la biblioteca y estima la energía y el pulso a partir de un fragmento local. En **Ajustes → Análisis musical** puedes pausar o repetir el análisis. En **⋯ → Corregir estilo** puedes asignar un género a esa canción o a todas las de ese artista sin modificar los originales.
- En **Mi DJ → Intervenciones → Salir de las tandas** recuperas la frecuencia habitual y mantienes el orden actual. Fuera de las tandas puedes dejar que decida el DJ, escoger un intervalo fijo de 1 a 12 canciones o sortearlo entre dos límites.
- Personaliza la duración, la personalidad y la proporción de historias, humor y detalles musicales. Puedes nombrar tu emisora, indicar cómo quieres que se dirija a ti, escribir una dedicatoria y elegir el fondo instrumental. Las historias documentadas muestran un enlace cuando está disponible.
- El reproductor prepara la siguiente pista y hasta dos locuciones. La primera presentación de una tanda puede esperar hasta 2,5 segundos. Las entradas automáticas pueden mezclarse con la intro si están listas a tiempo. Al saltar de pista, Ondia descarta la locución que haya perdido su contexto. Si interrumpes al DJ, procura acortar la siguiente intervención.
- Pulsa **Habla ahora** para pedir una entrada. La canción suena mientras se prepara la voz y se pausa durante la intervención. Pulsa el botón de parada en la franja del DJ para saltarla.

## Elegir una voz

En **Mi DJ → Voz** puedes seleccionar las voces de macOS o configurar un proveedor. En **Ajustes → Voces sin conexión** también puedes escuchar muestras, descargar un modelo, importar su archivo original o eliminarlo.

| Motor | Qué necesitas |
| --- | --- |
| Estudio de voces | VoxCPM2 descargable en el Mac o conexión con un servidor de voz compatible. |
| Voces del Mac | Una voz instalada. El modo automático da prioridad al español de España. |
| Piper | Dos voces de España. Descarga de 23,5 MB y unos 70 MB libres durante la instalación. |
| Kokoro 82M | Álex, Dora y Santa. Descarga de 350 MB y unos 800 MB libres durante la instalación. |
| OpenAI Realtime | Clave de API. Permite indicar voz, modelo, acento, velocidad y expresividad. El resultado depende del modelo. |
| ElevenLabs directo | Clave de ElevenLabs y una voz de tu cuenta o un ID de voz accesible. |
| ElevenLabs mediante Magnific | Clave de Magnific y una voz disponible en tu cuenta. Se admite un identificador de voz personalizado. |
| Servidor de Ondia | Conexión con un servidor de Ondia que tenga habilitada la generación de voz. |

Los [modelos locales](model-runtime/README.md) se comprueban antes de instalarlos. Para una sesión completamente local usa música del Mac, una voz instalada, guiones locales y desactiva la descarga de letras. El repertorio del DJ local es limitado. Para ampliar las historias, elige **OpenAI** en **Guion del DJ** y, si te interesa, **Historias con fuentes**. Revisa las referencias si vas a utilizar una anécdota fuera del programa.

## Letras y privacidad

Haz clic en la portada o abre **Letra**. Las marcas de tiempo permiten seguir el verso y, cuando el archivo lo indica, cada palabra. Ajusta el desfase por canción, abre tu archivo LRC o TXT o pulsa **Sincronizar** para marcar los versos mientras escuchas. Si tienes una letra junto a un archivo local, usa el mismo nombre base, por ejemplo `Canción.flac` y `Canción.lrc`.

De forma predeterminada se buscan letras en segundo plano mientras Ondia está abierta. Se conservan en el Mac. En **Ajustes** puedes seleccionar **Siempre**, **Solo wifi** o **Nunca**. Se da prioridad a las letras disponibles junto a la pista o en el servidor. Para las búsquedas externas, [LRCLIB](https://lrclib.net/), [Unison](https://unison.betterlyrics.org/) y [lyrics.ovh](https://lyrics.ovh/) reciben título e intérprete. La identificación de la versión también puede incluir álbum y duración. La disponibilidad de letras y tiempos depende de cada catálogo. Las aportaciones de Unison conservan el crédito y su enlace.

Las credenciales se cifran mediante el llavero del Mac. El catálogo, los ajustes y las letras se guardan en la carpeta de datos de la app, fuera de Ondia.app. La aplicación se entrega sin credenciales. Cerrar sesión en un servidor desde Ondia borra la conexión local. Si quieres revocar una clave, hazlo en su proveedor.

Al activar guiones en la nube se envían los metadatos de las canciones y las preferencias de la emisora necesarias para la intervención. Los proveedores de voz en la nube reciben el guion, que puede contener nombres y dedicatorias. La música original permanece en su fuente. Las pruebas, los guiones, las búsquedas y el audio preparado por adelantado pueden consumir saldo, incluso al saltar de pista. Consulta el consumo en cada proveedor.

## Manejar el reproductor

Pulsa el icono de la onda en la barra de menús para abrir el minirreproductor. Puedes marcar favoritas, avanzar, retroceder, pausar, mezclar o arrastrar la posición. La portada vuelve a la ventana principal. Al cerrar la ventana en macOS, la reproducción puede continuar. Para salir, pulsa **⌘ Q**.

| Acción | Atajo |
| --- | --- |
| Reproducir o pausar | Espacio o ⌘ Intro |
| Anterior y siguiente | ⌘ ← y ⌘ → |
| Retroceder o avanzar dentro del tema | ← y → |
| Mover la canción enfocada en la cola | ⌥ ↑ y ⌥ ↓ |
| Añadir canciones o carpeta | ⌘ O y ⇧ ⌘ O |
| Buscar | ⌘ F |
| Radio, Biblioteca y Mi DJ | ⌘ 1, ⌘ 2 y ⌘ 3 |
| Abrir el minirreproductor | ⇧ ⌘ M |
| Escuchar al DJ | ⇧ ⌘ D |
| Marcar o quitar favorita | ⌘ L |
| Abrir ajustes | ⌘ , |

En Winamp, las teclas **Z**, **X**, **C**, **V** y **B** corresponden a anterior, reproducir, pausa, detener y siguiente. **J** localiza el tema actual en la lista. Pulsa en el reloj para alternar entre el tiempo transcurrido y el restante. El botón **EQ** muestra el ecualizador y **PL** muestra la lista.

En las demás apariencias, el doble clic en cada mitad de la portada retrocede o avanza. En **Ajustes** puedes elegir el salto, la velocidad, el fundido de entrada, el ecualizador, la apariencia de la carátula, el tema y el color. Si el selector de salida muestra solo el sistema, elige el dispositivo desde el Centro de control de macOS.

## Desarrollo y verificación

El proyecto incluye el código, las pruebas, el icono y las voces de muestra. Prepara las bibliotecas nativas para Apple Silicon con `python3 model-runtime/fetch.py` desde la carpeta Mac. Se incluyen las licencias en `ui` y `model-runtime`. Para reconstruir el ZIP de la aplicación sigue [las instrucciones de empaquetado](build/LEEME.md).

Con Node.js 24 y npm, ejecuta desde la carpeta que contiene `package.json`.

```sh
npm ci --omit=dev
npm test
npx --yes electron@45.7.0 .
```

El proyecto se probó en Linux con Electron y con servicios simulados. Las pruebas cubren la reproducción y las transiciones, el programa del DJ, los modelos, los proveedores de voz, las letras y las fuentes de música. El paquete arm64 se comprobó tras descomprimirlo. Quedan por validar la ejecución en un Mac físico, el llavero, las voces del sistema, los controles de macOS, el acceso a tu cuenta privada y las operaciones facturadas con tus proveedores.

La [guía de diseño](build/DESIGN.md) indica cómo mantener los controles y la identidad de cada variante.


## Enviar audio desde el Mac

Pulsa el icono de la pantalla con ondas, elige un modo y selecciona un receptor Google Cast de la misma red wifi. La elección se guarda para la siguiente sesión. Para cambiar el modo, pulsa **Dejar de enviar** y vuelve a conectar.

- **Emitir como radio** es el modo inicial. El Mac envía la sesión en MP3 estéreo con mezclas, voces, fondos y efectos. Puede haber unos segundos de retardo.
- **DJ por pistas** envía cada intervención como una pista independiente antes de la canción. Durante la voz, la barra de tiempo controla la locución y **Siguiente** da paso a la canción presentada. Puedes pausar y desplazarte directamente en el receptor. **Habla ahora** mantiene la música hasta que la voz está lista y después retoma la canción donde se quedó. Si adelantas y una voz aún se está preparando, Ondia da prioridad a la canción. No hay solapes, fondos, cambios de tempo ni ecualización local. El receptor debe admitir el formato de cada archivo.

La primera vez, permite que Ondia acceda a la red local si macOS lo solicita. Mantén Ondia abierta. Utiliza una red de confianza y un receptor que reconozcas. Se requiere conectividad IPv4 entre ambos dispositivos. Si se pierde la red en **DJ por pistas**, el Mac conserva el punto de escucha y queda en pausa.

La integración usa castv2-client y multicast-dns. El codificador [@breezystack/lamejs 1.2.7](https://github.com/shijinyu/lamejs) de Alex Zhukov y colaboradores se distribuye sin cambios con su licencia LGPL-3.0. Está basado en [LAME](https://lame.sourceforge.net/). La licencia y el paquete se encuentran en Contents/Resources/app/node_modules/@breezystack/lamejs.
