# OmniVoice en Ondia para Android

El motor opcional se ejecuta en Android ARM de 64 bits. Conserva los pesos y una única voz de referencia en la carpeta privada del móvil, excluida de las copias de seguridad. Las voces Lara, Sofía, Marcos y Darío son perfiles generativos definidos por género, edad, registro y semilla. Luna utiliza una referencia sintética de VoxCPM2 generada por descripción en Ondia, convertida a PCM mono de 24 kHz y acompañada de la transcripción en `assets/voces/luna.pcm`. La muestra de Lara se generó directamente con OmniVoice. El timbre y la variedad del español pueden cambiar entre frases. Para conservar mejor el acento, utiliza una grabación propia o autorizada en esa variedad.

## En el móvil

1. Abre **Mi DJ → OmniVoice → Descargar modelo**. Lee las condiciones y pulsa **Aceptar y descargar**. Puedes ocultar la descarga o pausarla y continuar desde la misma pantalla. Android puede detener la transferencia si cierra Ondia.
2. En **Mi DJ** elige OmniVoice, un perfil y la velocidad. Prueba primero con una entrada breve. La generación se realiza en CPU y puede superar un minuto por frase, consumir batería y calentar el teléfono. Se recomiendan 8 GB de RAM o más. Si la presentación llega tarde, la emisión da prioridad a la canción.
3. En **Referencia y modelo → Importar mi voz**, elige una grabación local de **hasta 2 minutos**. El motor de Android requiere al menos 3 segundos. Usa una sola voz, sin música ni ruido. Se recomienda WAV PCM de 16 bits. También puedes usar M4A, MP3 y otros formatos que decodifique tu móvil. Ondia comprueba la duración del audio y admite archivos WAV que superan los 10 MB.
4. Ondia analiza la grabación en el móvil y propone un fragmento de entre 3 y 10 segundos. Pulsa **Escuchar fragmento** para oírlo y **Detener fragmento** para parar. El intervalo indica en qué punto del original se encuentra. Si hay varias opciones, pulsa **Otro fragmento** para compararlas.
5. Transcribe únicamente lo que se oye en el fragmento elegido. Confirma que la voz es tuya o que tienes permiso para reproducirla y pulsa **Guardar voz** o **Sustituir voz**. Después elige **Mi voz de referencia** en **Mi DJ**.
6. Si cancelas, se conserva la referencia anterior. Puedes eliminar el fragmento guardado y su transcripción en **Referencia y modelo**. Al borrar el modelo también se elimina la referencia de este teléfono. El audio original queda intacto.

La selección es local y busca una voz clara, con pausas en los extremos y poca saturación. Puede cortar una palabra si se habla sin pausas. Ondia procesa el archivo por bloques, convierte el audio a mono de 24 kHz y ajusta el volumen de cada propuesta. El audio que escuchas y el que se guarda utilizan las mismas muestras PCM. Solo se conserva en disco el fragmento confirmado y su transcripción.

## Datos descargables

Se usa [OmniVoice de K2-FSA](https://huggingface.co/k2-fsa/OmniVoice), convertido por [Serveurperso a GGUF](https://huggingface.co/Serveurperso/OmniVoice-GGUF/tree/017094167b5c9ed565a5076ac9b3b93c5ecf5c73), bajo [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/deed.es). Solo para uso no comercial. Ondia descarga ambos archivos sin modificarlos después de aceptar la licencia. Las solicitudes a Hugging Face son independientes del servidor musical y de las credenciales de voz. La referencia y el texto usado para sintetizar la voz local permanecen en el móvil.

| Archivo | Bytes | SHA-256 |
| --- | ---: | --- |
| omnivoice-base-Q8_0.gguf | 656395008 | 2882d887921798aea13d45236556bdf8012842ab6f8cd2690943eead6289f298 |
| omnivoice-tokenizer-F32.gguf | 734300704 | 83820c6316da023076af7c1d06de5e38dcd09ae9f42203675bf8b3bd9a58e330 |

La app valida tamaño y SHA-256 antes de habilitar los pesos. Se repite la verificación en el primer uso de cada proceso de reproducción o tras un cambio en el tamaño o la fecha de modificación.

## Compilación y pruebas

El proyecto ya contiene la biblioteca ARM64 en `app/src/main/jniLibs/arm64-v8a/libondia_omni.so`. Las descargas de pesos quedan fuera de la compilación. Se ha usado la API pública de [omnivoice.cpp](https://github.com/ServeurpersoCom/omnivoice.cpp/tree/040c8b344d8c670ce1475194751d119b5ef82c78) con [ggml](https://github.com/ServeurpersoCom/ggml/tree/d5152bf4348453068aa8de0d479caef40a613b9d). Ambos tienen licencia MIT. Los avisos de licencia se incluyen en `app/src/main/assets/LICENSE-omnivoice.txt` y `LICENSE-llvm-ndk.txt`.

Para reconstruir la biblioteca en Linux x86-64, utiliza NDK r29, CMake 4.5, Ninja, Python 3, curl, tar y sha256sum. El script valida los dos archivos fuente, aplica los ajustes de duración y cancelación de Ondia, compila para API 26 y enlaza la interfaz JNI con alineación ELF de 16 KiB.

```bash
export NDK=/ruta/absoluta/android-ndk-r29
bash extras/omnivoice/build.sh
```

Con JDK 21 y el SDK de Android 36 puedes validar las reglas de descarga, la cancelación, el almacenamiento de referencias y la compilación de las clases. Las pruebas incluyen audio estéreo a 44,1 kHz de dos minutos, una muestra adicional por encima del límite y la selección de fragmentos con las voces de ejemplo. El segundo comando añade la comprobación de los dos pesos si ya los has descargado.

```bash
export ANDROID_JAR="$ANDROID_HOME/platforms/android-36/android.jar"
bash extras/omnivoice/test.sh
bash extras/omnivoice/test.sh /ruta/a/los/dos/gguf
```

El servicio privado `:voz` carga los pesos fuera del proceso de reproducción y devuelve el WAV mono de 24 kHz mediante un descriptor temporal. Un salto de tema solicita la cancelación en el siguiente paso de muestreo. El motor libera el contexto tras cada petición. La memoria disponible, la temperatura y la carga del móvil influyen en la latencia.

