# Ondia para Windows · 2.4.5

Versión de escritorio para Windows x64, con ventanas WPF y el motor de audio de Ondia compilado como DLL de Rust. El ejecutable autocontenido incorpora .NET 8. Para abrirlo, extrae el ZIP y ejecuta Ondia.exe. La aplicación no lleva firma Authenticode.

## El reproductor y sus once diseños

En **Original** asoman detrás de la portada central las carátulas inclinadas del tema anterior y del siguiente. Púlsalas para ir a esa posición de la cola, también con el orden aleatorio activo. En **Original** y **Prisma**, la fila **Después** abre la cola. Desaparece al terminar la lista o si estás repitiendo el mismo tema.

La luz que rodea la portada se calcula a partir de sus lados izquierdo y derecho. Sus colores son más visibles en **Original** y **Prisma**. Ondia reduce la intensidad en las ediciones claras y prescinde del efecto en alto contraste, en las emisoras y cuando falta la imagen.

En **Personalizar** encontrarás tres ediciones nuevas. **Prisma** amplía la imagen hasta los bordes de la zona de portada. **Pulso** presenta el disco como un cartel con el número de pista. **Cinta** sitúa la portada en la etiqueta de un casete.

Al escuchar música de Subsonic, Ondia puede guardar también las carátulas de las canciones vecinas en Original y de la próxima en Prisma. Si falta alguna, el reproductor omite esa imagen.

## El dial del reproductor

Pulsa el reloj para alternar entre el tiempo transcurrido y el que queda. Arrastra la aguja para ver una posición y suelta para ir al instante elegido. Pulsa Esc para cancelar. También puedes usar las flechas del teclado. El dial ocupa todo el ancho del reproductor y se adapta a cada edición, desde la onda redondeada de Original hasta los segmentos de Winamp. La rueda de iPod Classic sigue disponible.

La onda se calcula en segundo plano a partir de la energía del archivo local completo. Si el códec no permite analizarlo, si falta el análisis o si se reproduce desde Subsonic, el dial muestra la escala temporal sin inventar niveles.

En **Radio**, el número grande es la posición de la emisora en tu dial, ordenado por nombre. Los números corresponden a tus favoritas y recientes. La última escucha no modifica el orden del dial. Si hay varias, toca una marca o arrastra y suelta para cambiar. Las teclas anterior y siguiente recorren esa misma selección. Si mezclas canciones y emisoras en la cola, esas teclas siguen el orden de la cola y el dial solo cambia la emisora que estás escuchando. El botón de sonido abre la configuración de audio de Windows.

## Letras bilingües

En **Letra**, pulsa **Traducir**. Ondia elige el idioma de la interfaz de Windows, incluido el idioma regional, y pide confirmación antes de enviar el texto al guionista de **Mi DJ**. Una canción larga puede necesitar varias peticiones. El texto enviado excluye los tiempos del LRC.

Cada verso sigue en su idioma original. Debajo aparece su traducción en letra pequeña y entre paréntesis. Si ambos textos coinciden o la línea está vacía, se omite la anotación. En letras sincronizadas, pulsa el original o la traducción para saltar a ese punto.

Puedes alternar **Ocultar traducción** y **Mostrar traducción** sin nuevas peticiones mientras sigas en la letra de ese tema. Las traducciones viven solo en esa vista. Al salir, sustituir la letra o cambiar de canción, se cancela cualquier solicitud en curso. Los archivos originales permanecen intactos.

## Primeros pasos

- En **Biblioteca**, arrastra archivos o carpetas, pulsa Añadir música o usa Ctrl + O. La app indexa tus archivos y guarda una copia de las carátulas. Los originales se quedan en su ubicación.
- En **Conexión**, escribe la URL HTTPS completa de Subsonic, incluido el puerto si procede, el usuario y la contraseña. Esta versión consulta search3 con paginación y reproduce mediante stream. Usa una conexión directa sin redirecciones en las consultas de la biblioteca.
- En **Radio**, busca emisoras mediante Radio Browser o guarda un enlace HTTPS directo al audio. Las favoritas y las escuchas quedan en el equipo. La radio en directo omite el DJ y la mezcla entre temas.
- En **Mezcla**, elige una transición de 0, 4, 8, 12 o 16 segundos y activa la nivelación. El motor analiza los primeros 30 segundos de cada archivo local al prepararlo. Para las fuentes remotas aprovecha los BPM disponibles en los metadatos. Cuando falta un pulso fiable aplica un fundido.
- En **Mi DJ**, conecta las cuentas que quieras usar, elige la frecuencia, el guionista y la voz y pulsa **Guardar DJ**. La app prepara la locución en segundo plano e intenta lanzarla sobre los últimos 4,5 segundos del tema. Si la voz aún no está lista, continúa la música.
- En **Listas**, importa M3U de archivos ya indexados o pide una selección al modelo de guion. Desde el menú de cada tema puedes añadirlo a una lista, moverlo en la cola y editar sus etiquetas.
- En **Letra**, lee el texto incrustado, abre archivos LRC o TXT o deja un LRC con el nombre de la canción en la misma carpeta. Pulsa una línea con tiempo para ir a ese punto.
- En **Estadísticas**, consulta el historial y abre Wrapped para recorrer tarjetas. Se reproducirá música de tu biblioteca durante la historia. Las imágenes se exportan como PNG sin audio.
- En **Personalizar**, elige entre once diseños. En Surco, el vinilo sale por el margen izquierdo del reproductor y lleva la carátula en la etiqueta circular. La aguja sigue la canción y muestra la posición mientras buscas en la pista. En iPod Classic, gira la rueda del ratón sobre el control circular para buscar en la canción.
- Abre **Mi DJ** desde la barra lateral. Debajo del reproductor quedan los accesos a **Letra** y **Mezcla**.

