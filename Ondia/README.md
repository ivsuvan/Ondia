# Ondia 2.4.11

Una emisora privada con la música del móvil, la de tu servidor y un DJ en español. Esta versión se ha preparado para Android 8 o posterior. Conviene tener Android System WebView actualizado.

La 2.4.11 recupera las carátulas inclinadas de Original. El fondo recoge el color de la portada que suena en Original y Pulso. El cambio respeta la reducción de movimiento, la reducción de transparencias y el contraste alto cuando WebView comunica esas preferencias.

La 2.4.10 renueva el reproductor de las once ediciones. En Original, toca **Después** para ver la cola. En **Ajustes**, toca una categoría para abrirla o cerrarla. Si buscas una opción, verás el número de resultados junto a cada categoría. Consulta los [cambios de cada edición](../docs/interfaz.md).

La 2.4.9 corrige el hueco que dejaba **Mi DJ** sobre el menú inferior. En Prisma, **Después** solo ocupa espacio si hay otra canción programada. La actualización también permite que la aplicación cargue el diseño descentrado de Surco y el movimiento de la cola.

Al abrir una letra y pulsar **Traducir**, Ondia mantiene cada verso original y muestra la traducción debajo, entre paréntesis y en un tamaño menor. El resaltado por palabras sigue el texto original. La traducción utiliza el idioma configurado para la aplicación o, si no has elegido uno, el del dispositivo. Puedes ocultarla y volver a verla mientras mantengas la letra abierta.

El diseño **Original** muestra a la izquierda la carátula de la pista anterior y a la derecha la de la siguiente. Las dos siguen el orden de la cola aunque actives el modo aleatorio o muevas una canción.

Para pedir una intervención durante la reproducción, abre **Mi DJ** y pulsa **Habla ahora**. La franja del reproductor aparece mientras se prepara tu petición o suena la voz. Puedes interrumpirla y tocar el texto para leer el guion. Al terminar, la música recupera ese espacio. Las sesiones sin conexión mantienen el indicador del viaje y Winamp conserva su botón de DJ.

## Mover canciones en la cola

Arrastra la portada o pulsa **Subir** o **Bajar** junto a la canción. Con las flechas, la fila se desplaza cuando el reproductor confirma el orden. Puedes volver a pulsar la misma flecha sin buscar la canción. Al llegar al extremo, el foco pasa al título. TalkBack anuncia el nombre y la posición final, incluso si hay dos copias de una pista.

El arrastre responde directamente al dedo. Si activas la reducción de movimiento, las flechas cambian el orden de inmediato. En una sesión preparada para escuchar sin conexión se conserva el orden de las canciones y sus locuciones.

## Cuentas, voces y variedad en la versión 2.4.7

Abre **Mi DJ → Cuentas y consumo** para vincular un proveedor, consultar su uso hoy y comprobar el acceso a su catálogo. Después, elige **Mi DJ → Guion** y **Mi DJ → Voz** por separado. Por ejemplo, puedes encargar el guion a ChatGPT y dejar la locución en Android, o elegir una voz concreta de Gemini o Grok. **Según la voz** mantiene las opciones de guion de versiones anteriores. El servidor Ondia clásico sigue gestionando ambas tareas.

