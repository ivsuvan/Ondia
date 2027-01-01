# Ondia

Ondia convierte tu colección de música en una emisora de radio. Elige un disco, deja que el DJ monte una tanda o prepara varias horas de música para un viaje. Puedes escuchar tus archivos sin una cuenta de Ondia ni una clave de IA.

## En desarrollo

En [Original](docs/interfaz.md) vuelven a asomar las dos carátulas inclinadas. La de la izquierda muestra el tema anterior y la de la derecha el siguiente. El color de la portada central se extiende por el fondo y se atenúa al llegar a los controles.

En **Surco** el vinilo asoma por la izquierda y la portada ocupa la etiqueta. La cola de Android y Mac permite seguir el recorrido de una canción al moverla, incluso si se repite.

**Android 2.4.11, Mac 2.5.5, Windows 2.4.5 e iOS 2.5.0 en desarrollo** incorporan [cuentas, consumo y variedad del DJ](docs/cuentas.md). Puedes escribir con tu plan de ChatGPT si tienes acceso, o usar Gemini o Grok para el guion y la voz. Cada servicio muestra su forma de conexión. El modo automático ajusta la reutilización de guiones al margen conocido.

El dial se adapta a cada diseño. En el móvil está al alcance del pulgar. En el escritorio puedes seguir usándolo mientras exploras la biblioteca.

- **Música.** Pulsa el contador para alternar entre el tiempo transcurrido y el que queda. Arrastra la aguja para ver a qué instante vas a saltar y suelta para ir allí. Si la forma de onda aún no está disponible, la escala sigue funcionando cuando se conoce la duración.
- **Radio.** El dial reúne tus emisoras de Internet. Los números corresponden a canales de tu lista. Puedes recorrerlos antes de soltar la aguja para cambiar de emisión.
- **Letras.** La traducción aparece debajo de cada verso, en letra más pequeña y entre paréntesis. El idioma se toma de las preferencias de la aplicación o del dispositivo. Puedes ocultarla y volver a mostrarla sin repetir la petición mientras sigas en la misma letra.

El diseño de serie muestra las portadas contiguas de la cola. Surco para iOS usa el motor de scratch de Android. Mac incorpora la recuperación del historial y puede [sincronizar escuchas con iPhone y iPad](docs/copias.md) mediante una carpeta cifrada opcional.

## Descargas publicadas

