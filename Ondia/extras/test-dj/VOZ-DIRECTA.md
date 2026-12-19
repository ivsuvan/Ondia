# Ondia 1.6 · Voz de OpenAI en el móvil

## Probar la voz con tu propia clave

1. Instala el APK de Ondia 1.6 encima de la versión anterior. Para escuchar voces de OpenAI directamente desde el móvil necesitas conexión y una [clave de la API](https://platform.openai.com/api-keys) con acceso a los modelos elegidos. Las pruebas y las locuciones preparadas por adelantado pueden consumir saldo, incluso al saltar de canción. Revisa las [tarifas](https://developers.openai.com/api/docs/pricing) y el [consumo del proyecto](https://platform.openai.com/usage).
2. Activa el DJ y entra en **Mi DJ → Voz del DJ → OpenAI → Guardar clave de OpenAI**. Introduce la clave en el diálogo de Android y pulsa **Guardar y activar**.
3. Toca la voz seleccionada para abrir **Voces de OpenAI**. Compara Marin, de tono cercano, y Cedar, de registro grave, con **Probar voz**. Los diez perfiles leen la misma frase para que puedas apreciar las diferencias. Cada prueba genera voz por IA y prescinde de la llamada de redacción y de la búsqueda web.
4. Vuelve con **Listo**. En **Acento** está seleccionado de partida **España · Castellano peninsular**. También hay andaluz suave, canario suave y acento libre en español. Cambia una opción cada vez y prueba de nuevo. El acento se solicita mediante indicaciones al modelo y puede variar de una lectura a otra.
5. Prueba **Expresividad** en Contenida, Natural o Marcada y ajusta la velocidad de voz del 85 al 115 %. Estos controles afectan a la locución. La velocidad de la música se ajusta aparte.
6. Para probar una intervención real, reproduce una canción y pulsa **Habla ahora**. La música continúa durante la preparación y se pausa al entrar la voz. En reproducción automática, si el audio del DJ aún no está listo al cambiar de tema, Ondia deja pasar la canción.

La clave se guarda cifrada en el teléfono con Android Keystore. Para retirarla, pulsa **Ajustes → Claves de API → OpenAI → Borrar**. Si activas **Guiones de OpenAI** con ElevenLabs, la misma clave permite redactar la presentación y la clave de Magnific permite generar la voz. El modo directo limita a cuarenta las solicitudes de locución por hora mientras vive el servicio. Ese límite se reinicia al terminar el servicio y no equivale a un presupuesto monetario. Para mantener la clave en el ordenador, consulta la [instalación del servidor](../../servidor/README.md).

## Qué envía la aplicación

El guion habitual se prepara con [Responses](https://developers.openai.com/api/reference/resources/responses/methods/create), `gpt-5.4-mini` y `store` desactivado. Puede incluir etiquetas de canciones próximas, información de la tanda, preferencias del DJ, nombres de la emisora y del oyente, datos de una historia y hasta seis intervenciones recientes. Si activas **Buscar historias en la web**, la consulta sobre la canción se limita a su título, artista y álbum junto con las instrucciones de redacción. Una búsqueda puede suponer un coste adicional.

Cada lectura abre una sesión de [Realtime](https://developers.openai.com/api/docs/guides/realtime-conversations) con el guion y las indicaciones de voz. La opción predeterminada es [Realtime 2.1 mini](https://developers.openai.com/api/docs/models/gpt-realtime-2.1-mini). Puedes elegir [Realtime 2.1](https://developers.openai.com/api/docs/models/gpt-realtime-2.1) en **Modelo de voz** para comparar con el modelo completo, que puede consumir más saldo. Cuando la velocidad difiere del 100 %, Ondia configura `session.audio.output.speed` y espera la confirmación de la sesión antes de solicitar el audio. Comprueba la transcripción del clip antes de reproducirlo.

La app no envía a OpenAI los archivos de música, las letras ni las carátulas. Desde **Radio → Letra** puedes usar un LRC o TXT local. La copia que importes o sincronices se guarda en el móvil. La sincronización automática consulta LRCLIB, Unison y lyrics.ovh con los datos del tema. Puedes cambiar el modo en **Ajustes → Letras sin conexión**.

## Comprobar la integración en la JVM sin gastar saldo

Usa un JDK 17 o posterior, una copia de [org.json](https://repo.maven.apache.org/maven2/org/json/json/) y el archivo [nv-websocket-client 2.14](https://repo.maven.apache.org/maven2/com/neovisionaries/nv-websocket-client/2.14/nv-websocket-client-2.14.jar). Ajusta las rutas y ejecuta desde la raíz del proyecto.

```sh
JSON_JAR="$HOME/Downloads/json.jar"
WS_JAR="$HOME/Downloads/nv-websocket-client-2.14.jar"
OUT="$(mktemp -d)"
SRC="app/src/main/java/es/ivsu/ondia"
javac --release 8 -encoding UTF-8 -cp "$JSON_JAR:$WS_JAR" -d "$OUT" "$SRC/DirectVoice.java" extras/test-dj/TestDirectVoice.java
java -cp "$OUT:$JSON_JAR:$WS_JAR" es.ivsu.ondia.TestDirectVoice
```

La prueba reproduce en memoria mensajes de Responses y Realtime. Comprueba los campos enviados, la omisión de rutas y credenciales, los guiones repetidos, los eventos de voz, los errores y la cabecera WAV. Verifica las 120 combinaciones de voz, acento y expresividad, la elección de modelo y la secuencia `session.update` → `session.updated` → `response.create` al cambiar la velocidad. No usa una clave válida ni establece conexiones. Para valorar el timbre, el acento y la naturalidad hace falta escuchar una prueba real.