| Proveedor | Acceso | Guion | Voz |
| --- | --- | --- | --- |
| ChatGPT | [Continuar con ChatGPT](https://developers.openai.com/siwc/token-sharing-open-source/sign-in) y autorizar el uso del plan | Sí, si el plan y el espacio de trabajo lo permiten | Elige otra voz |
| Gemini | [Clave de AI Studio](https://aistudio.google.com/apikey) o proyecto de Google Cloud compatible | Gemini 3.8 Flash | [Flash TTS](https://ai.google.dev/gemini-api/docs/speech-generation), 30 voces |
| Grok | [Clave de la consola de xAI](https://console.x.ai/) | Grok 4.7 | [Grok Voice](https://docs.grok.com/developers/model-capabilities/audio/text-to-speech), 28 voces |
| OpenAI API | [Clave de plataforma](https://platform.openai.com/api-keys) | Sí, con búsqueda opcional | Realtime, diez voces |

El acceso a ChatGPT se abre en el navegador del sistema y vuelve a un puerto local temporal en el móvil. Regresa a Ondia para consultar el resultado. Una cuenta vinculada puede no haber autorizado el consumo del plan. Puedes volver a autorizarla o desvincularla desde su ficha. Ondia elige el primer modelo visible del catálogo devuelto para esa cuenta. Las suscripciones personales de Gemini y Grok no se aplican a sus API. Las pruebas de voz y las intervenciones preparadas pueden consumir saldo, incluso al saltar de canción.

### Autorizar Google con un proyecto propio

Si ya usas AI Studio puedes guardar una clave en la ficha de Gemini sin registrar una aplicación. Para usar **Continuar con Google**, el dispositivo debe ofrecer cuentas de Google mediante Android. En [Google Cloud](https://console.cloud.google.com/apis/credentials), habilita la API de Gemini, configura la pantalla de consentimiento y registra un cliente OAuth Android para el paquete `es.ivsu.ondia` y la huella SHA‑1 del certificado que firma el APK instalado. El proyecto debe autorizar al usuario y el alcance `https://www.googleapis.com/auth/cloud-platform`. Puedes consultar la huella con `apksigner verify --print-certs Ondia.apk`.

En la ficha de Gemini introduce el ID del proyecto y selecciona la cuenta en el diálogo de Android. Ondia comprueba el catálogo con el encabezado `x-goog-user-project`. El autenticador de Android gestiona el token y la aplicación guarda cifrados el nombre de la cuenta y el ID del proyecto. La cuenta autorizada tiene prioridad sobre una clave de Gemini guardada. Para salir, pulsa **Desvincular de Ondia**. Puedes revisar los permisos en tu [cuenta de Google](https://myaccount.google.com/connections).

### Consumo y variedad

**Comprobar acceso** consulta el catálogo. La disponibilidad de cada modelo y los permisos para generar texto o audio pueden ser diferentes. El contador diario es local y cuenta intentos de guion, voz y consultas de texto, incluidas las traducciones y propuestas de viaje. Un turno con guion y voz del mismo proveedor puede contar dos veces. Las consultas de catálogo quedan fuera del contador.

Puedes fijar un máximo diario por proveedor. El valor cero lo desactiva. Los contadores se reinician a medianoche en el móvil. Si la respuesta incluye cuota restante, Ondia muestra el último valor comunicado. Ante un límite, respeta la espera indicada. Si se desconoce cuándo se restablece, consulta la cuota oficial y usa **Comprobar acceso** para volver a intentarlo. Para ChatGPT consulta [Uso](https://chatgpt.com/settings/usage).

En **Mi DJ → Guion → Variedad de guiones** puedes elegir entre cuatro modos.

- **Automática** usa Ahorro cuando quedan dos solicitudes o menos o hasta el 20 % del margen. Por encima del 60 % aplica Máxima variedad. En la franja intermedia o sin información suficiente usa Equilibrada.
- **Ahorro** permite recuperar una presentación anterior cuando coinciden las canciones y el contexto, evitando la última intervención.
- **Equilibrada** exige diez intervenciones distintas de ese guion antes de recuperarlo.
- **Máxima variedad** omite la caché y amplía la comparación con guiones recientes. Los límites de consumo siguen vigentes.

La caché de guiones externos conserva hasta 64 entradas solo en memoria. Excluye las pruebas, las tandas, las despedidas y las historias con datos o búsquedas. Al recuperar un guion se prepara la voz por separado. El guionista local adapta su memoria al modo elegido. Las sesiones descargadas conservan el sonido ya grabado.

La copia cifrada recoge los ajustes del DJ y las claves de API, incluida la de Grok. Las sesiones OAuth, las cuentas de Google, el historial de consumo diario y los guiones en memoria se quedan en el dispositivo.

## El dial de la versión 2.4.6

En **En el aire**, toca el reloj para alternar entre el tiempo transcurrido y el que queda. Arrastra la aguja para buscar un pasaje y suelta para saltar a él. El dial muestra la energía de la canción si hay audio local o una copia completa en caché de hasta diez minutos. Mientras se calcula o si la lectura falla, puedes seguir usando la regla de tiempo.

En **Radio FM**, elige una emisora y toca el minirreproductor para abrir el dial. Este reúne las favoritas y las últimas 24 emisoras escuchadas en el dispositivo. Cada enlace aparece una sola vez. Los números corresponden a canales ordenados por nombre, así que podrás ir y volver con las flechas. Toca un número o arrastra y suelta para sintonizar. La estrella guarda una emisora y la luna permite programar una pausa.

En **Recientes**, la cruz de una fila borra esa entrada del dispositivo. Si también era favorita, seguirá en el dial. Las emisoras recientes quedan fuera de las copias de seguridad de Ondia.

## Biblioteca y emisoras en 2.4

- Entra en **Radio FM**, entre **Biblioteca** y **Ajustes**. Todas las emisoras se escuchan por internet, incluidas las favoritas. Se necesita conexión wifi o de datos móviles.
- En **Explorar** aparece España al abrir. Combina país, género y nombre para buscar en Radio Browser. Usa **Limpiar filtros** para explorar todos los países. **Ver más emisoras** amplía la búsqueda. La información disponible depende de las etiquetas del directorio.
- Pulsa la estrella para guardar una emisora en **Favoritas**, donde los filtros se aplican localmente. **+ URL** admite un enlace HTTPS directo al audio. Las emisoras guardadas a mano pueden carecer de país o género.
- El minirreproductor permite pausar, abrir el reproductor o cerrar la radio y volver a la música. Si vuelves a abrir Ondia con una emisión activa, la app reconoce la vista de la emisora y retira la pantalla de inicio.
- En **Estadísticas**, consulta el historial, los minutos y las clasificaciones por tema, artista o género. Se cuentan los intervalos en que avanza la música, con un mínimo de un segundo acumulado por escucha. Las pausas, los saltos y las emisiones de radio web quedan fuera. El registro es local y se mantiene al actualizar la aplicación. Puedes borrarlo desde esa misma pantalla.
- En **Biblioteca → Estadísticas → Wrapped**, cada historia usa un fragmento de ocho segundos. La primera elige entre los temas a los que más tiempo has dedicado. Después suenan tu canción más repetida, un tema de tu artista y otro de tu género más escuchados. El cierre elige un tema de la clasificación que ves en pantalla. Cuando hay poca variedad, Ondia cambia el punto de entrada en la canción.
- Toca los lados de la tarjeta para pasar de historia o retroceder. Puedes pausar, silenciar y compartir la imagen como PNG. El audio se escucha dentro de Ondia y no suma tiempo ni reproducciones al historial.
- Si ya sonaba música en el móvil, se pausa mientras ves Wrapped y vuelve al cerrar la presentación. Una interrupción externa o salir de la app cancela la reanudación. Una sesión de Cast o del DJ universal mantiene el control del audio.
- Los fragmentos usan tu biblioteca, la caché y los servidores configurados. Pueden consumir datos. En un viaje sin conexión solo se usan las pistas de esa sesión. Si falta un archivo, Ondia intenta otra canción que encaje en la historia. Si no encuentra ninguna, la tarjeta avanza en silencio.
- En el menú de cada canción encontrarás **Etiquetas**. Usa las de tu biblioteca o crea una nueva. Las etiquetas y emisoras favoritas viajan en la copia cifrada.
- Abre **Listas** y pide una selección al DJ. Por ejemplo, «Empieza con soul suave y acaba con rock de carretera, sin repetir artista». El modelo de guion recibe tu petición y una selección de metadatos de la biblioteca. Solo se admiten temas del catálogo. La acción **Traducir** de la letra comparte el texto con el guionista y conserva el original. Elige antes un guionista externo en Mi DJ. Las consultas pueden generar cargos del proveedor.
- En **Personalizar** encontrarás la rueda del iPod Classic, los nuevos diseños de Cyberpunk, Brisa, 8 bits y Linde, y el plato de Surco con una sola banda continua.

## Actualizar desde una versión anterior

Instala el APK sobre la aplicación existente. La versión 2.4.9 conserva el historial de escuchas y admite la actualización desde las versiones anteriores de la serie 2.4. No necesitas importar una copia para actualizar. Si desinstalas Ondia o borras sus datos del sistema, perderás el historial local.

Las compilaciones propias solo pueden actualizar una instalación con la misma firma e identificador. El repositorio no incluye claves de firma. Una compilación de desarrollo utiliza su propio certificado. Conserva tus datos antes de cambiar de firma. Para escuchar tu música local basta el móvil. Si tienes el servidor 1.5 puedes seguir utilizándolo. El nuevo motor de voz y la sincronización se ejecutan desde Android. Para recuperar las letras de un ordenador con una versión anterior a 1.5, actualiza el servidor y pulsa **Actualizar biblioteca** en el móvil.

## Copias de seguridad

En **Ajustes → Copia de seguridad**, elige **Exportar copia** y escribe dos veces una contraseña de ocho caracteres o más. Guarda el archivo `.ondia` y la contraseña por separado. Sin la contraseña no podrás recuperar el contenido. Este archivo contiene credenciales privadas. Mantenlo fuera del repositorio.

Para trasladar las estadísticas a otro móvil Android, marca **Incluir historial de escucha y estadísticas** al exportar. Esta opción está desactivada de forma predeterminada. Se combinan las escuchas de ambos dispositivos y, si una misma escucha aparece en los dos, se conserva su mayor duración. Importar una copia anterior o sin historial deja intactos tus registros locales.

En el otro dispositivo, elige **Importar copia**, selecciona el archivo, introduce la contraseña y revisa el resumen antes de confirmar. Importa solo copias de confianza. La restauración sustituye los favoritos, las listas, la cola y la configuración compatible. Incluye las fuentes, las claves de los proveedores, el DJ y las preferencias de reproducción. Los ajustes exclusivos de cada aplicación se recuperan en la misma plataforma.

La copia incluye referencias a las canciones. Vuelve a dar acceso a la música local si cambias de equipo. Los archivos de audio, las sesiones descargadas, las muestras de voz, los modelos y las cachés se quedan en el dispositivo de origen.

## Dónde está cada cosa

- **En el aire** reúne el transporte, la cola, el temporizador y tres accesos bajo la carátula para ver la letra, cambiar la mezcla y ajustar el sonido. Si la mezcla está activa, el botón central puede mostrar los BPM del tema.
- **Mi DJ** separa la frecuencia y el volumen en **Emisión**, el motor de voz en **Voz** y la personalidad y los temas en **Guion**.
- **Biblioteca** conserva las canciones, los filtros, las listas y las sesiones sin conexión. En **Fuentes** encontrarás el móvil, Subsonic y el servidor de Ondia. El botón **+** permite añadir música directamente.
- **Radio FM** reúne las emisiones por internet, los filtros por país y género y las emisoras favoritas.
- **Ajustes** permite buscar por función. Prueba «BPM», «gestos», «soul.md», «Subsonic» o «píldora». Los enlaces a las opciones del DJ abren los mismos controles de Mi DJ.

## DJ universal

1. Pon una lista en otra app de música del móvil.
2. En **Mi DJ → DJ universal**, pulsa **Abrir ajustes de Android** y autoriza **Ondia · DJ universal** en el acceso a notificaciones. Vuelve a Ondia y elige el reproductor. Si no aparece, comprueba que la música suena en el teléfono y pulsa el botón de actualizar.
3. Para probarlo en mitad de una canción, pulsa **Habla ahora**. El modo también funciona con **En Ondia** apagado. Ese interruptor controla las intervenciones en la biblioteca propia.
4. En **Mi DJ → Emisión** elige la frecuencia automática, fija o aleatoria y el volumen. **Voz** y **Guion** conservan la configuración compartida, incluidas las pautas personales. Cambiar de pestaña o apagar la pantalla mantiene la sesión.
5. Pulsa **Parar voz** para saltar una intervención. Pulsa **Terminar** en el panel o en el aviso de Ondia para desconectar el DJ. También termina si vuelves a reproducir música en Ondia. Para usarlo con otra app, termina la sesión y elige la nueva.

### Cuándo habla

La app de origen conserva el audio y el orden de su lista. Ondia permite usar anterior, pausa, reproducción y siguiente cuando la sesión admite esos mandos. La pantalla muestra **Después** si la posición en la cola está clara. El DJ prepara como máximo una presentación por adelantado y comprueba la pista al cambiar de canción. Si la lista se reordena o saltas a otro tema, descarta el audio que ya no corresponde.

En cada turno, si la app indica qué viene después, el DJ prepara la presentación de ese tema. Si la cola es privada, prepara una despedida breve de la canción en curso. El panel indica cuándo estima que podrá entrar la voz. La música sigue sonando mientras se escribe, sintetiza y valida el audio.

- **Salida instrumental.** Ondia estima cuándo termina la última frase cantada a partir de letras sincronizadas. Calcula la entrada del DJ con la duración real de la locución y la velocidad de reproducción. Si adelantas o retrocedes, vuelve a calcularla.
- **Voz sobre la música.** Ondia solicita la [atenuación temporal de Android](https://developer.android.com/media/optimize/audio-focus). El reproductor puede optar por pausar. Ondia no cambia el volumen general del teléfono.
- **Siguiente canción.** Si la introducción instrumental da tiempo, el DJ termina sobre esos compases. Si la voz no cabe, Ondia puede retener los últimos instantes de la pista saliente o pausar la entrada de la siguiente. Solo reanuda si la pausa la pidió Ondia y coinciden la sesión, la pista y la posición disponible.
- **Sin información suficiente.** Cuando se desconoce el final de la voz cantada, el DJ espera al cambio de canción. Si tampoco hay datos de la introducción, solicita una pausa para hablar. Las letras son una estimación y pueden tener desfases, omitir coros o corresponder a otra edición. Ondia descarta coincidencias ambiguas.

Al iniciar la sesión o saltar a un tema inesperado puede faltar una presentación. Si no está lista a tiempo, Ondia evita un corte a mitad de canción. **Habla ahora** permite solicitarla en cualquier momento. Tras una llamada, una desconexión de auriculares o un cambio hecho desde fuera, la música puede quedar en pausa.

Este modo necesita una sesión multimedia local con información de la pista y controles de transporte. La música puede salir por auriculares o Bluetooth. Las sesiones que Android identifica como remotas quedan fuera, ya que el receptor podría no recibir la voz. El análisis directo de la forma de onda y las mezclas de BPM requieren el audio de la biblioteca de Ondia. Para iniciar el DJ universal, desconecta Cast y sal de cualquier sesión sin conexión de Ondia.

### Permisos y consumo

Android permite descubrir [sesiones activas](https://developer.android.com/reference/android/media/session/MediaSessionManager) a las apps autorizadas para acceder a las notificaciones. Es un permiso amplio. Ondia pide que Android filtre todas las categorías de avisos y no procesa el contenido de notificaciones. Puedes revocar el permiso en los ajustes de Android. No se usa Accesibilidad, captura de audio, lectura de pantalla ni inicio de sesión en el servicio de música.

**Consultar letras en línea** aparece en **Mi DJ → DJ universal** antes de elegir una app y durante la sesión. Está activo de forma predeterminada. Se reutilizan las letras guardadas y las marcas de entrada vocal ya analizadas de la biblioteca propia. Cuando faltan datos, el DJ puede enviar el título y el artista a LRCLIB. Respeta las restricciones de red de **Letras**, incluida la opción de usar solo wifi. Desactiva el interruptor para limitar las estimaciones a los datos locales.

Los títulos, artistas y álbumes pueden formar parte del guion o de las solicitudes a los servicios elegidos. El uso de proveedores externos puede consumir datos y generar cargos según tu cuenta. Para evitar esas solicitudes, elige una voz local y un guion local. La sesión externa y su cola no se importan en tu biblioteca ni se guardan en la copia de seguridad.

El selector escucha cambios de sesiones mientras está abierto. Al elegir una, el DJ se guía por eventos del sistema y desactiva el reloj de progreso del reproductor de Ondia. No vuelve a consultar la lista por cada avance de posición. Una pausa de diez minutos termina el modo. El permiso sigue concedido hasta que lo revoques. En móviles con recursos limitados, la voz del sistema evita cargar un modelo neuronal grande en Ondia.

## Diseños y controles

Toca el logotipo de Ondia en **En el aire** o abre **Ajustes → Personalizar**. Verás cómo queda cada uno de los diez diseños. Al elegir una cambia también la navegación, la biblioteca, el minirreproductor, la cola, las letras, Mi DJ y los ajustes. Puedes hacerlo mientras escuchas música.

- **Original** deja ver las carátulas de la pista anterior y la siguiente. En los extremos de la cola, el lado sin pista queda libre salvo que actives **Repetir cola**. Puedes cambiar la forma de la portada.
- **Surco** permite frenar el plato y girar el vinilo con la mano. Los álbumes se presentan como una colección de discos.
- **Pulso** muestra los BPM o el número de pista sobre un cartel con la regla de tiempo.
- **Prisma** llena el reproductor con la imagen, anticipa el próximo título si hay espacio y presenta la biblioteca como un mosaico.
- **Cinta** muestra el tiempo transcurrido en el visor y mueve las bobinas al ritmo de la reproducción.
- **Cyberpunk** convierte el álbum en un cartel con trama de imprenta, número de pista y lomo bermellón.
- **Brisa** integra el álbum pintado en una panorámica de cielo y nubes.
- **8 bits** lleva la portada a una pantalla LCD de seis tonos y añade mandos en relieve.
- **Linde** enmarca la portada en un medallón. Una pequeña luna marca el progreso en la orla.

Los cuatro tratamientos se aplican en el dispositivo y funcionan sin conexión con las portadas guardadas. Si falta una imagen, se dibuja un paisaje a partir del identificador de la pista. Los archivos de música y las carátulas originales se conservan.

Puedes volver a Original, elegir un acento y usar el modo claro, oscuro o del sistema. Los diseños respetan la preferencia de movimiento reducido cuando está disponible.

### Winamp

El diseño **Winamp** reúne el reproductor, el ecualizador con preamplificador y diez bandas y la lista de reproducción. Pulsa **EQ** o **PL** para plegar y abrir ventanas. Toca el reloj para ver el tiempo restante y el analizador para cambiar su vista. Ajusta el volumen y el balance desde el frontal. Usa **PRESETS** para cargar una curva y **0 dB** para dejarla plana. El ecualizador y el balance se aplican al escuchar en el móvil y al emitir como radio. En el modo Solo canción, el receptor usa su propia configuración.

### Móvil, plegable y tablet

En horizontal la carátula y los controles se reparten el espacio. La navegación pasa al lateral cuando hay anchura suficiente. Al abrir la letra verás la portada junto a los versos. En una ventana estrecha vuelve la barra inferior. El minirreproductor gana accesos a la canción anterior y la letra en ventanas anchas. Puedes cambiar la orientación mientras suena una pista o mientras escribes en un menú.

### Títulos y mezclas

Cuando un título queda cortado, Ondia lo desplaza para que puedas leer ambos extremos. Los que caben se quedan quietos. Con movimiento reducido puedes desplazar los títulos largos manualmente.

Cada diseño tiene una transición propia. Original desplaza la canción hacia la izquierda y la desenfoca mientras entra la nueva desde la derecha. Surco gira la etiqueta del disco. Pulso hace un corte diagonal. Prisma funde las dos imágenes con un ligero acercamiento. Cinta conserva el rodillo. Cyberpunk recorta el cartel en diagonal. Brisa mueve las nubes sobre la imagen. En 8 bits cambia la pantalla por bandas y en Linde la portada aparece con un eclipse.

Con **Mezcla al ritmo** activa, las dos portadas y los títulos siguen el progreso del cruce de audio. Si pausas la mezcla, la transición se detiene. Si avanzas con los botones o el DJ se reserva la entrada, la app hace un cambio breve al entrar el nuevo tema. Las animaciones respetan la preferencia de movimiento reducido. El gesto horizontal conserva el control de la portada hasta que sueltas el dedo.

### Píldora y controles de Android

En **Ajustes** busca «píldora». La pantalla permite probar los controles y consultar el estado del aviso. Ondia adapta el icono y el indicador del progreso al diseño elegido. La apariencia final de la actividad compacta y la información que admite dependen de la versión de Android y del fabricante. El panel de controles de Ondia incorpora la tipografía, la ilustración y los colores de cada diseño.

En vivo, **Administrar fuentes de audio** describe las fuentes del widget Reproductor Origin. La lista la gestiona OriginOS. Ondia ofrece la canción actual y hasta las nueve siguientes a los clientes del sistema con permiso de control multimedia. Comparte la sesión de reproducción existente. La integración con el widget y el diseño de Isla Origin dependen del teléfono.

### Tocar el disco en Surco

La portada ocupa la etiqueta del vinilo, desplazada a la izquierda. Desde la etiqueta puedes deslizar para cambiar de tema o minimizar. Los surcos responden al giro.

1. Reproduce una canción y mantén el dedo sobre el vinilo para frenarlo.
2. Arrastra el borde en sentido horario o antihorario. La marca del disco sigue tu mano. Cambia de sentido para hacer scratch.
3. Suelta en la posición que quieras. Si impulsas el borde hacia delante, el tema acelera y vuelve gradualmente a su velocidad.
4. En **Ajustes → Personalizar → Giro del plato** elige 33⅓ o 45 rpm. Cada vuelta recorre 1,8 o 1,33 segundos de audio respectivamente. Esta selección ajusta la sensibilidad y conserva la velocidad normal de escucha.

Puedes recorrer hasta ocho segundos a cada lado del punto donde has tocado el disco. El gesto se reserva para una sola canción en reproducción, fuera de las mezclas y las locuciones. En Android, el plato prepara una ventana de audio de la canción. Si estás escuchando en streaming, aprovecha la caché o los bytes ya recibidos. Cuando falta una parte o el formato impide leerla, puedes frenar y recolocar la canción aunque ese tramo del scratch no se oiga. El impulso alcanza 1,4 veces el tempo original si el dispositivo lo admite.

### Gestos en el móvil

- Desliza la carátula o el título a izquierda o derecha. La vista previa muestra la pista vecina. Vuelve al centro y suelta para cancelar.
- Desliza la carátula hacia abajo para regresar a la pantalla anterior con el minirreproductor al pie. Si acabas de abrir Ondia volverás a Biblioteca. Toca la barra inferior o deslízala hacia arriba para ampliar. En Surco inicia los gestos de navegación en el centro del disco. También puedes minimizar con la flecha junto al temporizador.
- Toca dos veces el centro para añadir o quitar la canción de Favoritas. A los lados, salta el tiempo configurado en **Ajustes → Sonido y controles**. Al mover la barra puedes leer el tiempo de destino.
- Para cerrar un menú desliza su cabecera hacia abajo. Si estás al principio de la lista, también puedes tirar hacia abajo desde el contenido. Un gesto corto deja el panel abierto. Los controles de volumen, la selección de texto y los campos de los formularios conservan sus propios gestos.
- En la cola, arrastra la carátula de una fila para cambiar su posición. Para desplazarte por la lista usa el texto. Baja la cabecera para cerrar.
- En el minirreproductor, desliza hacia arriba para abrirlo o hacia los lados para cambiar de canción. El orden de las sesiones descargadas permanece fijo para respetar las locuciones.

## Aleatorio DJ

El botón de aleatorio del reproductor o de una lista activa una sesión musical. En **Ajustes → Mezcla al ritmo → Aleatorio DJ** puedes recuperar el aleatorio convencional. El orden por ambientes funciona con o sin voz, independientemente de la sincronización de BPM.

Con suficientes canciones, cada ciclo tiene apertura, subida, cima, respiro y cierre. En una cola corta solo verás los tramos que quepan. El gráfico de la cola representa la energía buscada, no el nivel de volumen. Pulsa un tramo para ir a su primera canción.

Ondia usa el estilo, la energía y los tempos conocidos, e intenta espaciar a los artistas. Los resultados dependen de las etiquetas y de la variedad de la biblioteca. El orden de las siguientes canciones se recalcula al saltar a otro tramo o editar la cola. Las canciones colocadas a mano tienen prioridad. Puedes modificar la lista activa sin detener la canción actual. La preparación del DJ, el audio y la caché siguen la cola nueva.

## Guardar y volver a escuchar

En **Ajustes → Conexión** activa **Guardar música en caché**. Está desactivado inicialmente. Al abrir la siguiente pista de Subsonic o del servidor de Ondia, la aplicación guarda los datos a medida que llegan y trata de completar la canción en segundo plano. Esto puede consumir datos móviles aunque saltes al siguiente tema. La copia se reutiliza cuando está completa y corresponde a la misma cuenta y ficha de la canción. Puedes volver a escucharla después de cerrar la app.

Elige 1, 5, 10 o 25 GiB o deja el tamaño sin límite. El valor inicial es 5 GiB. Las primeras canciones que salen son las que llevan más tiempo sin escucharse. Ondia reserva espacio libre y Android puede retirar archivos de caché. Para garantizar la música de un viaje, prepara una sesión sin conexión.

En este mismo menú verás el tamaño y el número de canciones. **Vaciar caché** elimina las copias de streaming tras confirmar. Conserva las sesiones sin conexión, los modelos, la música del móvil y la precarga independiente. El espacio de los archivos abiertos se libera al terminar de usarlos. Si desactivas el guardado, las copias se conservan y dejan de utilizarse en las próximas reproducciones.

**Ajustes → Almacenamiento** desglosa el espacio estimado de la aplicación, música, modelos de IA y otros datos. Despliega cada apartado para ver los detalles. La música de otras carpetas del móvil figura aparte. Pulsa **Actualizar** para volver a medir. Los temporales activos y la contabilidad del sistema pueden hacer que el total varíe.

## Android Auto

Configura las fuentes, los permisos de música y las preferencias de voz y mezcla en el móvil antes de conducir. Conecta el teléfono a un vehículo compatible y abre Ondia desde Android Auto. El coche y el teléfono comparten la misma cola, posición, DJ y sesión de reproducción. La interfaz en la pantalla del coche la proporciona Android Auto.

- **Radio** muestra la reproducción actual y las siguientes canciones.
- **Biblioteca** permite explorar la colección. También puedes pedir al asistente del coche una canción, artista, álbum o estilo de tu biblioteca.
- **Listas** incluye favoritas y listas guardadas cuando las haya.
- **Viajes** aparece si hay sesiones preparadas. Durante una de ellas puedes recorrer sus pistas sin cambiar el orden del viaje.

Con el DJ activado y una canción en marcha, busca **Habla ahora** entre las acciones adicionales de reproducción. Se oculta durante otra locución y al enviar solo la canción por Cast.

Si has instalado la aplicación desde un APK y no aparece en el lanzador, consulta la lista de aplicaciones visibles en Android Auto. [Google explica cómo probar aplicaciones multimedia instaladas fuera de Play](https://developer.android.com/training/cars/testing#unknown-sources). La opción de orígenes desconocidos afecta a otras aplicaciones compatibles que instales. Comprueba el origen de cada APK.

La integración es para Android Auto proyectado desde el teléfono. No se instala una aplicación independiente en el vehículo.

## Enviar música desde el móvil

Pulsa el icono de la pantalla con ondas. Escoge el modo antes de conectarte y selecciona un receptor Google Cast de la misma red wifi. La elección se guarda para la siguiente sesión. Para cambiarla, pulsa **Desconectar** o **Volver al móvil** y vuelve a elegir el receptor.

- **Radio** es el modo inicial. El móvil mezcla la música, las intervenciones del DJ y sus fondos, aplica el ajuste de tempo, el nivel de cada pista y los fundidos que tengas activados. Envía una emisión continua de MP3 estéreo a 192 kb/s y 44,1 kHz. El teléfono debe permanecer conectado y puede consumir más batería. El altavoz lleva unos segundos de retraso. La pantalla del receptor muestra el nombre de la emisora. Para saltar a otra parte de la canción, usa la barra del móvil. El scratch manual queda reservado a la escucha local.
- **DJ por pistas** separa cada intervención y cada canción. La voz tiene su propia barra de tiempo y aparece como «DJ · título del tema». Durante la intervención, **Siguiente** da paso a la canción presentada. Puedes pausar y desplazarte dentro de la pista que suena. Esta modalidad conserva la pauta del DJ y las intervenciones guardadas para el viaje. No hay mezcla, fondos, ajustes de tempo ni ecualización local.
- **Solo canción** envía el archivo original por HTTP local. El receptor debe admitir el formato. Las voces, la mezcla y el procesamiento de Ondia se pausan en este modo.

Si pides una intervención con **Habla ahora** en el modo **DJ por pistas**, el tema sigue sonando mientras se prepara la voz y se reanuda en el punto en que se interrumpió. Si adelantas a un tema y su locución automática aún no está lista, Ondia da prioridad a la canción. Si el receptor rechaza el formato de la locución, Ondia intenta continuar con la música.

El teléfono mantiene la cola y los controles en los tres modos. Puedes usar archivos del móvil, una sesión de viaje o música de tu servidor. Ondia no utiliza el micrófono ni captura sonidos del sistema.

La hoja **Salida de audio** indica si se está preparando la canción, si el receptor ha pedido el audio y cuándo ha confirmado que está reproduciendo. Puedes cerrar esta hoja deslizando hacia abajo sin interrumpir el envío. El control de volumen del sistema pasa al receptor cuando admite ajustar el nivel y está activo el sonido.

Si el móvil no consigue preparar el audio en **Radio**, Ondia indica en qué paso se ha detenido. Conserva la canción, la posición y el receptor seleccionado. Pulsa **Reproducir** para intentarlo de nuevo.

Si falla el inicio de la pista durante el traspaso, Ondia intenta recuperar la reproducción una vez. Respeta las pausas manuales y los cambios de salida de otros usuarios. Si falla la conexión después del traspaso, la música queda en pausa y se conserva la posición. Pulsa **Reproducir** o **Reintentar en el receptor** para reconectar con el mismo dispositivo. Con **Volver al móvil** dejas de usar ese receptor. La selección se mantiene mientras siga vivo el servicio de Ondia.

Si el receptor no llega a pedir el archivo, comprueba que la wifi permita la comunicación entre dispositivos. Si lo recibe y no puede reproducirlo, prueba una de las pistas MP3 de muestra. En **Solo canción** y **DJ por pistas**, cuando Subsonic entrega una canción sin indicar su tamaño y el móvil no puede determinarlo, el receptor puede restringir los saltos de posición.

Usa una red de confianza y elige un receptor que reconozcas. Esta implementación de Cast V2 es independiente del SDK de Google. El canal de control usa TLS con confianza en el primer contacto de la sesión. La URL para el audio es temporal y está limitada al receptor.

## Conexión y precarga

En **Ajustes → Conexión** elige 3 o 4 canciones o desactiva la precarga. El valor inicial es 4. Cuando arranca la reproducción, Ondia guarda temporalmente las pistas de servidor que hay en esas posiciones de la cola. Una canción local ya está disponible. El contador solo incluye pistas remotas y cuenta las que se han descargado enteras.

El límite de la precarga es de 64 MiB por canción. Una pista más grande o que no se haya podido guardar seguirá necesitando conexión. La precarga utiliza datos y espacio temporal. La canción en reproducción y la preparación inmediata de la mezcla pueden usar la red incluso si desactivas la precarga. Esto incluye los datos móviles. Para viajar sin depender de la conexión, usa **Biblioteca → Sesiones sin conexión**.

## Medir el pulso de una canción

En **Biblioteca**, abre el menú **⋯** del tema y elige **Medir BPM**. Es independiente del interruptor de mezcla. Ondia analiza hasta tres tramos del audio, compara las medidas y guarda el resultado en el dispositivo. Para música en streaming puede leer fragmentos del servidor. Si faltan los datos necesarios, prueba de nuevo cuando la canción esté descargada.

Una misma base puede escucharse a 81 o 162 BPM según qué golpes sigas. **÷2**, **Auto** y **×2** permiten elegir el pulso que se usará en las mezclas. Se conserva la velocidad normal de la canción y el archivo queda intacto. Pulsa **Volver a medir** para repetir el análisis. La entrada y la salida se estudian también por separado para sincronizar las transiciones.

## Mezcla al ritmo

Actívala en **Ajustes → Mezcla al ritmo**. En una instalación nueva está desactivada. Si ya la usabas, Ondia conserva tu preferencia. Una vez activada, Ondia mide los pulsos del final de la canción y del principio de la siguiente. Si encajan, hace coincidir un pulso de las dos, ajusta la velocidad de la entrante sin cambiar el tono y la devuelve suavemente a tu velocidad de escucha. Tu biblioteca y los archivos originales se mantienen intactos.

- **Duración**. Elige un cruce de hasta 4, 8, 12 o 16 segundos. La duración real depende de los pulsos, de la longitud de los temas y del tiempo que quede.
- **Margen**. Limita la variación de velocidad al 4, 8 o 12 %. Empieza con 8 segundos y 8 %. Si no se distingue el pulso, escucharás un fundido suave entre ambas. Con un ritmo libre o cambiante la estimación puede equivocarse.
- **Mezclar BPM muy distintos** viene activado dentro de la mezcla. Busca pulsos coincidentes a medio tiempo, doble tiempo u otras proporciones, como tres golpes por cada dos. Cuando no encajan en el margen, hace un relevo breve sobre el pulso. Si desactivas esta opción, los saltos grandes sin relación simple utilizan un fundido normal.
- **Intervenciones**. La mezcla de dos canciones deja paso al DJ cuando tiene una intervención prevista. El ajuste para hablar sobre la intro se mantiene separado. Un salto manual, una búsqueda o una falta de precarga pueden producir un cambio normal.
- **Streaming**. El detector trabaja en el propio dispositivo. En el servidor puede leer fragmentos para medir los pulsos, lo que supone tráfico adicional. La sincronización depende de que el formato permita analizar esos fragmentos y el servidor admita las lecturas parciales.

Si tienes a mano las muestras de Ondia, silencia al DJ un momento, desactiva el orden aleatorio y elige **8 segundos y 12 %**. Escucha el final de «Kilómetro azul» seguido de «Sal en el aire». La canción que entra baja de 122 a 108 BPM durante la mezcla y después recupera su velocidad. Para probar un salto mucho mayor, coloca «La luz del patio» justo antes de «Sal en el aire», activa **Mezclar BPM muy distintos** y selecciona el margen del 8 %. La canción de 122 BPM entra cerca de 126 para encajar tres pulsos en dos de la canción de 84 BPM. Después vuelve a su velocidad original.

Para descargar un viaje con mezcla, actívala antes de calcular la sesión. La selección reserva margen para el tiempo en que suenan dos canciones a la vez. Revisa el número de canciones y las locuciones antes de confirmar. La ficha de un viaje guardado indica la suma de las pistas. Cambiar la velocidad, activar la mezcla después de preparar el viaje o saltar temas puede acortar la escucha. No se piden voces nuevas durante la reproducción de un viaje.

## Personalidad del DJ

En **Mi DJ → Guion → Personalidad del DJ → Escribir mis pautas** puedes escribir hasta 1.200 caracteres, partir de un ejemplo y editarlo. Pulsa **Guardar pautas**. Si suena música, prueba el resultado con **Habla ahora**. **Probar voz** usa una frase de muestra. Para volver al perfil de serie, vacía el campo y guarda.

> Háblame de tú, como en la radio de madrugada. Me gusta el humor seco. Si hay una buena historia detrás del disco, cuéntamela con calma. Evita las coletillas y los saludos repetidos.

Tus pautas tienen prioridad sobre el perfil de partida. Para excluir una frase concreta, escribe algo como **Evita «menudo temazo» y «sube el volumen»**. El DJ contrasta sus entradas y despedidas con las intervenciones recientes. El perfil Canalla conserva el humor sin pedir al guionista que repita un decorado ni rescate una broma anterior. Las grabaciones que ya guardaste antes de actualizar no se vuelven a generar.

Las pautas se guardan en este dispositivo. El DJ local reconoce indicaciones en español sobre el tono, el humor, la duración y las anécdotas. Si eliges un guionista en la nube, recibe la nota completa para escribir. No incluyas información privada. La nota queda fuera de las consultas de investigación y del texto que se envía al sintetizador. Si usas el servidor de **Ondia** para escribir, actualiza también la carpeta `servidor` de este proyecto. El servidor de música Subsonic puede seguir tal cual.

## Sesiones sin conexión

1. En **Biblioteca → Sesiones sin conexión**, selecciona de **1 a 24 horas**. Puedes elegir toda la biblioteca, las favoritas o la cola actual. La cola empieza por la canción que tienes seleccionada y respeta su orden. La biblioteca y las favoritas se organizan por estilos. Si hay poca música, Ondia repetirá la selección y te avisará al revisar la descarga.
2. Activa **Incluir al DJ** y ajusta **Cuándo interviene**. La frecuencia del viaje empieza con el valor de Mi DJ y se puede cambiar para esa sesión. El modo **Automático** usa la lógica del DJ en directo. **Fijo** permite elegir de 1 a 12 canciones entre presentaciones, contando la que se presenta. **Aleatorio** permite fijar un intervalo mínimo y uno máximo. Cambiar la frecuencia mantiene el orden de la selección.

   En **Revisar descarga** puedes marcar cada canción que quieres que el DJ presente o desmarcarlas todas y empezar de cero. En el modo automático, si eliges un guionista externo con clave propia, puedes pulsar **Elegir con OpenAI** o **Elegir con Gemini**. Este paso opcional envía al proveedor de texto los títulos, los artistas y la duración de las pistas. Puede consumir créditos. La IA devuelve una propuesta que puedes revisar y editar. Si falla, se conserva la selección anterior.

   Comprueba el número de intervenciones y el espacio estimado. Las marcas se aplican a cada aparición de la canción, aunque se repita. Si no se ha podido copiar un tema o se alcanza la duración antes de lo previsto, se omite su presentación. Si hace falta añadir música para cubrir las horas, no se pedirán más locuciones que las que confirmaste. Los proveedores de pago pueden cobrar por los guiones y el audio al preparar la sesión. Escuchar lo guardado no hace nuevas peticiones.
3. Pulsa **Preparar sesión**. Ondia copia los temas a una carpeta privada del móvil, mide el volumen y la entrada vocal, y guarda las carátulas y letras disponibles. Si hay una letra con tiempos, se podrá seguir al ritmo de la canción. La búsqueda externa de letras respeta tus ajustes de red. El espacio real depende del formato y de la calidad de origen. Se conserva una sola copia de cada canción dentro de la sesión.
4. Espera a que termine antes de desconectarte. Puedes usar otras aplicaciones y seguir la preparación desde la notificación de Android. En la ficha se cuentan por separado los temas nivelados, las letras, las letras sincronizadas y las intervenciones. Si un formato no permite medir el volumen, el tema se reproduce con su nivel original. Las canciones inaccesibles se intentan sustituir. Si la selección no se puede copiar, se avisa del fallo.
5. Si faltan intervenciones, revisa el proveedor y pulsa **Completar** mientras tengas conexión. Se usa la configuración actual del DJ y se piden solo las grabaciones pendientes. Se conservan las que ya tenías. Si cancelas mientras se copia la música, se descarta la descarga incompleta. Si ya se había guardado toda la música, puedes retomar las voces más adelante.
6. Pulsa **Escuchar**. Los saltos mantienen la intervención asociada a cada canción. Al pulsar **Salir de la sesión**, se recuperan la cola normal y su posición. Puedes volver a escuchar el viaje desde el último punto guardado. Para liberar espacio, usa la papelera de la ficha después de salir. Se conservan los originales.

Las horas se calculan sobre la música a velocidad normal y se termina la última canción. La voz que suene entre canciones puede alargar el viaje. Las intervenciones se graban al preparar la sesión, así que los cambios de voz o personalidad posteriores solo afectan a grabaciones nuevas. Para sesiones largas conviene usar wifi y tener el móvil cargando. El sistema puede [limitar el tiempo de preparación en segundo plano](https://developer.android.com/develop/background-work/services/fgs/timeout).

## Elegir la voz del DJ

En **Mi DJ** puedes combinar voces locales, el estudio del Mac o servicios de voz en la nube con tu biblioteca musical. La actualización no descarga modelos por su cuenta. Las locuciones se preparan en segundo plano y aprovechan el nivel del DJ y la mezcla sobre la intro cuando están listas.

### ElevenLabs con cuenta propia

1. Si tu clave ya está guardada, ve a **Ajustes → Claves de API → ElevenLabs → Ver mis voces**. También puedes abrir **Mi DJ → Voz → ElevenLabs**. Al añadir o cambiar la clave, la lista se abre automáticamente. Consultarla no activa la voz ni genera audio. La conexión de Magnific sigue disponible por separado.
2. Elige una voz de tu [catálogo](https://elevenlabs.io/docs/api-reference/voices/search). Las voces propias aparecen primero. Puedes buscar por nombre, idioma o acento. El botón de la flecha circular actualiza la lista. Si hay un error en una página posterior, Ondia muestra las voces recuperadas y un aviso. Si la clave permite [síntesis](https://elevenlabs.io/docs/api-reference/text-to-speech/convert) pero carece de permiso de lectura, pulsa **Usar un ID de voz** e introduce el identificador de tu voz. Ante un error, puedes compartir solo el mensaje y el código HTTP. Mantén en privado tu clave.
3. En **Guion y voz**, selecciona **Ondia · En el móvil**, **OpenAI** o **Gemini 3.8 Flash** en **Quién escribe el guion**. El guion local funciona sin clave de texto. Cada guionista en la nube utiliza su propia clave de API y puede cobrar por el texto generado. Las búsquedas de historias se ofrecen con OpenAI.
4. En **Modelo de voz** elige Multilingual v2, Eleven v3, Eleven v4 o Flash v2.5 según los modelos que admita tu cuenta. Pulsa **Activar ElevenLabs**. Para cambiar el guionista, pulsa la fila **Guion** debajo de la voz y después **Guardar cambios**.
5. **Probar voz** envía una frase de muestra a ElevenLabs. Para comprobar una intervención completa, activa el DJ y pulsa **Habla ahora** mientras suena una canción.

El guionista externo recibe los datos musicales y las preferencias de la emisora que necesita para escribir. Si falla, el DJ puede utilizar el texto local. ElevenLabs recibe la voz elegida, el modelo y el texto final, que puede incluir títulos, artistas o una dedicatoria. La música se queda en su origen. Las pruebas consumen créditos de voz. Las intervenciones que se preparan en segundo plano pueden gastar saldo en los dos servicios aunque saltes la canción. Guarda las claves en cada dispositivo y revisa el consumo en cada proveedor.

### OmniVoice en el móvil

1. Abre **Mi DJ → Voz → OmniVoice → Descargar modelo**. También está en **Ajustes → Voces sin conexión**. El motor local requiere Android ARM de 64 bits. Se recomiendan 8 GB de memoria, al menos 1,5 GB de espacio y wifi. Los dos archivos ocupan 1,39 GB. Los pesos se ofrecen para uso no comercial. Puedes escuchar una muestra de Lara antes de descargarlos.
2. Acepta la descarga. Puedes ocultarla mientras escuchas música, pausarla y continuarla más tarde. Al terminar se verifica la integridad del modelo. Elige **OmniVoice** en **Mi DJ** y prueba Lara, Luna, Sofía, Marcos o Darío. Luna utiliza la misma referencia sintética que el Mac. Cada motor le da su propia entonación. La síntesis usa el procesador del móvil y puede consumir bastante batería o tardar más de un minuto. Para disponer de más margen, deja que el DJ decida cuándo intervenir.
3. Para fijar mejor un acento, entra en **Referencia y modelo → Importar mi voz**. Elige una grabación propia o autorizada de hasta **2 minutos** con una sola voz y sin música. OmniVoice necesita al menos 3 segundos. Ondia busca un fragmento claro de hasta 10 segundos en el móvil. Escúchalo y, si hay otras opciones, puedes cambiar de fragmento. Escribe solo las palabras que se oyen en el tramo elegido, confirma el permiso y elige **Mi voz de referencia**. Se guardan el recorte y su transcripción en el móvil. Puedes borrarlos desde el mismo menú. La grabación original permanece intacta. La voz es sintética y puede variar entre tomas.

Consulta [las notas del motor local](extras/omnivoice/README.md) para conocer los componentes, los créditos y las condiciones de uso.

### Conectar con el Mac o VoiceStudio

1. Para usar los perfiles de Ondia Mac 1.3, instala **VoxCPM2 en este Mac** en su Estudio de voces. Abre **Compartir con Android**, selecciona la dirección de tu red privada y pulsa **Compartir en esta red → Ver clave**. Deja encendido el Mac con Ondia abierta.
2. En Android pulsa **Ajustes → Estudio de voces → Conectar y usar** e introduce la URL completa que muestra el Mac, incluido el puerto 3976, y la clave de la sesión. Deja el PIN en blanco. La clave cambia si dejas de compartir o cierras Ondia en el Mac. En ese caso usa **Cambiar conexión**.
3. Para usar un servidor VoiceStudio externo, introduce en esa misma pantalla su dirección base, la clave de API y el PIN si los requiere. En un teléfono que sirve la API móvil de VoiceStudio, la pantalla de servidor debe seguir abierta.
4. Prueba la conexión y elige un perfil. Si acabas de crear una voz en el Mac, pulsa **Actualizar catálogo**. La aplicación conserva el acceso cifrado y separado de la conexión de música y de las otras claves. Para eliminarlo, elige **Olvidar acceso**.

El servidor recibe el guion y devuelve la voz. Al activar **Guiones de OpenAI**, los datos necesarios para escribirlos se envían a su API de pago. Si prefieres que el móvil redacte el texto, deja esa opción desactivada. Usa el modo HTTP solo en redes privadas de confianza o mediante una VPN. La clave y el texto viajan sin cifrar por HTTP. Evita publicar el puerto del Mac en Internet.


## Mezcla de radio y volumen

- Cuando la locución y la siguiente pista están preparadas, Ondia baja la canción que termina y da entrada gradual a la voz. Examina hasta 12 segundos del final para adelantar la intervención si detecta silencio. Funciona también en sesiones descargadas. En streaming se utiliza el audio disponible en la caché. Si la lectura llega tarde o faltan datos se conserva el cambio normal.

- En **Mi DJ → Emisión → Voz sobre la música** puedes regular el volumen del DJ de −12 a +12 dB respecto a la voz original. Empieza en +6 dB. Prueba primero una voz con volumen general moderado. Puedes modificar su ganancia mientras está sonando.
- **Hablar sobre la intro** se aplica a presentaciones automáticas que estén preparadas al cambiar de tema. Se tiene en cuenta lo que dura realmente la locución. El DJ deja un margen previsto de 1,5 segundos antes de la voz del cantante y necesita al menos dos segundos aprovechables. Si la entrada es larga, empieza sobre su propio fondo y solo el final se mezcla con la canción. Durante esa mezcla la música baja 14 dB y recupera su nivel suavemente. Las pruebas manuales y **Habla ahora** conservan la pausa de la pista.
- El [detector de voz local](app/src/main/assets/VOCAL.md) estima la entrada del cantante en los primeros 30 segundos. Si hay una letra con tiempos, se aprovecha también su primera marca útil, incluido el desfase que hayas corregido. Se elige el momento más temprano de los disponibles. La cifra que ves en Mi DJ es una estimación. Una letra incorrecta, una guitarra o una voz enterrada en la mezcla pueden engañar al sistema. Si quieres que el DJ siempre termine antes de lanzar el tema, desactiva la opción.
- Sin una estimación o con una intro demasiado corta, la locución queda entre canciones. Si el DJ todavía no tiene lista la voz, empieza la música. En streaming se usan las marcas de la letra cuando las hay. El análisis acústico se reserva para los archivos locales.
- En **Ajustes → Sonido y controles → Nivelar volumen** se activa la corrección por canción. Está activada inicialmente. En lugar de modificar la grabación, Ondia guarda un ajuste y lo aplica al reproducir. El objetivo es una media RMS aproximada de −18 dBFS en las partes activas, con ajustes de −12 a +9 dB y un límite adicional según los picos medidos. No es una medición de sonoridad integrada de toda la obra. Los cambios de dinámica dentro de cada tema se conservan.
- **Ajustes → Análisis musical** muestra el avance y permite volver a calcular las medidas. El análisis toma fragmentos del principio y, si el tema es suficientemente largo, de dos puntos del interior. Se da prioridad a lo que estás escuchando y a las siguientes pistas. La primera pasada por una colección grande puede llevar tiempo. Las pistas aún sin medir o con un formato que no se pueda decodificar conservan el nivel original. Las canciones no se envían a ningún servicio para calcular el nivel o detectar la entrada del cantante. Para evitar el análisis automático, desactiva el análisis del ritmo, el nivelador y la mezcla sobre intros.

El refuerzo positivo en Android usa un efecto de la sesión de audio. Si el teléfono o una salida no lo admiten, Ondia avisa. En esa salida se mantienen los controles para atenuar la música y la voz.

## Conectar Nextcloud Music o Subsonic

1. Abre **Music** en tu instalación de Nextcloud. En los ajustes de **Music**, busca **Ampache o Subsonic**, copia la URL de Subsonic y pulsa **Generar contraseña para la API**. Puedes darle el nombre «Ondia». Copia la clave cuando aparezca. La contraseña habitual de Nextcloud no sirve para este acceso.
2. En **Biblioteca → Fuentes → Conectar Subsonic**, introduce la URL de tu servidor. La primera vez, los campos de dirección y puerto están vacíos. Una dirección de ejemplo sería `https://music.example.org/nextcloud/index.php/apps/music/subsonic`. Con HTTPS puedes dejar vacío el puerto si usas el estándar **443**. Selecciona **Clave API de Music**, pega tu clave y pulsa **Conectar**. Cuando la URL HTTPS termina en `/apps/music/subsonic`, **Abrir Music** permite volver a la página de tu instalación en el navegador.
3. Mientras Ondia lee el catálogo puedes seguir escuchando música o cancelar la lectura. Al terminar, pulsa **Ver canciones**. También puedes abrir **Biblioteca → Subsonic** o mezclar las pistas del móvil y el servidor en **Canciones**, en listas o en las tandas del DJ.
4. Si añades música al servidor, espera a que Music la indexe y pulsa **Biblioteca → Fuentes → Subsonic → Actualizar**. El engranaje permite cambiar la conexión. Por seguridad, al editarla debes volver a introducir la clave. **Desconectar** la borra del móvil y retira sus canciones de la biblioteca. Para revocarla en el servidor, usa los ajustes de Music.

La aplicación se conecta directamente a Nextcloud. El servidor de Ondia es opcional. Se admite una cuenta Subsonic activa a la vez. Puedes mantener también el servidor de Ondia para tu música o el DJ. La URL y el puerto son editables. Puedes incluir el puerto en la URL o escribirlo aparte. El campo separado tiene prioridad si lo rellenas. La dirección debe ser la raíz de la API, sin parámetros. Si el servidor redirige el acceso debes indicar la dirección final.

**Otros servidores**. Puedes elegir **Usuario y clave de Music** para una instalación que use este método de acceso con formularios, o **Subsonic estándar** para servidores con autenticación por usuario, sal y token. Usa HTTPS con un certificado válido. En una red privada de confianza el modo estándar admite HTTP con una dirección IPv4 local. El tráfico HTTP puede leerse en la red. Las claves de Music requieren HTTPS, salvo en la dirección de pruebas del propio teléfono `127.0.0.1`.

**Qué se guarda**. La conexión se cifra en el teléfono mediante Android Keystore una vez completada la lectura. No se incluye ninguna clave personal en el APK. El catálogo y las listas se mantienen en el teléfono. No se modifican archivos ni listas de Nextcloud. Los identificadores de la cuenta y de la canción permiten mantener tus favoritos al actualizar. Si la lectura falla o no devuelve pistas, se conserva la biblioteca anterior. Ondia limita la importación a 100.000 entradas y 20 MiB de fichas de canciones de Subsonic.

**Qué se descarga**. La primera reproducción de una pista remota requiere red salvo que ya esté descargada. El teléfono debe admitir el formato original. Si el servidor no permite saltos por bytes, Ondia usa una caché temporal de hasta 64 MiB por canción y algunos saltos pueden tardar más. Se guardan carátulas en caché y las letras se consultan primero en el servidor. Las búsquedas complementarias envían metadatos a los proveedores de letras según los ajustes descritos más abajo. El análisis acústico automático se reserva para los archivos del móvil. El DJ utiliza los géneros y metadatos de los temas remotos.

## Funciones de la 1.6

- **Ajustes → Letras sin conexión** permite ver cuántas canciones tienen letra, cuántas están sincronizadas y qué queda pendiente. La descarga automática se activa al actualizar. La opción **Siempre** usa wifi y datos móviles. **Solo wifi** limita las descargas automáticas a esa red. **Nunca** detiene la búsqueda en segundo plano y mantiene las copias guardadas.
- **Ajustes → Claves de API** permite añadir, cambiar y borrar por separado las claves de OpenAI, Gemini, Grok, ElevenLabs y Magnific. Se conservan al cerrar y actualizar la aplicación. La 1.5 solo mantenía la clave en memoria y tendrás que introducirla una vez en la nueva versión. Eliminar los datos de la app o desinstalarla borra las claves del móvil.
- **Mi DJ → Voz → Magnific** utiliza tu clave de Magnific. Puedes usar los guiones del teléfono o activar **Guiones de OpenAI**.

### Probar ElevenLabs a través de Magnific

1. Pulsa **Magnific** y **Guardar clave de Magnific** o **Usar clave guardada**. Necesitas una clave de la [API de Magnific](https://www.magnific.com/api). Introduce la clave solo en el diálogo nativo de Android. La prueba y las locuciones reales pueden consumir créditos de la API. Una locución preparada puede tener coste aunque luego saltes la canción.
2. Pulsa el nombre de la voz. Puedes elegir entre seis referencias de la [biblioteca de castellano de ElevenLabs](https://elevenlabs.io/es/text-to-speech/spanish-castilian-accent). Cada identificador está sujeto a la disponibilidad del proveedor. Para otro timbre, pulsa **Usar un ID de voz** y pega el identificador de ElevenLabs. Dale un nombre para reconocerlo después.
3. **Catálogo de Magnific** consulta las voces que expone la API v2 para tu cuenta. Puedes buscar por nombre, idioma o acento. Este catálogo usa los identificadores de Magnific y puede incluir voces propias. Si tu clave solo tiene acceso a v1, elige una de las seis referencias o indica un ID de ElevenLabs.
4. Escoge **Eleven v4**, **Eleven v3** o **Turbo v2.5**, selecciona la estabilidad y pulsa **Probar voz**. Turbo permite ajustar la velocidad. Los otros dos modelos admiten indicaciones de interpretación, por ejemplo una pausa en una historia nocturna o más energía al presentar una tanda. El acento depende de la voz y el modelo.
5. Con **Guiones de OpenAI** apagado, el DJ decide y escribe la intervención en el móvil. La locución se genera por IA. Magnific recibe el texto que se va a leer, la voz, el modelo y los ajustes de interpretación. Puede haber nombres de canciones o datos de personalización en el texto. El audio original queda en el teléfono. Si activas los guiones de OpenAI, se usan ambas API y se aplican los costes de cada una. La prueba de voz siempre usa la frase de muestra, sin encargar un guion.
6. Si una locución llega tarde o se salta la canción a la que iba destinada, la app descarta el resultado. Si falla un proveedor, puede intentar preparar la voz de Android. Las API de voz directas comparten un límite en memoria de 40 solicitudes por hora de servicio. No sustituye a los límites de gasto del proveedor.

### Cómo se almacenan las claves

Las claves se cifran con AES-GCM en el almacenamiento privado de la app y se protegen con claves diferentes de Android Keystore. El formulario es nativo. A la interfaz web se le comunica si hay una clave disponible, sin enviarle su valor. Para usar la API, el servicio de reproducción tiene que descifrar la clave en memoria. Si Android pierde el acceso al almacén, puedes reemplazarla. Borrarla de Ondia no revoca la credencial en el panel del proveedor. El código de enlace del servidor de música es independiente de las claves de voz.

## Personalización y modelos locales

1. En **Ajustes → Voces sin conexión → Kokoro 82M** toca Álex, Dora o Santa para escuchar una muestra antes de descargar el modelo. Las tres pruebas están dentro del APK y usan la misma frase. No cambian el motor activo.
2. En **Ajustes → Personalizar** elige **Claro**, **Oscuro** o **Sistema**. El último sigue el modo del teléfono. Puedes elegir Coral, Agua, Lila, Ámbar o Rosa, y darle a la carátula forma de disco, cuadrada o con esquinas suaves. La primera vez se mantiene el tema oscuro.
3. En **En el aire** toca **Letra** debajo de los controles. Prueba a tocar un verso con tiempos para ir a esa parte de la canción.
4. Si usas la API, ve a **Mi DJ → Voz → OpenAI**. Compara los diez timbres con la misma frase y ajusta el acento, la expresividad y la velocidad. Probar una voz de OpenAI genera consumo de API.

## Letras en segundo plano

La biblioteca se procesa por turnos. Ondia prioriza la pista actual y las tres siguientes. Comprueba las letras junto al audio, las etiquetas y las copias importadas. Si necesita una letra en línea, consulta [LRCLIB](https://lrclib.net/), [Unison](https://unison.betterlyrics.org/) y, para texto sin tiempos, [lyrics.ovh](https://lyrics.ovh/). Omite las consultas que dejan de ser necesarias. Las fuentes reciben el título y el intérprete. Las dos primeras pueden recibir también el álbum y la duración para identificar la edición. No se envían archivos musicales, rutas locales ni claves de voz a estos servicios.

Las letras descargadas se guardan en una base SQLite privada. El acceso posterior funciona sin red. Un trabajo periódico de Android puede continuar cuando se cierra el reproductor. Android decide cuándo lo ejecuta según la conectividad y la batería. Al forzar la detención, hay que abrir la aplicación otra vez. La app prioriza conservar una copia manual y el desfase que hayas elegido. Quitar una letra guardada evita que la siguiente vuelta la reponga automáticamente. Siempre puedes buscarla a mano.

Si solo hay una letra sin tiempos, Ondia intentará conseguir una sincronizada más adelante. Las búsquedas sin coincidencia se reintentan pasados tres días y las de texto sin marcas pasados siete. Los errores de red se reintentan con esperas crecientes. Puedes pedir un reintento desde el panel de descargas. La cobertura depende del catálogo, de los datos de cada archivo y de la edición del tema.

Las letras de Unison muestran la atribución y el enlace del colaborador. Esta compilación está preparada para uso personal. Véanse [los créditos de Unison](https://github.com/better-lyrics/unison/#attribution) y [las condiciones de la interfaz de LRCLIB](https://lrclib.net/docs.txt). La página de información de la app se abre con `ondia://about`. Si distribuyes tu propia compilación, identifica tu proyecto y su contacto público en `LrcHttp.java` y revisa los términos de las fuentes.

## Seguir la letra

La posición del reproductor manda. La letra se detiene cuando haces una pausa, se recoloca al adelantar o retroceder y sigue los cambios de velocidad. Puedes desplazarla para leer otra parte. Con **Aa** ajustas el tamaño del texto. El reloj permite adelantar o retrasar la letra en pasos de medio segundo. Cada canción conserva su ajuste.

- **Archivos del móvil**. Añade la carpeta desde **Biblioteca → Fuentes → Añadir carpeta** para que Ondia pueda abrir, por ejemplo, `Vuelta.flac` y `Vuelta.lrc`. Con el buscador general del móvil, la visibilidad de archivos adyacentes depende del proveedor de medios de Android. También se leen letras integradas en etiquetas compatibles de MP3, FLAC, Vorbis, Opus y M4A.
- **Elegir la letra de una canción**. En **Letra**, abre las opciones y pulsa **Abrir un archivo LRC o TXT**. Se guarda una copia privada. **Quitar letra guardada** permite volver a la de la biblioteca. Los originales se conservan.
- **LRC sincronizado**. Con marcas como `[00:12.50]Primer verso` se ilumina el verso correspondiente. Si el LRC incluye además marcas por palabra, como `[00:12.50]<00:12.50>Primer <00:13.05>verso`, la vista sigue las palabras.
- **Solo texto**. Si tienes un TXT con un verso por línea, pulsa **Sincronizar** y después **Marcar** al oír el inicio de cada verso. Puedes deshacer una marca. Al terminar, pulsa **Guardar**. El texto sin tiempos también se puede leer. Ondia no transcribe la música automáticamente.
- **Buscar en internet**. Si quieres repetir la búsqueda de una canción, abre sus opciones en **Letra** y confirma la consulta. La copia que guardes tendrá prioridad sobre las descargas automáticas. Una grabación en directo o una versión distinta del tema puede requerir ajustes.
- **Servidor**. La versión 1.5 también sirve letras adyacentes a cada archivo de audio de la carpeta compartida. Consulta las [instrucciones del servidor](servidor/README.md).

## La reproducción y el DJ en segundo plano

- Hay una sola píldora superior. En Android 16 o posterior la gestiona el sistema. Se ha eliminado la ventana flotante y el permiso para aparecer sobre otras aplicaciones.
- El DJ prepara la intervención durante la música. En **Mi DJ → Emisión → Cuándo interviene** puedes ver si la está preparando o si ya está lista. Escoge **Fijo → 1** para probarlo cada vez que cambies de tema.
- La primera canción arranca directamente. Cuando llevas unos segundos escuchando, Ondia revisa los metadatos de hasta doce temas de la cola y prepara una sola intervención. Tiene en cuenta tu frecuencia, las tandas y las repeticiones. También prepara el siguiente archivo musical local si está disponible.
- El guion y la voz se generan en segundo plano. Ondia carga el audio de la locución y prepara su fondo instrumental. Al cambiar de canción, solo deja hablar al DJ si el audio ya está preparado y sigue correspondiendo a esa transición. Si saltas varias pistas, la programación se recalcula. Una respuesta tardía nunca entra a mitad de la canción.
- En **Habla ahora** y **Probar voz**, la canción continúa durante la preparación. Solo se pausa para que se oiga la voz y se reanuda en el mismo punto. La latencia de apertura de un archivo o de la conexión de streaming depende de la fuente y el dispositivo.

## Escuchar en el móvil

1. Instala el APK y abre **En el aire**. Con el botón central puedes probar las tres canciones originales incluidas. Desliza la carátula a izquierda o derecha para cambiar de tema.
2. En **Biblioteca → Fuentes** pulsa **Buscar música en el móvil** y permite el acceso al audio. Si prefieres que Ondia solo vea una carpeta o unos archivos concretos, usa **Añadir carpeta** o **Elegir archivos**. Las tres opciones leen los originales y mantienen la música en su sitio.
3. En **Biblioteca** pulsa una canción para reproducir los resultados en orden. También puedes pulsar **Mezclar**. La mezcla intenta separar las canciones seguidas de un mismo artista. Las muestras quedan en su propio filtro al incorporar música personal.
4. Abre **Mi DJ**. Prueba primero **Cómplice**, tono **Cercano**, duración **Natural** y frecuencia **Automático**. En **Ajustes → Personalizar emisora** puedes poner un nombre y elegir cómo quieres que se dirija a ti. Si no oyes la prueba, prueba las voces de Kokoro o Piper en **Ajustes → Voces sin conexión** o instala una voz en español desde el sintetizador de Android.

Las muestras y las voces instaladas en el móvil funcionan sin servidor. Los permisos de audio se piden al pulsar la búsqueda de música del móvil. Las carpetas se leen con el selector de Android. Si añades música más tarde, repite la búsqueda o vuelve a seleccionar la carpeta. Las canciones con protección anticopia de servicios de suscripción no funcionan como archivos locales.

## Tandas del DJ

En **Mi DJ → Emisión → Tandas del DJ**, deja **Que elija el DJ** y **Sorpresa** y pulsa **Empezar sesión**. El DJ organiza tu colección y presenta los grupos al cambiar de tanda si tiene lista la locución. Para usar solo las favoritas, una lista o los resultados de una búsqueda, abre esa selección en **Biblioteca** y toca **Tandas del DJ**. Las tres muestras se usan si aún no has añadido música. Necesitas al menos dos canciones en la selección.

- Puedes pedir un estilo inicial entre los que tienen dos o más etiquetas coincidentes. En un bloque de metal, por ejemplo, el DJ podría decir «¿Tienes a mano la guitarra imaginaria? Pues afina, que sales». Después deja sonar la tanda completa. La cola indica dónde empieza cada grupo.
- En **Sorpresa** el DJ elige entre dos y cinco temas. También puedes pedir una longitud aproximada de dos a seis. El tamaño se adapta al material disponible. Puede quedar alguna pista suelta. Cada canción de la selección se usa una vez por vuelta.
- En **Estilo y energía** se da prioridad a géneros y subgéneros compartidos por intérpretes diferentes. Cuando faltan etiquetas o variedad, se utilizan grupos de ritmo parecido. **Estilo musical** solo usa etiquetas y **Ritmo y energía** permite cruzar géneros según el sonido.
- Ondia intenta alternar intérpretes dentro de las tandas y entre ellas. Si faltan datos o canciones, puede quedar una mezcla libre. No se crean categorías con el nombre de un artista o de un álbum. Se permite completar una etiqueta de género ausente cuando las demás etiquetas del mismo artista y disco coinciden.
- Pulsa **⋯ → Asignar estilo** para corregir una canción o todas las del mismo artista en la biblioteca actual. Esas preferencias se aplican a la próxima tanda y dejan intactos tus archivos.
- Se sustituye la cola al empezar. Para recuperar la frecuencia de voz habitual conservando el orden, elige **Mi DJ → Emisión → Salir de las tandas**. Reordenar la cola, añadir o quitar temas, mezclar o reproducir otra selección también termina el modo.

### Análisis de la biblioteca

**Ajustes → Análisis musical** muestra el progreso. Para estimar el ritmo se aprovecha un fragmento de unos nueve segundos. La nivelación y la detección de voz aprovechan otras partes de la canción y guardan sus medidas junto a la categoría de ritmo. Descarta las muestras. No sube el audio a ningún servicio. Las categorías son ritmo tranquilo, medio tiempo y ritmo intenso. Es una estimación que puede fallar en temas con cambios de intensidad.

Si una pista tarda demasiado en abrirse, se reintenta una vez al final. Puedes desactivar el análisis o pulsar **Analizar de nuevo**. Una sesión ya iniciada conserva su orden aunque el análisis termine después. Las canciones del servidor se clasifican con sus etiquetas.

## El DJ

La personalidad cambia la forma de enlazar temas. **Cómplice** recuerda lo que acaba de pasar, **Canalla** juega con el humor y retoma bromas, **Melómano** busca detalles de las canciones y **Sereno** deja más espacio a la música. La voz, el tono y la personalidad se eligen por separado.

### Cuánto dura cada intervención

En **Mi DJ → Guion → Duración del guion** elige la extensión. Se aplica a las canciones y a las aperturas de las tandas, con Android, Piper, Kokoro, ElevenLabs y OpenAI.

- **Natural** combina frases de apenas unas palabras, comentarios y pequeños relatos. Depende de lo que acaba de sonar, del momento, de la personalidad y de las intervenciones recientes. Después de una historia larga, baja el ritmo. Si interrumpes al DJ, la siguiente entrada automática será breve. Los comentarios interrumpidos no sirven como base de un guiño posterior.
- **Breve** da prioridad a entradas de pocas palabras. Para oír anécdotas enteras, usa una de las otras opciones.
- **Con calma** reserva más espacio para el DJ. Sigue intercalando intervenciones cortas para que las historias no se amontonen.

El DJ puede dejar pendiente una dedicatoria y recuperarla más adelante, jugar con el título de la canción que ha salido o recrear una escena que encaje con el ambiente de la tanda. El repertorio sin conexión es finito. Las anécdotas de artistas proceden de las fichas documentadas. La velocidad del sintetizador influye en la duración final. Las voces de Piper y Kokoro cambian ligeramente el ritmo por frase y ajustan la pausa a las preguntas y los remates. La voz de Android depende del sintetizador instalado.

### Cuándo habla el DJ

- **Automático** tiene en cuenta el cambio de artista o de disco, la duración de los temas y lo reciente que fue la última intervención. Deja más espacio cuando son canciones cortas o del mismo álbum.
- **Fijo** elige de una a doce canciones. Con el valor tres y una primera intervención en la pista dos, las siguientes corresponden a las pistas cinco y ocho si escuchas cada tema y la voz está lista.
- **Aleatorio** sortea una separación nueva después de cada intervención, entre los límites que elijas.
- **Habla ahora** o el micrófono del reproductor piden una presentación del tema actual. Pulsa de nuevo el botón del reproductor mientras habla para cortar la voz. Al tocar la franja del DJ puedes leer la última intervención.
- **Fondo instrumental del DJ** regula la música propia de la cabina. A cero se silencia ese fondo. La mezcla de la voz sobre la intro tiene un interruptor independiente. Si pides una intervención o una prueba a mitad del tema, este se pausa y continúa en el mismo punto. Al saltar de tema se cancela cualquier locución que haya quedado fuera de contexto.
- **Qué te cuenta** deja el criterio en manos del DJ o da más peso a las historias, el humor o los detalles de las canciones en el modo normal. El tono se elige aparte.

Con Android se utilizan las voces españolas instaladas en el sistema. El DJ alterna formatos y recuerda las últimas 32 intervenciones de la sesión para evitar repetir la misma fórmula. La edición incluye [32 historias con sus fuentes](app/src/main/assets/stories.json) y datos de las muestras. Se exige que coincida el artista y, cuando corresponda, el título. Las historias locales se reservan al salir en antena. El enlace se encuentra junto a **Última intervención** y al tocar la franja del DJ. Para abrir una fuente hace falta conexión.

Con OpenAI se puede activar **Buscar historias en la web**. Viene apagado. Puede generar un cargo adicional por cada búsqueda. Solo se usa al preparar una historia fuera de las tandas y cuando falta una ficha local. La consulta de investigación se limita a artista, título y álbum. Se requiere una referencia HTTPS para reproducir una historia de la web. Puedes consultar la fuente para contrastarla, ya que el modelo puede equivocarse. Si falla la búsqueda o la voz, se intenta un guion local sin inventar una historia. Las marcas de tiempo de letras sincronizadas se usan localmente en la mezcla de la intro.

### Kokoro 82M sin conexión

En **Ajustes → Voces sin conexión → Kokoro 82M** pulsa **Descargar · 350 MB**. Reserva al menos 800 MB durante la instalación. Una vez instalado, el paquete ocupa unos 372 MB. También puedes descargar el [archivo completo de sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2) e importarlo desde **Importar paquete de voces** sin descomprimirlo. Ondia comprueba su integridad antes de activarlo. SHA-256 esperado del archivo comprimido `60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4`.

Una vez instalado, toca una voz para seleccionarla y probarla, en particular si estabas usando OpenAI. También puedes elegirla en **Mi DJ → Voz → Kokoro**. Los tres timbres en español son Álex, Dora y Santa. El acento depende del timbre. Si buscas el de España, compara también el paquete de Piper. El ajuste regional de OpenAI se aplica solo al motor de OpenAI.

Kokoro sintetiza los guiones del DJ local a 24 kHz. El teléfono ejecuta el modelo completo en CPU. No requiere servidor, conexión ni clave para hablar. El primer arranque puede llevar tiempo y el consumo de memoria es mayor que con Piper. Si una locución se prepara demasiado tarde, la música continúa. Ondia mantiene un solo modelo de voz cargado a la vez. Puedes eliminar cada paquete por separado en **Voces sin conexión**.

### Dos voces Piper sin conexión

En **Ajustes → Voces sin conexión → Piper**, pulsa **Descargar · 23,5 MB**. La descarga es opcional, ocupa 23,5 MB y requiere unos 70 MB libres durante la instalación. Una vez instalada ocupa unos 40 MB. También puedes importar el [archivo SHARVARD INT8 original](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-es_ES-sharvard-medium-int8.tar.bz2) sin descomprimirlo. En ambos casos Ondia verifica el contenido antes de instalarlo.

Toca una voz para seleccionarla y escucharla. En **Mi DJ → Voz → Piper** puedes variar la velocidad de locución. La app genera el texto a partir de su repertorio local y sintetiza el sonido en el dispositivo. Este modo funciona sin API ni servidor. La primera síntesis puede tardar unos segundos según el teléfono. Si una intervención no llega a tiempo, Ondia intenta usar la voz de Android o deja seguir la música. Puedes borrar el paquete en **Voces sin conexión**.

### Usar OpenAI sin ordenador

En **Mi DJ → Voz → OpenAI → Guardar clave de OpenAI**, escribe una [clave personal de la API](https://platform.openai.com/api-keys). Selecciona una voz, por ejemplo Marin o Cedar, y pulsa **Probar voz**. Para una presentación completa, reproduce música y pulsa **Habla ahora**.

Elige **España · Castellano peninsular**, **España · Andaluz suave**, **España · Canario suave** o el acento libre en español. Cada voz tiene su propia dirección de interpretación. La expresividad puede ser contenida, natural o marcada. La velocidad se ajusta entre 85 y 115 %. Empieza con el castellano peninsular y expresividad natural. Las [indicaciones de voz](https://developers.openai.com/api/docs/guides/voice-prompting?voice-api=realtime) orientan la interpretación, pero el resultado puede variar entre frases. El modelo por defecto es **Realtime 2.1 mini**. El modelo completo tiene mayor coste.

- Puedes gestionar la clave en **Ajustes → Claves de API**. Para usar la que ya guardaste, elige **Usar clave guardada**. La app se comunica directamente con OpenAI en este modo.
- Esta opción está pensada para uso personal. Un dispositivo comprometido puede exponer credenciales en memoria. Usa una clave propia de un proyecto separado, vigila el consumo y revócala si la pierdes. Para uso compartido o si prefieres mantener la clave fuera del teléfono, elige el servidor. [Recomendaciones de OpenAI sobre claves](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety).
- La API se [factura por separado](https://help.openai.com/en/articles/9039756-managing-billing-for-chatgpt-and-the-api-platform). Tanto las pruebas como las locuciones ya preparadas pueden consumir saldo, incluso al saltar de canción. Hay un límite local de 40 solicitudes de voz por hora en memoria. Se reinicia al terminar el servicio y no equivale a un límite monetario.
- La voz de OpenAI se genera por IA. La app envía título, artista y álbum de las canciones relacionadas, franja del día, número de temas, estilo, intención, datos del bloque, ficha musical si la hay, nombres personalizados y hasta seis intervenciones recientes. Los archivos musicales y las carátulas se quedan fuera de esas solicitudes. La app no graba el micrófono.
- Si la síntesis elegida falla, Ondia puede preparar una voz local mientras sigue la música. Si ninguna está lista cuando le toca al DJ, el tema empieza directamente.
- La opción **Android** utiliza voces sin conexión. El motor debe admitir la síntesis a archivo. Los fragmentos se crean en la caché privada y se borran tras procesarlos. El clip preparado se conserva en memoria hasta usarlo o descartarlo.

## Controles multimedia y píldora superior

### Teléfonos vivo e iQOO

Al actualizar, inicia una canción. En Android 16 o posterior Ondia selecciona **Píldora y tarjeta** la primera vez. La notificación del propio servicio incluye la carátula disponible, el avance y los botones de transporte. La app retira el aviso de progreso antiguo y conserva la sesión multimedia para los mandos externos. Si Android no destaca el aviso, Ondia intenta mantener una tarjeta clásica con el mismo identificador. En Android 8 a 15 se usa directamente esa tarjeta.

En **Ajustes → Controles multimedia** puedes ver por separado el estado de la actividad en directo y el del servicio de audio. Mientras suena música debería aparecer «Servicio de audio en primer plano». Al pausar se retira la solicitud de píldora y el servicio puede seguir en primer plano hasta tres minutos para facilitar la reanudación. El sistema y la capa del fabricante deciden qué superficies muestran los controles.

Si falta el reproductor, pulsa **Restablecer reproductor**. Ondia vuelve al modo recomendado y renueva el aviso sin reiniciar la canción. Si se indica un bloqueo, pulsa **Abrir ajustes de Android** para revisar el permiso o canal que falta. También puedes probar **Tarjeta clásica**. **Isla Origin** entrega la sesión multimedia al teléfono con la notificación de transporte de Android. Como último recurso, **Compatibilidad 1.14** recupera los dos avisos independientes y puede duplicar la tarjeta.

En **Controles multimedia → Modo del reproductor**, selecciona **Isla Origin**. La primera vez que eliges este modo el panel de Ondia queda desactivado. Su interruptor se guarda por separado y recuperas la preferencia anterior cuando cambias de modo. Comprueba en el móvil **Ajustes → Notificaciones y barra de estado → Isla Origin**. Pon música y vuelve al escritorio. OriginOS decide cuándo aparece su cápsula y qué muestra al tocarla. El permiso de actividades en directo de Android no certifica que vivo muestre la isla musical. Puedes volver a **Píldora y tarjeta** si la sesión sola no se ve en tu versión.

En **Ajustes → Controles multimedia → Abrir el panel de Ondia** puedes elegir qué se abre al tocar la tarjeta. Cuando el sistema remite el toque a la app con la opción activada, se abre el panel compacto con carátula, favoritos y controles. Con la opción desactivada, se abre la aplicación. Este ajuste conserva tu elección anterior de la píldora y funciona sin solicitar permisos adicionales. La notificación de preparación de un viaje es independiente y desaparece al terminar la descarga.

### Otros dispositivos

En Android 16 o posterior abre **Ajustes → Píldora superior → Actividad en directo** y permite las notificaciones. Si ya tenías activa la actividad, se mantiene. Si usabas la antigua ventana, Ondia solicita la actividad de Android al reproducir en un sistema compatible que ya tenga permiso de notificaciones. Puedes desactivarla con el mismo interruptor.

La barra de estado puede mostrar el tiempo restante de la canción o el indicativo DJ. La notificación de progreso incluye la carátula disponible, título, intérprete, duración, progreso con un color de la portada y los botones Anterior, Pausa y Siguiente. En Android 17 se solicita mostrar los botones como iconos con la pausa destacada. Al pausar se retira la actividad. Para reanudar, usa los controles multimedia habituales.

[Android y el fabricante](https://developer.android.com/develop/ui/views/notifications/live-update) deciden el aspecto de la actividad y si la destacan. Si el sistema deja de destacar la actividad puedes solicitarla de nuevo desde Ajustes.

**Toca el cuerpo de la notificación de progreso** para abrir los controles de Ondia. La tarjeta recoge los colores de la carátula y ofrece Favoritas, Anterior, Reproducir o pausar, Siguiente y Mezclar. Arrastra la barra para buscar otro punto de la canción. Mezclar la cola termina la tanda. Arriba a la derecha puedes cambiar la salida de audio en dispositivos compatibles. Toca la carátula o el título para abrir la app. Para cerrar la tarjeta, toca fuera de ella o deslízala hacia arriba. También puedes probarla en **Ajustes → Píldora superior** sin permisos adicionales.

## Más controles

**Ajustes → Sonido y controles** permite ajustar la velocidad de la música de 0,8× a 1,25×, el ecualizador, el fundido de entrada de hasta cinco segundos, la repetición, la posición guardada y los gestos de la carátula. Un doble toque a la izquierda o a la derecha retrocede o avanza 5, 10, 15 o 30 segundos. El ecualizador depende de las funciones del dispositivo. En **Temporizador** puedes programar la pausa por minutos, al acabar la canción o al finalizar una tanda.

El corazón guarda favoritos. Los tres puntos permiten poner un tema a continuación, enviarlo al final de la cola, añadirlo a una lista o quitarlo de la biblioteca local sin borrar archivos. Abre la cola en la esquina superior derecha para mover canciones. El icono de la luna programa una pausa. La sesión multimedia de Android ofrece controles de reproducción al bloquear la pantalla.

## Servidor de Ondia opcional

En un ordenador con Python 3.12 abre el [asistente del servidor](servidor/README.md). En macOS usa **Iniciar.command** y en Windows **Iniciar.cmd**. Selecciona una carpeta o escribe 0 si solo quieres usar el servidor para el DJ. Con el móvil en la misma red, escanea el QR con la cámara o introduce en **Fuentes** la dirección y el token del servidor. Este token da acceso a la música y al DJ. Guárdalo en privado.

Se admite el servidor incluido, con HTTP en una red privada de confianza o HTTPS con certificado válido. HTTP transmite la música y el token sin cifrar. Para escuchar desde fuera de casa, usa una VPN a tu red doméstica. La app no copia la música del móvil al servidor.

## Código y compilación

Para generar el motor Rust instala los cuatro destinos y configura el NDK como se indica en la [guía del motor de audio](../engine/README.md). Desde esta carpeta ejecuta `bash ../engine/build-android.sh` antes de abrir el proyecto de Android.

El módulo `app` usa Java, un servicio Android para el audio y una vista WebView con recursos empaquetados. La interfaz no carga JavaScript remoto. La música y la voz usan reproductores independientes. En el modo OpenAI, la generación de guiones usa Responses y la voz usa Realtime con audio PCM a 24 kHz. El teléfono encapsula las intervenciones directas en WAV y el servidor propio responde en MP3.

Desde esta carpeta ejecuta `python3 extras/fetch_sherpa.py` para descargar y comprobar la biblioteca de voz. Si quieres incluir OmniVoice, compila también el [módulo ARM64](extras/omnivoice/README.md) con `bash extras/omnivoice/build.sh` en Linux con NDK r29 antes de construir el APK. El resto de los motores funciona sin ese módulo.

Abre esta carpeta en Android Studio con SDK 36 y JDK 17. El lanzador de Gradle descarga la distribución 8.11.1. El proyecto usa Android Gradle Plugin 8.10.1. Para compilar la versión de desarrollo desde la raíz, ejecuta `sh gradlew :app:assembleDebug` en macOS o Linux, o `gradlew.bat :app:assembleDebug` en Windows. El APK de desarrollo utiliza su propia firma. Para actualizar sobre la instalación entregada, firma una versión de distribución con el almacén privado correspondiente e incrementa `versionCode`.

Para comprobar las carátulas desde esta carpeta, ejecuta `node --test extras/test-sleeves/*.test.cjs`. Las pruebas cubren la posición de cada lado, los cambios de orden, las pistas repetidas y los extremos de la cola.

- [Pruebas del motor](extras/test-dj/README.md)
- [Pruebas de voz directa](extras/test-dj/VOZ-DIRECTA.md)
- [Música original y proceso de síntesis](extras/MUSICA.md)
- [Servidor, pruebas y configuración](servidor/README.md)

La interfaz utiliza DM Sans, distribuida con la licencia SIL Open Font License en `app/src/main/assets/OFL.txt`. El cliente de voz utiliza nv-websocket-client 2.14 de Takahiko Kawasaki, con licencia Apache 2.0 incluida en los recursos. Se incluyen las tres portadas de muestra creadas para este proyecto.


El sintetizador opcional funciona con Sherpa-ONNX 1.12.20. El script de preparación obtiene el AAR oficial para Android. El descompresor bzip2 de Apache Ant se incluye en el código. Los modelos se obtienen desde la app. Las tres muestras de Kokoro se generaron con el modelo completo y se incluyen para comparar los timbres antes de descargarlo. Véanse [créditos, licencias y versiones de las voces](app/src/main/assets/voces/AVISO-voz.txt) y los archivos de licencia del directorio de recursos.

La [guía de diseño](DESIGN.md) indica cómo mantener los controles y la identidad de cada variante.
