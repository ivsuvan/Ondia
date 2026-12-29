# Motor de audio de Ondia 2.0

Android y Mac comparten la detección del pulso, el cálculo de las transiciones, la corrección del tempo, la ganancia por pista, la ventana para el DJ y la protección de picos al emitir por Cast. El cálculo es local. La biblioteca solo recibe tiempos, parámetros y bloques de audio.

Para comprobar si se ha cargado el motor, abre **Ajustes → Acerca de la app** en Android o **Ajustes → Acerca de Ondia** en Mac. Si falta la biblioteca, la aplicación dispone de la lógica anterior. Un tema con pulso incierto conserva el fundido normal. Las funciones de compatibilidad permiten ejecutar también pruebas sin el módulo instalado.

| Componente | Android | Mac |
|---|---|---|
| Ejecución | Biblioteca nativa Rust por arquitectura, cargada con JNI | Rust compilado a WebAssembly local en Electron |
| Detección | Tres bandas de energía cada 10 ms | Muestras mono a 16 kHz en un trabajador |
| Mezcla | Tiempo absoluto en milisegundos | Tiempo relativo al final de la pista en segundos |
| Nivel por pista | Potencia por bloques y pico de las ventanas originales | La misma referencia sobre las ventanas de Web Audio |
| Giro manual | Rust procesa el movimiento y remuestrea la posición del plato | Se conserva el procesador estéreo de Web Audio |
| Salida | MediaPlayer y MediaCodec, con solape WSOLA en Rust para la radio | Web Audio y el codificador de Cast de Electron |

El código de la aplicación gestiona la reproducción, las voces, los archivos, el acceso a la red, los ajustes y la interfaz. Cada plataforma conserva sus controles y sus propios relojes. No cambia el formato de las listas, las copias ni la biblioteca.

## Compilación

Desde la raíz del repositorio con Rust 1.90.0 y Cargo, en macOS o Linux. Los scripts conservan el código generado fuera del índice de Git. Repite el paso de cada plataforma al modificar el motor.

### Android

Usa el NDK r28c y ajusta la ruta al directorio de instalación. Se compilan las cuatro arquitecturas para Android 8 o posterior. El script comprueba la alineación de los segmentos ELF antes de copiar los cuatro archivos a la aplicación. Mantiene el módulo independiente de OmniVoice si existe.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
bash engine/build-android.sh
cd Ondia
python3 extras/fetch_sherpa.py
sh gradlew :app:assembleDebug
```

### Mac

El empaquetado necesita el archivo generado y el entorno de [compilación de Mac](../Mac/build/LEEME.md). El módulo se integra en un recurso JavaScript de la aplicación. La ejecución de WebAssembly se autoriza en la política de contenido de la ventana local. No requiere instalar Rust en el Mac que reproduce la música.

```sh
rustup target add wasm32-unknown-unknown
bash engine/build-mac.sh
```

### iOS y iPadOS

El plato de Surco comparte la aguja, el frenado y la interpolación de `src/vinyl.rs` con Android. La función `ondia_ios_scratch` recibe un fragmento mono Float32 de hasta 30 segundos y produce audio mono a 48 kHz. La posición de la aguja, el inicio del fragmento y el destino se expresan en milisegundos absolutos. El hilo de renderizado conserva el estado entre llamadas y mantiene vivos los búferes. Fuera del fragmento la aguja sigue moviéndose en silencio.

La compilación genera una biblioteca arm64 para dispositivos y otra universal para el simulador. Necesita `lipo` de Xcode o `llvm-lipo` en Linux. Las pruebas de Rust, C y Swift se pueden ejecutar sin dispositivo con los tres compiladores instalados. Incluyen avance, inversión, frenado y comparación muestra a muestra con el motor PCM16.

```sh
rustup target add aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios
bash iOS/Tools/build-rust.sh
bash iOS/Tests/EngineTests.sh
```

## Verificación

Para ensayar ambas variantes usa un JDK 17 o posterior, Node 24, Python 3 y el destino Rust para WebAssembly. El archivo opcional org.json activa además las pruebas del plato y de los cambios de tema del servicio.

```sh
bash engine/test.sh
# Pruebas opcionales con una copia local de org.json
bash engine/test.sh /ruta/absoluta/json.jar
```

La prueba de la JVM comprueba que la biblioteca se ha cargado de verdad y recorre el cálculo de BPM, una transición de tres pulsos por dos, el limitador y los rangos de entrada. La prueba de escritorio compara planes y correcciones con la implementación de reserva y comprueba la recuperación cuando el módulo falla.

Para medir el coste aislado del cálculo de BPM en escritorio, instala FFmpeg y ejecuta `node Mac/test/benchmark-pulse.cjs`. Descodifica una sola vez las tres maquetas antes de medir. Compara 21 rondas alternas de análisis tras cinco de calentamiento. La medición excluye lectura del servidor, decodificación, reproducción y síntesis de voz.
