# Pruebas de Ondia 1.26

Los ensayos locales usan semillas fijas. Comprueban la programación y los géneros, la alternancia de artistas, la memoria del DJ, los intervalos, la política de búsqueda, el análisis de muestras PCM, los reintentos, los datos de las notificaciones y el paquete de voces. Las pruebas del diálogo con OpenAI utilizan eventos simulados. Las pruebas de la actividad comprueban decisiones, información y cadencia de publicación. La confirmación visual de la actividad nativa exige un dispositivo compatible con Android 16 o posterior. El panel de controles de Ondia se puede probar en versiones anteriores. TestBooth recorre sesiones completas y comprueba la variedad de duraciones. TestAirtime comprueba el efecto de interrumpir una locución y TestProsody verifica el fraseo, los silencios y la mezcla de señales.

Desde la raíz del proyecto, en macOS o Linux, utiliza JDK 17, Node.js 24 y Android SDK 36. La primera compilación descarga las dependencias de Gradle y genera los recursos de Android. La prueba JVM usa la implementación completa de org.json antes que la del SDK. Este ejemplo descarga cuatro JAR para las pruebas a una carpeta temporal.

```sh
set -eu
python3 extras/fetch_sherpa.py
sh gradlew :app:assembleDebug
OUT="$(mktemp -d)"
MAVEN="https://repo.maven.apache.org/maven2"
curl -fsSL "$MAVEN/org/json/json/20250517/json-20250517.jar" -o "$OUT/json.jar"
curl -fsSL "$MAVEN/com/neovisionaries/nv-websocket-client/2.14/nv-websocket-client-2.14.jar" -o "$OUT/ws.jar"
curl -fsSL "$MAVEN/org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar" -o "$OUT/kotlin.jar"
curl -fsSL "$MAVEN/de/sciss/jump3r/1.0.5/jump3r-1.0.5.jar" -o "$OUT/jump3r.jar"
unzip -p app/libs/sherpa-onnx-1.12.20.aar classes.jar > "$OUT/sherpa.jar"
R_JAR="$(find app/build/intermediates -path '*/debug/*' -name R.jar -print | head -1)"
test -f "$R_JAR"
CP="$OUT/json.jar:$OUT/ws.jar:$OUT/kotlin.jar:$OUT/sherpa.jar:$OUT/jump3r.jar:$R_JAR:$ANDROID_HOME/platforms/android-36/android.jar"
find app/src/main/java extras/test-dj -name '*.java' -print > "$OUT/src.txt"
javac --release 8 -proc:none -encoding UTF-8 -cp "$CP" -d "$OUT" @"$OUT/src.txt"
for src in extras/test-dj/Test*.java; do
  name="$(basename "$src" .java)"
  java -cp "$OUT:$CP" "es.ivsu.ondia.$name"
done
bash extras/test-auto/run.sh "$OUT/json.jar"
bash extras/test-backup-codec/run.sh
bash extras/test-backup-android/run.sh "$OUT/json.jar"
python3 extras/test-mix/run.py "$OUT/json.jar"
python3 extras/test-session/run.py "$OUT/json.jar"
bash extras/test-stream-cache/run.sh "$OUT/json.jar"
bash extras/test-preload/run.sh "$OUT/json.jar"
bash extras/test-trips/run.sh "$OUT/json.jar"
python3 extras/test-live/run.py "$OUT/json.jar" "$ANDROID_HOME/platforms/android-36/android.jar"
```

Para probar la descarga real del modelo de 23,5 MB y la instalación en un directorio temporal, usa `java -cp "$OUT:$CP" es.ivsu.ondia.TestVoicePack --download`. También puedes sustituir `--download` por la ruta del archivo `.tar.bz2` original para probar el rechazo de un paquete alterado. La prueba elimina el modelo temporal al terminar.

`TestKokoroPack` cubre los filtros y errores de instalación sin red. Para comprobar el paquete completo ejecuta `java -Xmx64m -cp "$OUT:$CP" es.ivsu.ondia.TestKokoroPack --download` o pasa la ruta al archivo original en lugar de `--download`. Reserva al menos 800 MB. La prueba valida la instalación sin medir la memoria de síntesis.

