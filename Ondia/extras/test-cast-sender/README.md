# Emisor de audio Cast en Android

La integración usa tres clases nuevas en el paquete `es.ivsu.ondia`. `CastSender` gestiona las búsquedas de Android y entrega las respuestas al hilo principal. `CastSession` se encarga de una conexión, sus temporizadores y el control del reproductor. `CastWire` codifica las tramas de Cast V2 y establece el canal TLS para el receptor que ha elegido el usuario. No hay nuevas dependencias de compilación.

## Integración con el servicio

Se crea un `CastSender(Context context, CastSender.Listener listener)` por servicio. Los métodos devuelven `void` y delegan la E/S de la sesión en hilos de trabajo.

| Método | Comportamiento |
| --- | --- |
| `scan()` | Empieza una búsqueda de `_googlecast._tcp.` por DNS-SD. Actualiza la lista al obtener o perder un anuncio. |
| `stopScan()` | Detiene NSD y mantiene los últimos identificadores. El servicio limita la búsqueda a 15 segundos. |
| `connect(String id)` | Conecta exclusivamente al receptor seleccionado en esa lista. Abre el Default Media Receiver `CC1AD845` o se une al que ya existe. |
| `load(String url, String mime, String title, String artist, long ms, long durationMs, boolean autoplay)` | Carga la URL efímera que entrega CastServer. Admite posición inicial, duración opcional y carga en pausa. Una nueva carga invalida los estados pendientes de la anterior. |
| `loadLive(String url, String mime, String title, String artist, boolean autoplay)` | Emite la mezcla como un canal `LIVE`. Omite la duración y la posición inicial. La mesa de Ondia lleva la cuenta de los segundos de cada tema. |
| `play()`, `pause()`, `seek(long ms)` | Controlan la sesión actual. Si todavía no se dispone de un `mediaSessionId`, se conserva la última intención de reproducción y posición. En directo se descartan las órdenes de búsqueda dirigidas al receptor. |
| `volume(int percent)` | Cambia el nivel entre 0 y 100 solo si el receptor permite regularlo y no está silenciado. Los valores fuera del intervalo se descartan. |
| `disconnect()` | Envía STOP únicamente a la sesión de audio propia conocida. Cierra los canales de aplicación y dispositivo. Un cierre intencionado no emite errores. |
| `release()` | Detiene la búsqueda y la conexión e invalida resultados pendientes. Se puede repetir. |

Todas las respuestas de `Listener` se entregan en el hilo principal.

- `onDevices(JSONArray rows)` entrega una instantánea de objetos con los campos `id` y `name`. El identificador es opaco.
- `onConnected(InetAddress receiver, InetAddress local)` indica que se ha abierto el canal de la aplicación. El proxy usa ambas direcciones para limitar el acceso a la canción.
- `onStatus(String playerState, long positionMs, String reason)` comunica `BUFFERING`, `PLAYING`, `PAUSED` o `IDLE`. El motivo solo se envía para `IDLE`. `FINISHED` permite avanzar a la siguiente pista, `CANCELLED` e `INTERRUPTED` señalan una parada, y `ERROR` indica un problema de reproducción. Cada informe se comprueba contra la carga en vigor antes de llegar al servicio.
- `onVolume(int percent)` comunica el volumen anunciado por el receptor al conectar y cuando cambia. El valor −1 identifica un nivel desconocido, fijo o silenciado. Un cambio de volumen nunca envía una orden de quitar el silencio.
- `onError(String message)` informa en español de una búsqueda fallida, un error al conectar o la pérdida del canal. Los errores de sesión cierran el transporte.

La apertura espera a que el receptor anuncie el canal multimedia. Tras el CONNECT a la aplicación se envía un GET_STATUS antes de LOAD, con un margen de 1,5 segundos para equipos antiguos que no contestan hasta recibir una pista. Los controles incluyen el `sessionId` real de la aplicación si está disponible. El `transportId` identifica el destino de las tramas y el `mediaSessionId` identifica la pista, incluso si vale cero.

El emisor espera una causa explícita de parada o una sustitución confirmada de la sesión. Durante el arranque se admiten respuestas vacías, avisos de volumen sin datos de aplicaciones y estados IDLE sin motivo. El emisor compara las direcciones IPv6 de la URL de audio por valor numérico sin alterar puerto ni ruta.

