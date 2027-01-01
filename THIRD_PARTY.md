# Componentes, recursos y servicios de Ondia

Las licencias de terceros se mantienen separadas. Un archivo de licencias de un componente no otorga por sí solo permisos sobre el resto del proyecto.

## Qué viaja en el repositorio

| Material | Procedencia y condiciones |
|---|---|
| Tres maquetas y tres fondos instrumentales | [Generadores de Ondia](Ondia/extras/MUSICA.md) y carátulas creadas para las maquetas. No se requiere un catálogo externo. |
| Muestras de voz | Las muestras de Álex, Dora y Santa se sintetizaron con Kokoro. [Luna](Mac/studio/README.md) procede de un perfil sintético de VoxCPM2. [Lara](Ondia/extras/omnivoice/README.md) es una demostración sintética de OmniVoice. Los perfiles personales se guardan fuera del proyecto. |
| Detector de canto | [Descripción del modelo y atribuciones de las fuentes](Ondia/app/src/main/assets/VOCAL.md). Se incluyen los coeficientes del detector y el código de inferencia. Las grabaciones de entrenamiento no se distribuyen. |
| Curiosidades del DJ | Las entradas de [stories.json](Ondia/app/src/main/assets/stories.json) identifican las fuentes de las historias. No incluyen letras completas ni audio de los artistas. |
| Tipografías | DM Sans, DM Mono, Barlow, Jost, Nunito, Cormorant, Fraunces, Caveat, Space Grotesk y Bebas Neue bajo SIL OFL 1.1. Los textos OFL acompañan a los archivos en [Android](Ondia/app/src/main/assets/), [Mac](Mac/ui/) e [iOS](iOS/Resources/). El [generador de Ondia Chip](tools/chip.py) usa fontTools. |
| Iconos de escritorio | [Lucide y Feather](Mac/ui/LICENSE-lucide.txt), ISC y MIT. |
| Cola de Android y Mac | [Motion mini](https://github.com/motiondivision/motion) 15.1.0, licencia MIT. [Fuentes y generación](tools/queue-motion), avisos incluidos en [Android](Ondia/app/src/main/assets/LICENSE-motion.txt) y [Mac](Mac/ui/LICENSE-motion.txt). |
| Descompresor bzip2 de Android | Tres clases de Apache Ant 1.10.15 con su [aviso y licencia Apache 2.0](Ondia/app/src/main/assets/LICENSE-ant.txt). |
| Gradle | Los scripts y el JAR de arranque conservan los avisos de Gradle. Se descarga la distribución 8.11.1 con la huella indicada en [gradle-wrapper.properties](Ondia/gradle/wrapper/gradle-wrapper.properties). |

El diseño que recuerda al reproductor Winamp está implementado en la interfaz de Ondia. Los nombres de reproductores, servicios y plataformas identifican sus respectivas referencias o integraciones. Ondia es un proyecto independiente.

## Dependencias que se obtienen al preparar la aplicación

- El [motor](engine/README.md) enlaza la biblioteca estándar de Rust 1.90. Se incluyen sus [avisos de atribución](Mac/licenses/rust-std-1.90.html) y el [texto MIT](Mac/licenses/rust-std-MIT.txt) en los paquetes de ambas plataformas. La interfaz nativa de Android usa las definiciones de jni-sys 0.3.0 con [licencia MIT](Ondia/app/src/main/assets/LICENSE-jni-sys.txt).
- En Android, [Sherpa ONNX 1.12.20](Ondia/extras/fetch_sherpa.py), [Kotlin stdlib 1.9.24](Ondia/app/src/main/assets/LICENSE-kotlin.txt) y [nv-websocket-client 2.14](Ondia/app/src/main/assets/LICENSE-nv-websocket.txt). Se conservan las [licencias y atribuciones de voz](Ondia/app/src/main/assets/voces/AVISO-voz.txt).
- La radio de Android usa [Jump3r 1.0.5](https://repo.maven.apache.org/maven2/de/sciss/jump3r/1.0.5/jump3r-1.0.5-sources.jar), una implementación Java de LAME. Se incluye el [aviso y la licencia LGPL 2.1 o posterior](Ondia/app/src/main/assets/LICENSE-jump3r.txt).
- En Mac, [Electron y Chromium](Mac/build/LEEME.md), el [motor arm64](Mac/model-runtime/README.md) con Sherpa ONNX 1.13.8 y las dependencias fijadas en [package-lock.json](Mac/package-lock.json). Incluye el cliente Cast y el codificador [lamejs bajo LGPLv3](Mac/licenses/README.md).
- Las distribuciones de Sherpa empleadas usan partes con distintas licencias. Sherpa ONNX se distribuye bajo Apache 2.0, ONNX Runtime bajo MIT y [eSpeak NG](https://github.com/espeak-ng/espeak-ng) bajo GPLv3 o posterior. El AAR, las bibliotecas dinámicas de Mac y el módulo Node se obtienen mediante scripts con huellas verificadas. No se guardan en Git.
- El [servidor opcional](Ondia/servidor/requirements.txt) instala entre otros [Mutagen](https://mutagen.readthedocs.io/en/latest/) bajo GPLv2 o posterior y [lameenc](https://pypi.org/project/lameenc/) bajo LGPLv3. Sus dependencias se instalan en un entorno local.

Si distribuyes ejecutables, revisa las obligaciones de cada componente incorporado a esa compilación. En particular, prepara el código fuente correspondiente y los avisos exigidos para las partes GPL y LGPL y sus modificaciones. Un enlace genérico al proyecto original puede resultar insuficiente. Véanse la [sección 6 de GPLv3](https://www.gnu.org/licenses/gpl-3.0.html#section6) y la [sección 4 de LGPLv3](https://www.gnu.org/licenses/lgpl-3.0.html#section4).

## Modelos y servicios opcionales

- Los pesos de [OmniVoice GGUF](https://huggingface.co/Serveurperso/OmniVoice-GGUF/tree/017094167b5c9ed565a5076ac9b3b93c5ecf5c73) se ofrecen bajo [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/deed.es). Solo admiten uso no comercial en esas condiciones. Los pesos no se incluyen en el repositorio. El código de inferencia y las dependencias tienen [sus propios avisos](Ondia/app/src/main/assets/LICENSE-omnivoice.txt).
- [Kokoro y las voces de Piper](Mac/model-runtime/README.md) se descargan a petición. Conserva la atribución del corpus Sharvard bajo CC BY 3.0. El [estudio de Mac](Mac/studio/README.md) instala VoxCPM2 por separado.
- Las API de OpenAI, ElevenLabs y Magnific requieren credenciales personales y pueden tener coste. Las claves y los datos de conexión de cada persona quedan fuera del repositorio.
- Las búsquedas de letras usan proveedores externos, entre ellos [LRCLIB](https://lrclib.net/terms), [Unison](https://unison.boidu.dev/docs) y [lyrics.ovh](https://lyrics.ovh/). Revisa las condiciones vigentes de cada servicio antes de habilitar una distribución pública o comercial. Este código no otorga derechos sobre letras, grabaciones ni portadas de terceros.

## iPhone y iPad

La edición de iOS incorpora los tres audios de muestra de Ondia sin cambios y sus carátulas en JPEG, las historias con sus referencias, el icono adaptado del cliente Mac y el detector local. Se mantienen los [créditos del detector](iOS/Resources/VOCAL.md). Las bibliotecas estáticas de Rust se generan con [el código compartido](engine/ios/) y la biblioteca estándar de Rust. Rust se distribuye bajo [MIT y Apache 2.0](https://www.rust-lang.org/policies/licenses). Apple proporciona las API de plataforma, incluidas AVFoundation, SwiftUI, CryptoKit, CommonCrypto y CarPlay. Se aplican las condiciones de sus SDK y de los servicios opcionales. La compilación de iOS no integra SDK de publicidad ni analítica.

## Windows x64

La [edición portátil](Windows/README.md#licencias) incluye el entorno de ejecución .NET 8, WPF, System.Speech, TagLibSharp 2.3.0, NAudio 2.2.1 y el motor de Ondia compilado con Rust y MinGW-w64. El paquete incorpora el código de la edición y la carpeta de licencias. Los textos de [TagLibSharp](Windows/Licenses/TagLibSharp-LGPL-2.1.txt) y [NAudio](Windows/Licenses/NAudio-MIT.txt) también están disponibles en este repositorio.