`TestLyrics` comprueba marcas LRC, texto plano, etiquetas y datos del catálogo. `TestLrcLookup` usa respuestas sintéticas para probar la selección por artista, título, álbum y duración, y el rechazo de campos que contienen rutas o direcciones. Los casos de `sample` en `extras/test-preload` verifican la reproducción de las muestras y la liberación del audio al fallar, sin invocar ningún sintetizador.

## Estudio de voces

`TestStudioVoice` usa HTTP en la interfaz de bucle local para comprobar las cabeceras, el catálogo del Mac y de VoiceStudio, el modo de API de un segundo móvil, los errores y la cancelación. `TestKeyVault` cubre el cifrado de las credenciales del estudio. Las pruebas de precarga simulan los motores `studio` y `omni`, incluidos el cambio de perfil, el descarte de trabajos pendientes y la muestra de Lara.

En el teléfono, abre **Mi DJ → Estudio de voces** y prueba un PIN incorrecto antes de conectar. Repite con el PIN válido, selecciona una voz y apaga el ordenador mientras suena la música. Comprueba que la canción sigue adelante y puedes cambiar de motor. Para verificar la síntesis sin red, descarga OmniVoice en un teléfono ARM64 compatible, activa el modo avión y escucha una prueba con cada perfil. La prueba real con los modelos y el consumo de batería dependen del dispositivo.

## Pruebas de Subsonic

`TestSubsonicClient` inicia un servidor HTTP efímero en 127.0.0.1 para verificar las tres formas de acceso, los puertos, las rutas, los errores y la cancelación. `TestSubsonicLibrary` simula la lectura por páginas, álbumes y carpetas. `TestSubsonicStream` comprueba la lectura progresiva con respuestas 206 y 200, los saltos y los cortes de red. `TestSubsonicLyrics` verifica las marcas de línea y palabra, los formatos antiguos y los errores de red. Las pruebas utilizan datos ficticios.

En Android, conecta un servidor de ensayo con una ruta y un puerto personalizados. Comprueba las carátulas, los saltos, la letra y la vuelta a la música del móvil. Reinicia la aplicación y pulsa Actualizar sin volver a dar la clave. Prueba a cancelar la sincronización y a conectar otra cuenta con una clave errónea. La biblioteca guardada debe seguir disponible. Al desconectar, comprueba que las pistas del móvil y el servidor propio de Ondia se siguen reproduciendo.

## Comprobación de los controles de reproducción

Para probar la lógica de las notificaciones desde la raíz del proyecto, ejecuta `python3 extras/test-live/run.py /ruta/json.jar /ruta/android.jar` con el SDK 36. Los dobles simulan fabricantes, permisos y la aceptación del aviso por Android. La apariencia de los controles y la continuidad del audio requieren una prueba en el teléfono.

1. En un vivo o iQOO, actualiza desde la 1.14 y, en otra prueba, desde la 1.15. Abre Ondia, inicia música y despliega los ajustes rápidos. Comprueba que solo hay un aviso de reproducción mientras avanzas varias veces, pausas, reanudas, escuchas al DJ y entras en una sesión descargada. El título, la duración y la carátula deben pertenecer al mismo tema. La descarga de un viaje tiene su propio aviso.
2. En **Ajustes → Controles multimedia** comprueba el estado del servicio. Alterna **Abrir el panel de Ondia** y verifica el destino del toque. Cambia a **Tarjeta clásica** durante la escucha y pulsa **Restablecer reproductor**. El progreso debe continuar. Si eliges **Compatibilidad 1.14**, comprueba que al salir del modo se retira el segundo aviso.
3. En Android 16 o posterior, retira solo el permiso de actividades en directo. Verifica los controles de la tarjeta y la indicación de permisos en Ajustes. Vuelve a conceder el permiso y restablece el reproductor. Con la pantalla bloqueada, deja pasar dos temas completos y utiliza los mandos de los auriculares. Pausa más de tres minutos y reanuda desde la app.
4. En un Xiaomi 18 Pro, actualiza con la píldora activada. Verifica que se conserva la opción, que la píldora sigue la canción correcta y que no aparece el selector específico de vivo.