La cola y el avance de canciones pertenecen a Ondia. Cada LOAD pide al receptor que desactive la repetición. Las consultas de posición se programan cada segundo durante la reproducción y cada dos segundos en pausa, además de los anuncios espontáneos del receptor. Hay un PING cada cinco segundos y se cierra la sesión si falta PONG durante unos 16 segundos. El servicio puede aplicar plazos de conexión o carga más cortos.

## Red y confianza

El navegador NSD usa la API del sistema y resuelve los anuncios de uno en uno. Se prioriza IPv4 privada o de enlace local. También se admiten direcciones IPv6 locales únicas (ULA). Las IPv6 de enlace local necesitan una zona que no se puede trasladar a la URL del receptor. Desde API 33 se vincula el socket a la red indicada por NSD cuando está disponible. Los puertos válidos son los anunciados por el receptor entre 1024 y 65535. No se realizan búsquedas por rangos ni se aceptan direcciones de destino introducidas por la interfaz.

El control utiliza un contexto TLS exclusivo de cada conexión. Se comprueban vigencia, firmas presentes en la cadena y huella SHA-256 del certificado. La primera conexión confía en el receptor seleccionado en la red local. La huella se conserva en memoria hasta que el certificado caduca o se libera el emisor, con un máximo de 64 entradas. Este mecanismo no acredita el hardware ante Google. Se recomienda usar una red doméstica de confianza. Los valores predeterminados de TLS de Android permanecen intactos.

El audio viaja por HTTP local al receptor. El emisor solo acepta la IP numérica de la interfaz usada para esa conexión y un puerto alto, sin credenciales, parámetros ni fragmentos. CastServer entrega una ruta efímera para una pista o para la emisión y limita el acceso a la dirección del receptor. El control y el audio emplean conexiones distintas. La compatibilidad de cada formato depende del receptor.

## Verificación

Desde la raíz del repositorio en Linux, usa el SDK 36, un JDK 17 o posterior, Node.js, OpenSSL, Python 3 y las dependencias de Mac. Indica la versión instalada de las herramientas de compilación.

```sh
export ANDROID_JAR="$ANDROID_HOME/platforms/android-36/android.jar"
export LAMBDA_JAR="$ANDROID_HOME/build-tools/36.0.0/core-lambda-stubs.jar"
export JSON_JAR="$(mktemp -d)/json.jar"
curl -fsSL "https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar" -o "$JSON_JAR"
bash Ondia/extras/test-cast-sender/compile.sh
python3 Ondia/extras/test-cast-sender/nsd.py
bash Ondia/extras/test-cast-sender/run.sh
```

La primera prueba compila las tres clases con Java 8 y SDK 36. La segunda simula NSD en API 26, 32, 33, 34, 35 y 36, incluidas bajas, anuncios reiterados, selección de red y cancelación. Impide las conexiones de red antes de que empiecen. La tercera levanta un receptor TLS que escucha exclusivamente en 127.0.0.1, con certificados efímeros de prueba. Usa el esquema CastMessage de `castv2` y `protobufjs` instalados en la copia de Mac para contrastar la interoperabilidad del código Java.

Diecisiete escenarios cubren conexión nueva, sesión abierta, carga rechazada, cierre remoto, URL ajena al proxy, falta de PONG, parada, cambio de aplicación, lanzamiento rechazado y trama inválida. La prueba incluye estados transitorios de arranque, receptores que responden en pausa o sin confirmación previa, toma de control por otra aplicación, errores de descarga y cambios de volumen regulable, fijo o silenciado. También se ejercitan los controles durante una carga, saltos con estados retrasados, metadatos UTF-8, el fin natural, los certificados locales y el rechazo de cambios de huella. No se conecta a un Chromecast físico, no se envía audio fuera del equipo y no se genera ningún APK con estas pruebas.

Documentación de referencia de [DNS-SD de Android](https://developer.android.com/develop/connectivity/wifi/use-nsd) y [mensajes de reproducción de Google Cast](https://developers.google.com/cast/docs/media/messages).
