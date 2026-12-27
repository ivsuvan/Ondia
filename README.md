# Ondia

Ondia convierte tu colección de música en una emisora de radio. Elige un disco, deja que el DJ monte una tanda o prepara varias horas de música para un viaje. Puedes escuchar tus archivos sin una cuenta de Ondia ni una clave de IA.

## Descargas

| Plataforma | Última versión de la app | Requisitos |
|---|---|---|
| Android | **[Descargar APK universal 2.1.1](https://github.com/ivsuvan/Ondia/releases/download/v2.1.1/Ondia-2.1.1-universal.apk)** | Android 8 o posterior |
| Mac | **[Descargar ZIP 2.0.1](https://github.com/ivsuvan/Ondia/releases/download/v2.1.1/Ondia-Mac-2.0.1-arm64.zip)** | Apple Silicon y macOS 13 o posterior |
| iPhone y iPad | **[Código fuente 2.3.0 beta 1](https://github.com/ivsuvan/Ondia/releases/tag/v2.3.0-beta.1)** | iOS o iPadOS 17 o posterior. Para compilar, Xcode 26.2 o posterior |

En Android, instala el APK sobre la versión oficial anterior para conservar tus datos. El ZIP de Mac contiene una aplicación con firma ad hoc, sin notarización de Apple. Consulta la [guía de instalación en Mac](Mac/README.md#primera-escucha).

[Versión de Android y Mac](https://github.com/ivsuvan/Ondia/releases/tag/v2.1.1) · [Todas las versiones](https://github.com/ivsuvan/Ondia/releases)

## iPhone y iPad · 2.3.0 beta 1

La beta de iOS está disponible como proyecto de Xcode. Quedan pendientes la compilación en Mac, la firma y el envío a TestFlight.

En **Ajustes → Personalizar** puedes ver cómo queda la canción actual en los diez diseños. Cambian las carátulas, la tipografía, las transiciones y los menús de toda la app. Los controles usan Liquid Glass a partir de iOS 26. Desde iOS 26.1 el minirreproductor se integra en la barra de pestañas.

La biblioteca permite explorar por álbum, artista y estilo, filtrar por fuente y alternar entre lista y portadas. Para viajar sin cobertura, elige de 1 a 24 horas y revisa en qué canciones intervendrá el DJ antes de encargar las locuciones.

[Comparar carátulas](docs/portadas-ios.jpg) · [Guía de iOS](iOS/README.md) · [Pruebas de la beta](iOS/TestFlight.md)

## Reproducción y mezcla

Android, macOS e iOS comparten un [motor de audio escrito en Rust](engine/README.md). Analiza el ritmo de cada canción, ajusta las transiciones y el volumen y calcula cuánto tiempo tiene el DJ para presentar el siguiente tema. Funciona en el dispositivo.

![Ondia en un móvil horizontal, un plegable y una tablet](docs/pantallas.png)

## Primera escucha

1. Abre **Biblioteca → Fuentes** en Android o Mac. En iOS empieza por **En el aire**. Elige archivos o una carpeta, conecta tu servidor Subsonic o enlaza el servidor opcional de Ondia. La dirección del servidor se configura en cada dispositivo.
2. En **Mi DJ** puedes escoger quién escribe el guion, quién lo lee y cuándo interviene. En **Guion** puedes definir el tono y las expresiones que prefieres evitar.
3. En **Ajustes → Personalizar** encontrarás diez diseños. Puedes cambiar de estilo sin interrumpir la reproducción.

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

El código de las tres aplicaciones incluye el [formato común de copia cifrada](docs/copias.md). Para abrir una copia creada en iOS, Android y Mac necesitan el importador actualizado del repositorio. Los instaladores de la tabla son anteriores a ese cambio.

Busca «copia» en **Ajustes**. En **Copia de seguridad**, elige **Exportar copia** y escribe dos veces una contraseña de ocho caracteres o más. Guarda el archivo `.ondia` y la contraseña por separado. Sin la contraseña no podrás recuperar el contenido. Este archivo contiene credenciales privadas. Mantenlo fuera del repositorio. La aplicación cifra la copia localmente con AES-256-GCM. El límite de cada archivo es de 32 MiB.

En el otro dispositivo, elige **Importar copia**, selecciona el archivo, introduce la contraseña y revisa el resumen antes de confirmar. Importa solo copias de confianza. La restauración sustituye los favoritos, las listas, la cola y la configuración compatible. Incluye las fuentes, las claves de los proveedores, el DJ y las preferencias de reproducción. Los ajustes exclusivos de cada aplicación se recuperan en la misma plataforma.

La copia incluye referencias a las canciones. Vuelve a dar acceso a la música local si cambias de equipo. Los archivos de audio, las sesiones descargadas, las muestras de voz, los modelos y las cachés se quedan en el dispositivo de origen.

## Compilar

Este repositorio reúne los proyectos de iOS, Android y macOS y un servidor Python opcional. Los comandos de cada apartado parten de la raíz del repositorio. Usa Python 3.10 o posterior para preparar las dependencias. Si descargaste los archivos desde GitHub, puedes ejecutar los scripts con `bash` y el lanzador de Gradle con `sh gradlew` aunque el archivo no tenga permiso de ejecución.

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