En otros dispositivos se aplican los pasos de la píldora que siguen. La prueba de interfaz `node extras/test-pill-ui/controls.cjs` usa las mismas dependencias de Electron y Playwright que el catálogo de ElevenLabs.

## Prueba en un móvil

1. Actualiza la 1.6 con la misma firma y verifica la biblioteca y la posición. En **Ajustes → Análisis musical** espera a que termine el análisis de archivos del móvil. Prueba a cancelar y repetir.
2. En **Mi DJ** inicia tandas con géneros variados e intérpretes repetidos. Prueba los tres modos y compara el resultado en la cola. Comprueba las categorías cuando faltan etiquetas de género.
3. En **Ajustes → Voces sin conexión** instala las voces. En modo avión escucha los cinco timbres de Piper y Kokoro. Salta un tema durante una presentación y comprueba que la canción empieza sin superponerse al DJ.
4. En Android 16 o posterior activa **Píldora superior** y reproduce música en segundo plano. Verifica los permisos, la cuenta atrás, los saltos, la pausa y la reactivación después de cerrar la notificación. Repite con las actividades deshabilitadas y comprueba que se conservan los controles multimedia. En Android 8 a 15 solo el interruptor de la actividad nativa debe estar deshabilitado.
5. Comprueba que los ajustes de velocidad y ecualización afectan a la música. Pausa al terminar una tanda y comprueba la reanudación. Prueba el doble toque a ambos lados de la carátula.
6. Prueba la tarjeta de **Ajustes → Píldora superior** sin permisos. Vuelve al escritorio y comprueba que no hay una segunda ventana. En Android 16 o posterior toca la notificación de progreso, comprueba los cinco controles, la carátula y la actualización de Favoritas en la app.
7. Alterna los tres controles de duración con cada motor disponible. En Natural prueba a interrumpir al DJ. Comprueba que la siguiente apertura automática sea breve y que la música espere a la frase final.
8. En modo fijo cada canción, empieza una sesión. Verifica que la primera pista empieza inmediatamente y espera al mensaje de locución lista en **Mi DJ**. Avanza, comprueba que habla antes de la siguiente pista y vuelve a avanzar durante la voz. Al encadenar saltos o cambiar la cola deben descartarse las locuciones que ya no correspondan.
9. Pide **Habla ahora** con la música ya empezada. Comprueba que la canción sigue sonando mientras se prepara la voz y que solo se pausa al hablar. Comprueba que cambiar de pista antes de que termine la preparación cancela la petición.

10. En **Apariencia**, prueba los tres modos, los cinco colores y las tres formas. Cambia el tema del móvil con **Sistema** elegido. Repite con la app en segundo plano y comprueba que la canción sigue en el mismo punto al volver.
11. Con una pista local importa un LRC, comprueba los saltos por verso y las pausas, corrige el desfase y reinicia. Prueba un LRC con tiempos por palabra, un TXT sin tiempos y el marcado manual. Salta de pista al iniciar una consulta y comprueba que la letra se corresponde con la pista nueva.
12. Prueba las tres muestras de Kokoro antes de instalarlo y sin conexión. Tras instalarlo, elige cada timbre y pide una presentación. Alterna con Piper, prueba una cancelación y verifica que borrar un paquete conserva el otro.

13. Comprueba **Ajustes → Letras sin conexión** en los tres modos. Prueba con un teléfono sin cobertura, conecta wifi y revisa si los temas actuales se procesan primero. Una vez descargadas, vuelve a abrir las letras en modo avión. Guarda una modificación manual y verifica que se conserva al volver a escanear.
14. Guarda una clave ficticia de cada proveedor en **Ajustes → Claves de API** sin activar la voz. Cierra, reinstala encima con la misma firma y comprueba la presencia de ambas. Borra una y confirma que la otra sigue guardada. Nunca utilices claves reales en pruebas automatizadas.
15. `TestMagnificVoice` comprueba peticiones, tareas, catálogo, descargas y errores con una red simulada. `TestKeyVault` prueba cifrado y sustitución con almacén simulado. `TestLyricSync` y `TestLrcSources` comprueban la cola, la persistencia, la coincidencia de ediciones y la conversión de TTML. Las pruebas con datos sintéticos no consumen créditos. Para una prueba real de voz comprueba tu saldo y los permisos del modelo.

