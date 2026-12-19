# Ondia

Ondia convierte tu colección de música en una emisora de radio. Elige un disco, deja que el DJ monte una tanda o prepara varias horas de música para un viaje. Puedes escuchar tus archivos sin una cuenta de Ondia ni una clave de IA.

## Descarga Ondia 2.0.0

- **[Descargar para Android](https://github.com/ivsuvan/Ondia/releases/download/v2.0.0/Ondia-2.0.0-universal.apk)** · APK universal para Android 8 o posterior. Si ya tienes una versión oficial de Ondia, instala la actualización sin desinstalarla.
- **[Descargar para Mac](https://github.com/ivsuvan/Ondia/releases/download/v2.0.0/Ondia-Mac-2.0.0-arm64.zip)** · ZIP para Apple Silicon con macOS 13 o posterior. La aplicación lleva firma ad hoc y carece de notarización de Apple. [Cómo instalarla](Mac/README.md#primera-escucha).

[Notas de la versión y sumas de verificación](https://github.com/ivsuvan/Ondia/releases/tag/v2.0.0) · [Todas las versiones](https://github.com/ivsuvan/Ondia/releases)

## Qué cambia en la 2.0

Android y Mac comparten un [motor de audio escrito en Rust](engine/README.md). Analiza el ritmo de cada canción, ajusta las transiciones y el volumen y calcula cuánto tiempo tiene el DJ para presentar el siguiente tema. Funciona en el dispositivo y viene incluido en las descargas.

Puedes seguir usando tu biblioteca, tus listas y la configuración del DJ. Para comprobar qué motor está activo, abre **Ajustes** y busca **Acerca de la app** en Android o **Acerca de Ondia** en Mac.

![Ondia en un móvil horizontal, un plegable y una tablet](docs/pantallas.png)

## Primera escucha

1. Abre **Biblioteca → Fuentes**. Elige archivos o una carpeta, conecta tu servidor Subsonic o enlaza el servidor opcional de Ondia. La dirección del servidor se configura en cada dispositivo.
2. En **Mi DJ** puedes escoger quién escribe el guion, quién lo lee y cuándo interviene. En **Guion** puedes definir el tono y las expresiones que prefieres evitar.
3. En **Ajustes → Personalizar** encontrarás diez diseños. Puedes cambiar de estilo sin interrumpir la reproducción.

La colección es tuya. Las tres maquetas breves y los fondos instrumentales se generaron para el proyecto. El [código de síntesis](Ondia/extras/MUSICA.md) permite recrearlos. No se distribuye un catálogo de artistas ni hay un servidor musical compartido.

## Qué puedes hacer

- Escuchar archivos locales o música por streaming, con búsqueda, favoritos, listas, cola, letras sincronizadas y control de volumen por canción.
- Medir los BPM a partir del audio, elegir medio tiempo o doble tiempo y ajustar los fundidos. El DJ prepara la voz y puede entrar antes del silencio final.
- Combinar voces locales y proveedores externos, o escuchar solo música. Cada persona aporta sus claves si elige un servicio de pago.
- En Android, preparar sesiones sin conexión por horas, gestionar la caché, enviar audio a Google Cast y escuchar música desde Android Auto. El reproductor se adapta al girar y al abrir un plegable.
- En Mac con Apple Silicon, montar un estudio de voz local y compartirlo con un móvil en la misma red privada.

## Google Cast

En Android, pulsa el icono de Cast y elige el modo antes de seleccionar un altavoz de la misma wifi. Mantén el teléfono o el Mac conectado a la red durante la sesión. Al emitir como radio, el receptor puede ir unos segundos por detrás.

| Origen y modo | Qué se escucha en el receptor |
|---|---|
| Android · Emitir como radio (predeterminado) | La sesión continua con las voces del DJ y las mezclas que actives. El teléfono genera MP3 estéreo a 192 kb/s. |
| Android · Solo canción | El archivo original de cada tema, sin la locución ni los efectos de Ondia. |
| Mac | La salida de la emisora en MP3 estéreo, con voz, música y fundidos. |

## En el coche

Ondia usa la pantalla y los mandos de Android Auto con la sesión multimedia del teléfono. Configura tu música y las preferencias del DJ en el móvil antes de conducir. Para viajar sin cobertura, prepara una sesión sin conexión.

Si instalas el APK directamente y Ondia no aparece, consulta las [instrucciones de Google para probar aplicaciones multimedia en Android Auto](https://developer.android.com/training/cars/testing#unknown-sources).

## Copias de seguridad

Busca «copia» en **Ajustes**. En **Copia de seguridad**, elige **Exportar copia** y escribe dos veces una contraseña de ocho caracteres o más. Guarda el archivo `.ondia` y la contraseña por separado. Sin la contraseña no podrás recuperar el contenido. Este archivo contiene credenciales privadas. Mantenlo fuera del repositorio. La aplicación cifra la copia localmente con AES-256-GCM. El límite de cada archivo es de 32 MiB.

En el otro dispositivo, elige **Importar copia**, selecciona el archivo, introduce la contraseña y revisa el resumen antes de confirmar. Importa solo copias de confianza. La restauración sustituye los favoritos, las listas, la cola y la configuración compatible. Incluye las fuentes, las claves de los proveedores, el DJ y las preferencias de reproducción. Los ajustes exclusivos de cada aplicación se recuperan en la misma plataforma.

La copia incluye referencias a las canciones. Vuelve a dar acceso a la música local si cambias de equipo. Los archivos de audio, las sesiones descargadas, las muestras de voz, los modelos y las cachés se quedan en el dispositivo de origen.

## Compilar

Este repositorio reúne los proyectos de Android y macOS y un servidor Python opcional. Los comandos de cada apartado parten de la raíz del repositorio. Usa Python 3.10 o posterior para preparar las dependencias. Si descargaste los archivos desde GitHub, puedes ejecutar los scripts con `bash` y el lanzador de Gradle con `sh gradlew` aunque el archivo no tenga permiso de ejecución.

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

Para revisar los archivos que vas a compartir, ejecuta `python3 tools/check_release.py` desde la raíz después de preparar los cambios en Git. Comprueba las huellas de los 22 archivos de audio de fábrica de los dos clientes y detecta algunos patrones de credenciales. Revisa también el contenido de los cambios antes de publicarlos.

## Licencia del proyecto

El código propio de Ondia se distribuye bajo la [Licencia Pública General de GNU, versión 3](LICENSE) (GPL-3.0-only). Puedes estudiarlo, modificarlo y redistribuirlo conforme a esa licencia. Se entrega sin garantía. Las licencias de las dependencias, los recursos de terceros y los modelos se detallan por separado en [THIRD_PARTY.md](THIRD_PARTY.md).