## Cuentas, guion y voz

En **Mi DJ → Cuentas y uso** selecciona el proveedor y pulsa **Gestionar cuenta y límites**. Al volver a **Mi DJ**, puedes combinar un guionista con una voz de otro servicio. Puedes dejar el guion en **Local** y la voz en **Windows** para trabajar sin conexión.

| Acceso | Guion, listas y traducción | Voz |
| --- | --- | --- |
| ChatGPT | Modelos habilitados en el plan de la cuenta | Elige otro proveedor |
| Gemini | Gemini 3.8 Flash, modelo editable | Gemini 3.8 Flash TTS, 30 voces |
| Grok | Grok 4.7, modelo editable | Grok TTS en español de España, 28 voces iniciales y catálogo actualizable |
| OpenAI con clave de API | Chat Completions | Realtime 2.1 mini, 10 voces |
| ElevenLabs | Elige otro proveedor | Catálogo de la cuenta o ID de voz |
| Servicio compatible | URL HTTPS de Chat Completions | Elige otro proveedor |

- **ChatGPT**. Pulsa **Continuar con ChatGPT** y concede el permiso en tu navegador. Debes tener acceso al uso del plan desde aplicaciones externas. Si hay varias cuentas o espacios, elige el registro que corresponda. Se comprueba la identidad antes de cambiar de cuenta. El selector muestra los modelos visibles de la cuenta. Gestiona los límites desde [Uso de ChatGPT](https://chatgpt.com/settings/usage).
- **Gemini**. Puedes guardar una [clave de Gemini](https://aistudio.google.com/apikey) o iniciar sesión con Google. Para esto último necesitas un proyecto propio con la API habilitada, [un cliente OAuth de escritorio](https://console.cloud.google.com/auth/clients), su secreto si corresponde y el ID del proyecto. Revisa el acceso a Cloud antes de autorizarlo. Si guardas una clave, Ondia usará esa vía hasta que vuelvas a elegir tu sesión de Google.
- **Grok**. Crea una clave en la [consola de xAI](https://console.x.ai). Puedes volver a consultar las voces desde el panel de Grok. Las API de Grok y Gemini utilizan cuotas independientes de las suscripciones de consumo.
- **OpenAI**. La [clave de API](https://platform.openai.com/api-keys) se factura aparte de ChatGPT. Puedes mantener una clave distinta para la locución.
- **ElevenLabs**. Comprueba el acceso para cargar las voces. Si la clave carece de permiso para consultarlas, también puedes introducir el identificador de voz.

**Comprobar acceso** consulta el catálogo. La capacidad de generar texto o audio depende del modelo, el proyecto, los permisos y la cuota. **Probar voz** usa una frase breve y puede tener coste. Todas las locuciones son sintéticas.

## Variedad y límites

- **Automática** usa el margen más bajo entre el tope diario local y la lectura reciente de peticiones del proveedor. Elige Ahorro cuando quedan dos solicitudes o menos o hasta el 20 %, y Máxima variedad por encima del 60 %. Para el resto o si no se conoce el margen elige Equilibrada. En local aprovecha toda la variedad.
- **Ahorro** reutiliza una presentación de la misma canción y alterna con frases locales para evitar repetir el último guion.
- **Equilibrada** alterna presentaciones guardadas y nuevas, y evita las tres últimas.
- **Máxima variedad** omite las presentaciones guardadas y pide cambiar las ocho últimas. Si el proveedor repite una intervención, Ondia elige una frase local sin hacer una segunda llamada.

Ondia conserva hasta 160 guiones reutilizables en el equipo. Puedes borrarlos desde **Mi DJ**. Cambiar la personalidad, el modelo o el servicio evita reutilizar las presentaciones previas. Una voz externa puede consumir cuota en cada intervención, aunque se reutilice el texto.

Los contadores de hoy incluyen los intentos de generación, los textos y voces recibidos, los errores, los caracteres locutados y los tokens que comunica cada servicio. El límite de Ondia se aplica por proveedor y equipo. Se reinicia a medianoche. Pon 0 para desactivarlo. Los saldos de terceros muestran su hora de lectura cuando hay datos. Ante un error de cuota se pausa el proveedor, se respeta el tiempo de espera que comunique y puedes reanudarlo desde su panel tras revisar el consumo. Si falta cuota para el guion, se pueden usar presentaciones locales. Si falla la voz, continúa la música.

## Datos y servicios

Ondia conserva la biblioteca, la posición y las preferencias en `%LOCALAPPDATA%\Ondia`. Las claves y la contraseña de Subsonic se protegen mediante DPAPI para el usuario actual de Windows. Los nombres, las rutas, las URL de radio, los metadatos, las letras y las estadísticas se guardan en local. Evita pegar credenciales en las URL.

El guion admite un endpoint HTTPS compatible con Chat Completions. Sin configurarlo, las presentaciones utilizan frases breves locales. Con guion externo se envían los metadatos de los temas y las instrucciones de personalidad. Las solicitudes de listas usan una muestra de hasta 450 temas. Traducir envía la letra al proveedor de guion tras confirmar. La síntesis externa recibe el texto de la intervención y las instrucciones de voz. Los servicios externos pueden tener un coste.

Al actualizar se conservan las claves anteriores, la URL del proveedor compatible y las preferencias de voz admitidas. Las claves de API están protegidas por DPAPI en la configuración. Las sesiones de navegador se guardan por separado en archivos protegidos para este usuario de Windows, fuera de la biblioteca. El acceso utiliza el navegador del sistema y una devolución temporal a 127.0.0.1. **Cerrar sesión** intenta revocar el permiso remoto y elimina los tokens locales. Si no se confirma la revocación, revisa las aplicaciones conectadas en el proveedor. El registro del cliente permite volver a iniciar sesión con la misma cuenta.

## Alcance y verificación

La interfaz y la reproducción utilizan componentes de Windows. Los formatos dependen de los códecs multimedia instalados. Las ediciones N requieren los componentes multimedia de Windows. Las URL de emisoras deben ser flujos de audio compatibles. Esta edición carece de Google Cast, DJ universal, descargas por horas y restauración de copias de otras plataformas. La base de datos del móvil no se comparte automáticamente.

La compilación de distribución se hizo en Linux para Windows x64. La 2.4.5 conserva el motor nativo de la 2.4.4. Se verificaron sus fuentes y el binario incorporado en el ejecutable. Las pruebas comprueban la iluminación con muestras de color, grises y transparencias, así como el margen de las carátulas inclinadas. Las pruebas de Surco cubren la geometría del plato y el recorrido de la aguja en cinco tamaños. Las pruebas de cuentas y generación usan respuestas simuladas. El inicio de sesión real, la reproducción, la interfaz y las voces aún necesitan validación en Windows.

## Compilación

Conserva el directorio `engine` como hermano de `Windows`. Los módulos utilizados son `audio.rs`, `beat.rs` y `mix.rs`. El icono procede de los recursos de Ondia.

En Windows x64, usa PowerShell 7, .NET SDK 8.0.428, Rust estable y las herramientas de compilación de C++ de Visual Studio con el destino x86_64-pc-windows-msvc.

```powershell
cd Windows
./build.ps1
```

En Linux x64, instala el mismo SDK de .NET, Rust con el destino `x86_64-pc-windows-gnu` y el enlazador `x86_64-w64-mingw32-gcc`. El motor reutilizado se compiló con Rust 1.101.0 y MinGW-w64. La restauración de NuGet está fijada por el archivo de bloqueo.

```sh
cd Windows
./build-linux.sh
```

Para comprobar las cuentas, los límites, la rotación de guiones, el dial, la señal de audio, las emisoras, las portadas vecinas y las letras bilingües, ejecuta `dotnet run --project Tests/LyricsTests.csproj` desde Windows/ con el SDK indicado. Las pruebas utilizan un guionista simulado y datos ficticios.

Los scripts ejecutan las pruebas del motor y generan el paquete en `bin/portable`. Los requisitos de compilación se limitan a quien quiera modificar el código.

## Licencias

El código propio se distribuye bajo GPLv3. El ZIP de distribución incluye las fuentes de esta edición y avisos de terceros. Se utilizan [TagLibSharp 2.3.0](https://github.com/mono/taglib-sharp) bajo LGPL 2.1, [NAudio 2.2.1](https://github.com/naudio/NAudio) bajo MIT, .NET y System.Speech de Microsoft, y la biblioteca estándar de Rust. Para enlazar una versión modificada de TagLibSharp, sustituye la referencia en Ondia.csproj y actualiza el archivo de bloqueo con `dotnet restore --force-evaluate` antes de volver a compilar.