| Plataforma | Descarga | Requisitos |
|---|---|---|
| Android | **[APK universal 2.4.3](https://github.com/ivsuvan/Ondia/releases/download/v2.4.3/Ondia-2.4.3-universal.apk)** | Android 8 o posterior. ARM y x86, 32 y 64 bits. |
| Windows | **[ZIP portátil 2.4.0](https://github.com/ivsuvan/Ondia/releases/download/v2.4.3/Ondia-2.4.0-Windows-x64.zip)** | Windows x64. Incluye .NET 8. |
| Mac | **[Aplicación 2.4.1](https://github.com/ivsuvan/Ondia/releases/download/v2.4.3/Ondia-Mac-2.4.1-arm64.zip)** | Apple Silicon y macOS 13 o posterior. |
| iPhone y iPad | **[Proyecto de Xcode 2.4.0 beta 1](https://github.com/ivsuvan/Ondia/releases/download/v2.4.3/Ondia-iOS-2.4.0-beta.1-Xcode.zip)** | iOS o iPadOS 17 o posterior. Para compilar, Xcode 26.2 o posterior. |

[Notas de la versión](https://github.com/ivsuvan/Ondia/releases/tag/v2.4.3) · [Sumas SHA-256](https://github.com/ivsuvan/Ondia/releases/download/v2.4.3/SHA256SUMS.txt) · [Versiones anteriores](https://github.com/ivsuvan/Ondia/releases)

## Cambios de la última publicación

En **Android**, abre **Biblioteca → Estadísticas → Wrapped**. Cada una de las cinco historias reproduce ocho segundos de tu música. Verás el título y el artista bajo la tarjeta. Los fragmentos quedan fuera de las estadísticas y puedes compartir la imagen sin el audio. Para conservar tus escuchas, instala el APK sobre la versión anterior. [Guía de Android](Ondia/README.md).

**Windows** se estrena con un reproductor portátil. Extrae el ZIP en una carpeta y abre `Ondia.exe`. Puedes añadir música local, conectar Subsonic, guardar emisoras, ajustar las mezclas y elegir las voces del DJ. El ejecutable carece de firma Authenticode. Esta primera edición está pendiente de pruebas en un PC con Windows. [Funciones y límites de la edición x64](Windows/README.md).

En **Mac** puedes guardar emisoras, consultar tu historial, organizar la biblioteca con etiquetas y pedirle una lista al DJ. La 2.4.1 también importa las copias de iOS. Sustituye la aplicación en la carpeta Aplicaciones. El paquete lleva firma ad hoc y carece de notarización de Apple. [Guía de instalación en Mac](Mac/README.md#primera-escucha).

La beta de **iPhone y iPad** incorpora emisoras, estadísticas, etiquetas, traducción de letras y propinas voluntarias. La descarga contiene el proyecto de Xcode con las bibliotecas de Rust para dispositivo y simulador. Requiere compilar y firmar en un Mac. [Guía de iOS](iOS/README.md) · [Pruebas de la beta](iOS/TestFlight.md).

## Reproducción y mezcla

Android, Windows, macOS e iOS comparten un [motor de audio escrito en Rust](engine/README.md). Analiza el ritmo de cada canción, ajusta las transiciones y el volumen y calcula cuánto tiempo tiene el DJ para presentar el siguiente tema. Funciona en el dispositivo.

![Ondia en un móvil horizontal, un plegable y una tablet](docs/pantallas.png)

## Primera escucha

1. Abre **Biblioteca → Fuentes** en Android o Mac. En iOS empieza por **En el aire**. En Windows ve a **Biblioteca** y arrastra una carpeta de música. Elige archivos o una carpeta, conecta tu servidor Subsonic o enlaza el servidor opcional de Ondia. La dirección del servidor se configura en cada dispositivo.
2. En **Mi DJ** puedes escoger quién escribe el guion, quién lo lee y cuándo interviene. En **Guion** puedes definir el tono y las expresiones que prefieres evitar.
3. En **Personalizar** encontrarás los diseños disponibles en tu plataforma. Puedes cambiar de estilo sin interrumpir la reproducción.

La colección es tuya. Las tres maquetas breves y los fondos instrumentales se generaron para el proyecto. El [código de síntesis](Ondia/extras/MUSICA.md) permite recrearlos. No se distribuye un catálogo de artistas ni hay un servidor musical compartido.

## Qué puedes hacer

- Escuchar archivos locales o música por streaming, con búsqueda, favoritos, listas, cola, letras sincronizadas y control de volumen por canción.
- Medir los BPM a partir del audio, elegir medio tiempo o doble tiempo y ajustar los fundidos. El DJ prepara la voz y puede entrar antes del silencio final.
- Combinar voces locales y proveedores externos, o escuchar solo música. Cada persona aporta sus claves si elige un servicio de pago.
- En Android, preparar sesiones sin conexión por horas, gestionar la caché, enviar audio a Google Cast y escuchar música desde Android Auto. El reproductor se adapta al girar y al abrir un plegable.
- En Mac con Apple Silicon, montar un estudio de voz local y compartirlo con un móvil en la misma red privada.

## DJ universal en Android

A partir de la 2.1.0, reproduce música en otra app del teléfono y entra en **Mi DJ → DJ universal**. Autoriza el acceso a notificaciones de Ondia y selecciona la sesión. Puedes pedir una intervención al instante o dejar que el DJ elija cuándo hablar. El reproductor de origen conserva la lista y sus controles.

Desde la 2.1.1, el DJ se prepara mientras suena la canción. Presenta la siguiente si la app comparte la cola y despide la que suena si la cola es privada. A partir de letras sincronizadas estima el último verso y la entrada del siguiente vocalista. Cuando hay margen, solicita a Android que atenúe la música. Si la voz no cabe, puede pausar la reproducción para terminar la frase.

La respuesta a la atenuación, los controles y los tiempos dependen del reproductor. Consulta los [permisos, límites y opciones de ahorro](Ondia/README.md#dj-universal).

## Google Cast

En Android y Mac puedes elegir **DJ por pistas** antes de seleccionar un altavoz de la misma wifi. Este modo está en pruebas. Para cambiar el modo de una sesión activa, desconecta el receptor, elige otro modo y vuelve a conectar. Ondia recuerda la elección. Mantén el teléfono o el Mac conectado a la red durante la sesión.

| Origen y modo | Qué se escucha en el receptor |
|---|---|
| Android y Mac · Radio (predeterminado) | La sesión continua con las voces del DJ, los fondos y las mezclas que actives. La emisión puede ir unos segundos por detrás. |
| Android y Mac · DJ por pistas | Una pista por cada intervención y otra por cada canción. El receptor controla la posición de cada una. Se omiten los fundidos y los efectos de la mezcla. |
| Android · Solo canción | El archivo original de cada tema, sin la locución ni los efectos de Ondia. |

En **DJ por pistas**, pulsa **Siguiente** durante la locución para escuchar el tema que presenta. Si pides una intervención con **Habla ahora**, la música sigue mientras se prepara la voz y se reanuda en el mismo punto al terminar. Si adelantas a una canción y su intervención aún no está lista, sonará la música directamente. El tiempo de carga y los saltos de posición dependen del receptor, del formato del archivo y del servidor.

## En el coche

Ondia usa la pantalla y los mandos de Android Auto con la sesión multimedia del teléfono. Configura tu música y las preferencias del DJ en el móvil antes de conducir. Para viajar sin cobertura, prepara una sesión sin conexión.

Si instalas el APK directamente y Ondia no aparece, consulta las [instrucciones de Google para probar aplicaciones multimedia en Android Auto](https://developer.android.com/training/cars/testing#unknown-sources).

## Copias de seguridad

Android, Mac e iOS comparten un [formato de copia cifrada](docs/copias.md). Android 2.4.3 y Mac 2.4.1 incluyen el importador de copias de iOS. En Android puedes añadir el historial al exportar. La primera edición de Windows guarda sus datos en el equipo y todavía no importa estas copias.

Busca «copia» en **Ajustes**. En **Copia de seguridad**, elige **Exportar copia** y escribe dos veces una contraseña de ocho caracteres o más. Guarda el archivo `.ondia` y la contraseña por separado. Sin la contraseña no podrás recuperar el contenido. Este archivo contiene credenciales privadas. Mantenlo fuera del repositorio. La aplicación cifra la copia localmente con AES-256-GCM. El límite de cada archivo es de 32 MiB.

En el otro dispositivo, elige **Importar copia**, selecciona el archivo, introduce la contraseña y revisa el resumen antes de confirmar. Importa solo copias de confianza. La restauración sustituye los favoritos, las listas, la cola y la configuración compatible. Incluye las fuentes, las claves de los proveedores, el DJ y las preferencias de reproducción. Los ajustes exclusivos de cada aplicación se recuperan en la misma plataforma.

La copia incluye referencias a las canciones. Vuelve a dar acceso a la música local si cambias de equipo. Los archivos de audio, las sesiones descargadas, las muestras de voz, los modelos y las cachés se quedan en el dispositivo de origen.

## Compilar

Este repositorio reúne los proyectos de iOS, Android, Windows y macOS y un servidor Python opcional. Los comandos de cada apartado parten de la raíz del repositorio. Usa Python 3.10 o posterior para preparar las dependencias. Si descargaste los archivos desde GitHub, puedes ejecutar los scripts con `bash` y el lanzador de Gradle con `sh gradlew` aunque el archivo no tenga permiso de ejecución.

### iPhone y iPad

En un Mac con Xcode 26.2 o posterior, ejecuta `bash Preparar-Ondia.command` o abre **iOS/Ondia.xcodeproj**. Elige **Ondia** y un simulador. Se incluyen las bibliotecas de Rust para dispositivo y simulador. CarPlay tiene un esquema propio. Consulta la [guía de compilación y firma](iOS/README.md) y el [proceso de envío a TestFlight](iOS/README.md#primera-subida-a-testflight).

### Android 8 o posterior

Necesitas JDK 17, el SDK de Android 36, Rust 1.90 y el NDK r28c. Indica su directorio en `ANDROID_NDK_HOME`. Los comandos descargan el AAR de Sherpa con verificación de integridad y generan un APK de desarrollo.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
bash engine/build-android.sh
cd Ondia
python3 extras/fetch_sherpa.py
sh gradlew :app:assembleDebug
```

El script del motor admite macOS y Linux. Para compilar la app en Windows copia primero las bibliotecas generadas a las carpetas correspondientes de `jniLibs` y usa `py` y `gradlew.bat`. El APK se genera en `Ondia/app/build/outputs/apk/debug/`. La compilación normal permite usar la voz del sistema, Piper, Kokoro y los proveedores configurados. Para añadir el módulo **OmniVoice** de ARM64, sigue la [guía del motor](Ondia/extras/omnivoice/README.md) antes de compilar el APK. Los pesos se descargan por separado y su licencia limita su uso a fines no comerciales.

[Manual de Android](Ondia/README.md) · [Pruebas del motor](Ondia/extras/test-dj/README.md) · [Diseño](Ondia/DESIGN.md)

### Mac con Apple Silicon

Usa Node.js 24 con npm y las herramientas indicadas en la [guía de empaquetado](Mac/build/LEEME.md). El paquete de desarrollo usa firma ad hoc. El motor local de síntesis requiere macOS 14 o posterior.

```sh
rustup target add wasm32-unknown-unknown
bash engine/build-mac.sh
cd Mac
npm ci --omit=dev
python3 model-runtime/fetch.py
npm test
python3 build/package.py
```

[Manual de Mac](Mac/README.md) · [Estudio de voces](Mac/studio/README.md)

### Windows x64

Consulta los [requisitos de compilación](Windows/README.md#compilación). Desde la carpeta `Windows`, ejecuta `./build.ps1` con PowerShell 7 en Windows o `bash build-linux.sh` en Linux. Ambos scripts compilan la biblioteca nativa de Rust y generan el paquete portátil en `Windows/bin/portable`.

### Servidor opcional para la red local

```sh
cd Ondia/servidor
python3 iniciar.py
```

El [asistente](Ondia/servidor/README.md) permite elegir una carpeta de música y genera un enlace de emparejamiento. Resérvalo para una red de confianza. Si ya usas un servidor compatible con Subsonic puedes conectarte directamente desde las aplicaciones.

## Privacidad y licencias

Usa archivos que tengas derecho a reproducir y grabaciones de voz propias o autorizadas. La búsqueda de letras en línea puede enviar el título y el artista a los servicios de letras. Los proveedores de guion o voz reciben el texto y los datos necesarios para la función elegida. Puedes desactivar la búsqueda en línea y elegir guion y voz locales.

Consulta [componentes y condiciones de uso](THIRD_PARTY.md) antes de redistribuir un paquete. Las integraciones con servicios externos son opcionales y se rigen por sus propias condiciones.

Para revisar los archivos que vas a compartir, ejecuta `python3 tools/check_release.py` desde la raíz después de preparar los cambios en Git. Comprueba las huellas de los 25 archivos de audio de fábrica de los tres clientes y detecta algunos patrones de credenciales. Revisa también el contenido de los cambios antes de publicarlos.

## Licencia del proyecto

El código propio de Ondia se distribuye bajo la [Licencia Pública General de GNU, versión 3](LICENSE) (GPL-3.0-only). Puedes estudiarlo, modificarlo y redistribuirlo conforme a esa licencia. Se entrega sin garantía. Las licencias de las dependencias, los recursos de terceros y los modelos se detallan por separado en [THIRD_PARTY.md](THIRD_PARTY.md).