Las pruebas de `extras/test-preload` usan un reloj virtual, los planificadores reales y nueve motores simulados. Cubren saltos rápidos, preparación tardía, fallos de reproducción, distintos intervalos y cambios de cola. No miden la latencia acústica de un móvil.

Las pruebas de integración del servidor y los pasos para usar una clave real se explican en [servidor](../../servidor/README.md) y [voz directa](VOZ-DIRECTA.md).

## Guion y voz de ElevenLabs

`TestElevenVoice` usa conexiones simuladas para consultar el catálogo, generar MP3, validar modelos, comprobar permisos y cancelar peticiones. `TestElevenDJ` comprueba las peticiones de texto. `TestKeyVault` cubre el aislamiento de claves. Las pruebas de precarga del motor `eleven` recorren las combinaciones con guion local, OpenAI y Gemini, las pruebas de voz, cambios de pista, errores y reutilización del audio. No hacen falta credenciales ni se consumen créditos.

### Catálogo de ElevenLabs en la interfaz

Desde la raíz del proyecto Android, en Linux con Node.js 24 y las dependencias de Electron instaladas, ejecuta la prueba en una carpeta temporal con estos comandos.

```sh
TEST_DIR="$(mktemp -d)"
npm install --prefix "$TEST_DIR" --no-save playwright@1.66.0 electron@45.7.0
NODE_PATH="$TEST_DIR/node_modules" node extras/test-eleven-ui/catalog.cjs
NODE_PATH="$TEST_DIR/node_modules" node extras/test-trips-ui/sessions.cjs
```

La prueba abre los recursos de la app en Chromium con la red externa bloqueada. Reproduce los eventos del servicio con el alta de la clave desde Ajustes y Mi DJ, la actualización con una clave ya guardada y el cambio de cuenta. Verifica la lista parcial, el reintento, el descarte de respuestas anteriores y la ausencia de solicitudes de locución al guardar. Para probar los recursos extraídos del APK, define `TEST_PATH` con la ruta absoluta a su `assets/index.html`. La prueba de interfaz simula el puente con Android. La validación en un teléfono con una cuenta real queda aparte.


## Personalidad y sesiones sin conexión

`TestTripPlanning` comprueba los intervalos, el orden final de las intervenciones y el tratamiento de pistas repetidas, cortas o inaccesibles. Usa conexiones HTTPS simuladas en la JVM para validar las propuestas de OpenAI y Gemini, comprobar que no se usan las claves de voz y descartar respuestas incompletas o con índices erróneos. La prueba de `extras/test-trips` confirma que las posiciones editadas llegan al grabador y se conservan al reabrir el viaje.

- `TestSoul` verifica la lectura de pautas, la interacción con los perfiles y el tratamiento de datos privados. En `servidor/test_soul.py` se comprueba cómo se separan las preferencias del guion, la búsqueda y la síntesis.
- `TestTripFiles` usa un servidor local temporal y comprueba la recuperación de los archivos cuando deja de responder. `TestTrips` comprueba cada duración de 1 a 24 horas, la cola, los fallos de acceso, los índices de voz y el registro en disco.
- `extras/test-trips/run.sh` ejecuta la preparación y la reapertura con el planificador y el almacenamiento reales. Simula la interfaz con Android, el transporte y la voz. Incluye cancelación, cambio de fuente, error en una grabación y reintento sin volver a copiar las canciones.
- `extras/test-preload/run.sh` incorpora la reproducción de las voces con el reloj de prueba. Puedes añadir `--tape` tras la ruta del JAR para limitar la ejecución a los viajes.
- `extras/test-trips-ui/sessions.cjs` prueba el editor, los estados de preparación y la navegación con dos bibliotecas distintas, en modo oscuro y claro. Para usar los recursos de un APK extraído, indica la ruta absoluta a su `assets/index.html` en la variable `TEST_PATH`.
