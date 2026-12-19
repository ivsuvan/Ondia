# Servidor para Ondia 1.6

El servidor es opcional. Permite escuchar tu colección del ordenador en Android, consultar las letras que guardas junto a los discos y gestionar desde el ordenador la clave de OpenAI. Si tienes toda la música en el móvil, puedes usar las voces de Android, descargar Piper o Kokoro, o conectar directamente con OpenAI.

## Actualizar desde una versión anterior

1. Detén el servidor anterior con **Ctrl+C**. Extrae el servidor de la 1.6 en una carpeta nueva. Deja los archivos de música donde están.
2. Inicia el servidor nuevo con la misma cuenta del ordenador, la misma carpeta de música y el mismo puerto. El código de enlace se conserva en `.ondia/token`, dentro de tu carpeta de usuario. Si cambió la dirección del equipo o el código, vuelve a enlazar el móvil.
3. En Ondia 1.6 para Android pulsa **Fuentes → Servidor de Ondia → Actualizar biblioteca**. Para leer las letras del ordenador y aplicar los nuevos controles de OpenAI a través del servidor necesitas como mínimo la 1.5 en ambos equipos.

## Puesta en marcha

1. Instala [Python](https://www.python.org/downloads/) 3.10 o posterior si hace falta. Se recomienda Python 3.12. Extrae el ZIP en una carpeta donde puedas escribir.
2. En macOS abre `Iniciar.command`. También puedes abrir Terminal en esta carpeta y ejecutar `python3 iniciar.py`. En Windows abre `Iniciar.cmd` o usa `py iniciar.py`. En Linux ejecuta `python3 iniciar.py`. El primer arranque crea un entorno aislado en `.venv` y descarga las dependencias.
3. Pulsa Intro para elegir una carpeta de música. También puedes escribir su ruta. Si solo quieres añadir voces a la música del móvil, escribe **0** y pulsa Intro.
4. Si quieres usar OpenAI, pega tu [clave de la API](https://platform.openai.com/api-keys) en la terminal. Permanecerá oculta. Pulsa Intro sin escribir nada para prescindir de OpenAI. Si ya definiste `OPENAI_API_KEY`, el asistente te preguntará si quieres usarla.
5. Conecta el móvil y el ordenador a tu red privada. Si el cortafuegos pregunta, permite el acceso solo desde esa red. Espera al recuento de pistas. Escanea el QR con la cámara del móvil y comprueba la dirección antes de aceptar en Ondia. Si el lector no abre la app, copia en el apartado del servidor la dirección completa y el token que aparecen en la terminal.
6. Si activaste OpenAI en el ordenador, abre **Mi DJ → Voz del DJ → OpenAI → Activar a través del servidor** en el móvil. Si la opción no aparece, comprueba que la terminal indica «DJ de OpenAI configurado» y pulsa **Actualizar biblioteca**. Al cambiar de servidor, vuelve a elegir el motor de voz.

El ordenador debe estar encendido, sin reposo y con el servidor en marcha. Para detenerlo, pulsa **Ctrl+C**. Si cambias la carpeta, vuelve a iniciar el servidor y sincroniza la biblioteca en el móvil.

## Música y carátulas

El servidor recorre las subcarpetas y omite los enlaces simbólicos y los nombres que empiezan por punto. Admite MP3, M4A, AAC, FLAC, OGG, OGA, Opus y WAV. Envía el archivo original por partes, sin convertirlo. La compatibilidad con el códec y el perfil de audio depende del móvil.

Ondia lee las etiquetas de artista, título, álbum, género y número de pista. Si falta el título, usa el nombre del archivo sin la extensión. Si hay varios géneros, conserva las etiquetas distintas separadas por punto y coma. Interpreta códigos numéricos de género ID3 y números de pista como `03/12`. Una pista sin datos de género o de orden llega al móvil con `genre` vacío o `trackNumber` a cero.

La app organiza las **tandas** y procura alternar intérpretes. Puede completar el género de un tema cuando coinciden las etiquetas de otras pistas del mismo artista y disco. Los temas que no encuentran una categoría compatible pueden terminar en una mezcla libre. El servidor solo lee metadatos, deja intactos los originales y no calcula el pulso del audio en streaming. Para mejorar la clasificación, revisa las etiquetas de tu música y actualiza la biblioteca.

Para las carátulas, primero busca una imagen incrustada. En su defecto, usa una imagen de la carpeta llamada `cover`, `folder`, `front` o `portada`, con extensión JPG, JPEG, PNG o WebP. Entrega una copia JPEG de hasta 960 píxeles de lado.

Cada vez que el móvil solicita el catálogo, el servidor comprueba los cambios, con un intervalo mínimo de cinco segundos. Para colecciones muy grandes, elige primero una subcarpeta. El cliente admite hasta 20 MiB de catálogo JSON, sin contar las carátulas ni la música.

## Letras de tu colección

1. Guarda la letra en la misma carpeta que el audio y con el mismo nombre hasta la última extensión. Para `03. A media luz.flac`, usa `03. A media luz.lrc` o `03. A media luz.txt`. Respeta mayúsculas, tildes y espacios en el nombre. Si hay ambos archivos, Ondia da prioridad al LRC.
2. Espera al menos cinco segundos desde la última actualización y pulsa **Fuentes → Servidor de Ondia → Actualizar biblioteca** en el móvil. Repite este paso si sustituyes o editas el archivo.
3. Reproduce el tema y toca **Letra** en la carátula de **Radio**. Las marcas de tiempo del LRC hacen que se ilumine el verso que suena. Toca una línea para ir a ese punto o usa **Ajustar sincronización** para adelantar o retrasar la letra en pasos de medio segundo.
4. Si tienes un TXT sin tiempos, coloca un verso por línea. En el móvil elige **Sincronizar**, toca **Marcar** al empezar cada verso y pulsa **Guardar**. La copia se queda en el móvil y tiene prioridad sobre la del servidor. Para recuperar la original, abre **Opciones de letra → Quitar letra guardada → Quitar copia**.

Este sería un archivo LRC de dos líneas. Los números indican minutos, segundos y centésimas.

```text
[00:08.20]La calle huele a lluvia
[00:11.75]y aún no ha amanecido
```

Usa UTF-8 con o sin marca inicial, o UTF-16 con marca inicial. El límite es de 512 KiB tanto en el archivo original como después de convertirlo a UTF-8. Se descartan archivos vacíos, binarios con caracteres nulos, enlaces simbólicos y archivos con varios enlaces duros. Para las pistas del servidor, Ondia busca la letra en estos archivos adjuntos. Si el tema solo la lleva incrustada, puedes extraerla a un LRC o TXT.

**Revisa los archivos TXT que compartes.** Un documento con el mismo nombre que una canción podría enviarse al móvil como letra. El catálogo incluye una ruta de consulta por identificador, sin el contenido ni la ruta del ordenador. El móvil solicita la letra por separado a `/v1/lyrics/{sid}` con el mismo token que protege la música. El servidor comprueba que ambos archivos coinciden con la última lectura del catálogo.

Consultar una letra del servidor funciona sin OpenAI. El móvil puede buscar y guardar letras en segundo plano, también para las canciones que se escuchan por streaming. En **Ajustes → Letras sin conexión** puedes elegir **Siempre**, **Solo wifi** o **Nunca**. Ondia 1.6 consulta LRCLIB, Unison y lyrics.ovh con título y artista, y para las dos primeras fuentes, cuando procede, álbum y duración. La música y el token del servidor quedan fuera de esas solicitudes.

Para escuchar música puedes seguir usando el servidor 1.5. Si el servidor prepara tus guiones con OpenAI y quieres que tenga en cuenta la descripción libre del DJ, actualiza el servidor con el de este proyecto. ElevenLabs directo y Magnific se configuran por separado en **Ajustes → Claves de API** en Android. El modo de OpenAI del servidor mantiene su clave en el ordenador.

## Personalidad y voz

En **Mi DJ → Voz del DJ**, toca la voz seleccionada para elegir entre diez perfiles de OpenAI. Cada perfil tiene indicaciones propias de escritura, timbre y fraseo. Para comparar, deja fijos el acento y los demás ajustes, elige un perfil y toca **Probar voz**. Todas las voces leen la misma frase, «Llevo desde las once con esta canción en la cabeza. A ver cuánto te dura a ti». Cada prueba consume saldo de la API.

| Voz | Interpretación que pide Ondia |
| --- | --- |
| Marin | Cercana, con un inciso en voz baja |
| Cedar | Grave y reposada, con pausas entre ideas |
| Coral | Luminosa, con un cambio de entonación al llegar al detalle |
| Alloy | Sobria y precisa, con poco énfasis |
| Ash | Íntima, con un punto de aspereza |
| Ballad | Narrativa, con frases largas y un cierre suave |
| Echo | Ágil, con frases cortas enlazadas |
| Sage | Suave y fluida |
| Shimmer | Chispeante, con cambios de ritmo |
| Verse | Irónica, con un remate seco |

El **acento** inicial es castellano peninsular, con distinción entre la ese y la zeta. También puedes probar andaluz suave, canario suave o acento libre en español. El modelo recibe indicaciones de pronunciación e interpretación. El resultado puede variar entre intervenciones, especialmente en nombres extranjeros.

**Expresividad** regula la intención de la lectura. Puedes elegir **Contenida**, **Natural** o **Marcada**. La **velocidad de voz** va del 85 al 115 % y se aplica solo al DJ. Prueba Marin al 100 % con expresividad natural para una charla cercana o Cedar al 95 % con expresividad contenida para una sesión nocturna.

En **Mi DJ** puedes orientar el guion y la interpretación sin cambiar de voz. El campo libre de personalidad admite hasta 1.200 caracteres. Puedes escribir «Habla de tú a tú. Sin bromas. Cuando tengas alguna curiosidad, cuéntala». Al encargar el guion al servidor, este recibe la nota y la incorpora al contexto del guionista. Se excluye de las búsquedas web, las pruebas de voz y las instrucciones de síntesis. No incluyas datos privados ni claves.

Para descartar una expresión, escríbela entre comillas, por ejemplo, **Evita decir «menudo temazo»**. Antes de pedir la voz, el servidor comprueba esas exclusiones y busca arranques, frases y remates ya utilizados en las seis últimas intervenciones disponibles. Distingue las etiquetas musicales del comentario. Si descarta el guion, puede presentar brevemente el título y el artista con la misma voz, sin volver a pedir texto. Las búsquedas mantienen el requisito de aportar una fuente válida.

Si dejas el campo libre vacío, el servidor emplea el perfil elegido.

- **Cómplice** deja caer guiños de conversación.
- **Canalla** juega con el humor seco y las manías musicales.
- **Melómano** busca pequeñas coincidencias y detalles del disco.
- **Sereno** deja más espacio a la música.

Para abrir una tanda, el DJ puede recoger una palabra de la canción anterior o presentar el primer tema con un detalle propio. El recuento de canciones es opcional. Para las tandas por ritmo, el móvil comunica una categoría aproximada de pulso. El servidor evita deducir de ella un género o una cifra de pulsaciones por minuto. En una búsqueda web, la personalidad se aplica al leer el resultado y la consulta conserva solo los datos musicales.

### Cuánto dura cada intervención

El móvil decide cuánto espacio darle al comentario según lo que ya ha sonado y tus preferencias. Al preparar la voz con OpenAI, el servidor adapta el guion y su interpretación. Las entradas breves pueden ser una réplica de tres a nueve palabras. Un enlace normal tiene entre doce y veintinueve palabras. Cuando merece la pena detenerse en una historia o en una observación, el DJ puede extenderse entre treinta y ocho y sesenta palabras. La duración real depende de la voz y de las pausas.

El servidor pide una intervención completa de la extensión elegida. Si el guion excede los límites o repite una intervención reciente, se descarta antes de generar la voz. En estos casos Ondia puede utilizar el guion local. Una locución más larga puede aumentar el consumo de la API.

El móvil revisa hasta doce pistas de la cola y prepara una intervención en segundo plano. Puedes ver su estado en **Mi DJ → Cuándo interviene**. Si avanzas antes de que esté lista o deja de corresponder a esa transición, el DJ deja pasar el tema. En una petición manual con **Habla ahora**, la música sigue mientras se prepara la voz y se pausa al hablar.

## Privacidad y coste

El DJ de OpenAI usa **voces generadas por IA**. La API se factura por uso. Las pruebas de voz y las intervenciones preparadas por adelantado también pueden consumir saldo, incluso si luego saltas la canción. La búsqueda web puede añadir un coste. Consulta las [tarifas vigentes](https://developers.openai.com/api/docs/pricing) y el [consumo de tu proyecto](https://platform.openai.com/usage).

El servidor recibe del móvil el contexto de la intervención. El contenido que pasa a OpenAI depende de la ocasión.

| Intervención | Información que envía el servidor a OpenAI |
| --- | --- |
| Prueba de voz | Frase común de prueba, voz, modelo, velocidad e indicaciones de interpretación. |
| Guion habitual | Títulos, artistas y álbumes de hasta tres canciones, franja del día, recuento de pistas, personalidad, estilo, tipo, extensión y momento de la intervención, consigna editorial y hasta seis intervenciones recientes. Puede incluir los nombres del oyente y la emisora, un apunte de la app o los datos de la tanda. |
| Búsqueda opcional | Solo el título, artista y álbum de la canción en cuestión junto con instrucciones de redacción y extensión. El nombre del oyente, la emisora y el historial quedan fuera de esta consulta. |
| Lectura | Texto del guion, voz, modelo, velocidad e indicaciones de interpretación, incluido el acento. |

La música, las letras y las carátulas quedan fuera de estas peticiones. Ten en cuenta que los títulos pueden proceder de los nombres de archivo. Si has usado datos personales en ellos o en las etiquetas, revisa esos campos antes de activar las funciones en línea.

### Historias con fuente

Si la app tiene un apunte documentado del tema o del intérprete, el DJ puede contarlo sin buscar en internet. Con la opción de investigación activada en el móvil, también puede encargar **una búsqueda web** para una intervención de tipo historia. La [búsqueda de OpenAI](https://developers.openai.com/api/docs/guides/tools-web-search) forma parte de la misma petición que genera el guion. Las pruebas de voz, los chistes y las presentaciones de tandas nunca activan esta herramienta.

El servidor exige una cita HTTPS asociada al guion y remite al móvil su título y enlace. El locutor omite las marcas de cita. Puedes abrir el enlace en la app para contrastar la historia. Una cita por sí sola no garantiza la exactitud del relato. Si falta una fuente válida, el servidor descarta el guion antes de pedir la voz y la app puede recurrir al DJ local. La búsqueda ya realizada puede generar coste. El servidor no la repite.

### Cómo se prepara la voz

El guion se genera con `gpt-5.4-mini` mediante [Responses](https://developers.openai.com/api/reference/resources/responses/methods/create), con `store` desactivado. Cada lectura usa una sesión de [Realtime](https://developers.openai.com/api/docs/guides/realtime-conversations). El ajuste **Modelo de voz** ofrece [Realtime 2.1 mini](https://developers.openai.com/api/docs/models/gpt-realtime-2.1-mini) por defecto y [Realtime 2.1](https://developers.openai.com/api/docs/models/gpt-realtime-2.1) si quieres comparar con el modelo completo, que puede consumir más saldo.

El servidor compara la transcripción con el guion y descarta el audio que se desvía o supera el tiempo permitido. A velocidad normal el límite es de 32 segundos para las intervenciones a partir de 38 palabras y de 20 para las demás. Si bajas la velocidad, el margen aumenta proporcionalmente. El servidor convierte la voz aceptada a MP3 en memoria. Este filtro puede pasar por alto errores de pronunciación.

Puedes fijar modelos compatibles con las variables de entorno `ONDIA_TEXT_MODEL` y `ONDIA_VOICE_MODEL`. **Si fijas el modelo de voz en el servidor, prevalece sobre la elección del móvil.** Para volver a decidir desde la app, elimina esa variable y reinicia el servidor. Para las historias en línea, el modelo de texto debe admitir `web_search`, la elección obligatoria de herramienta y el límite de una llamada por respuesta.

Si eliges **Activar a través del servidor**, el asistente pasa la clave al servidor mediante una variable de entorno de la sesión. El servidor la usa para autenticarse ante OpenAI y el móvil no la recibe. El **token de Ondia** se guarda en el archivo `.ondia/token` de tu carpeta de usuario. Quien tenga el QR o el token y acceso al servidor podrá escuchar tu música, consultar las letras y usar tu cuota del DJ. Usa un lector de confianza y mantén ambos en privado.

## Red y ajustes avanzados

Por defecto el puerto es **8787** y el servidor acepta conexiones de redes privadas. HTTP transmite la música, las letras, el token y los metadatos sin cifrar. Úsalo solo en una red privada de confianza. Para escuchar desde fuera de casa, usa tu VPN con acceso a la red doméstica. Evita abrir puertos en el router.

Si el QR indica una IP incorrecta porque tienes varias redes, escribe en el móvil la IP privada del ordenador en tu Wi-Fi, por ejemplo `http://192.168.1.25:8787`. También puedes iniciar el asistente con una IP de escucha concreta.

```sh
python3 iniciar.py "/ruta/a/Música" --host 192.168.1.25 --port 8787
```

Para usar HTTPS, necesitas un certificado aceptado por Android y un nombre de dominio que resuelva la dirección privada del ordenador. Ejemplo para un dominio propio y certificados PEM.

```sh
python3 iniciar.py "/ruta/a/Música" --nombre musica.tudominio.es --cert cadena.pem --key privada.pem
```

Otras opciones disponibles en el asistente o en el servidor directo son `--sin-qr` para ocultar el QR, `--nuevo-token` para revocar los emparejamientos y `--limite 20` para permitir hasta veinte peticiones del DJ en la última hora. Por defecto se permiten cuarenta. El contador incluye las pruebas y las peticiones admitidas que después fallan. Se comparte entre los móviles conectados y se reinicia al cerrar el proceso. Una petición puede incluir texto, búsqueda y voz, por lo que este límite no equivale a un presupuesto en euros.

### Instalación manual

Si prefieres gestionar el entorno o ejecutar el servidor sin el asistente, abre una terminal en esta carpeta. El servidor directo usa la variable de entorno `OPENAI_API_KEY` si está definida. Para activar solo el DJ puedes omitir el argumento de la carpeta de música.

**macOS y Linux**

```sh
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python ondia.py "$HOME/Music"
```

**Windows PowerShell**

```powershell
py -3 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe ondia.py "$HOME\Music"
```

Para ejecutar las pruebas locales, usa el intérprete de ese entorno con `-m unittest -v`. Generan audio de prueba y comprueban etiquetas, carátulas, acceso por rangos, detección de letras y autorización. Simulan las respuestas de OpenAI sin gastar saldo. Incluyen las cuatro personalidades, las 120 combinaciones de voz, acento y expresividad, la velocidad, la selección de modelo, la privacidad, las citas inválidas y los límites de voz.
