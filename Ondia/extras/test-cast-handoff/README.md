# Traspaso de reproducción a Google Cast en Android

Desde la carpeta que contiene el proyecto Android, ejecuta las dos pruebas con Java 17, Python 3 y el JAR de org.json. La segunda también requiere OpenSSL y Node.js.

```sh
python3 Ondia/extras/test-cast-playback/run.py /ruta/a/json.jar
bash Ondia/extras/test-cast-handoff/run.sh /ruta/a/json.jar
```

El primer ensayo usa un receptor simulado y el reloj de la app. En **Emitir como radio** comprueba que tres pistas consecutivas comparten una sola emisión, que el DJ se programa una vez por pista y que tanto la música como la voz y los fondos se dirigen a la misma mesa. También cubre pausa, búsqueda, fallo del codificador, reconexión y cierre inesperado del canal.

El segundo ensayo comprueba la conexión TLS. El receptor usa `castv2` 0.1.10 y `protobufjs` 7.6.6 de la instalación de Ondia para Mac. Para trabajar solo con Android también se pueden instalar en una carpeta temporal con npm y definir `ONDIA_CAST_TEST_MODULES` con la ruta absoluta a su directorio node_modules.

El ensayo TLS usa el código de CastSession, CastWire, CastPlayback y los métodos de RadioService que gestionan el traspaso. El receptor de pruebas escucha solo en la dirección de bucle local con un certificado efímero. Se simulan el descubrimiento, las APIs de Android, el reloj del reproductor y el servidor de audio. Se comprueba que la salida local permanezca apagada y que el cursor se conserve al volver al receptor.

La prueba cubre estados iniciales sin motivo, respuestas vacías durante la carga, una pausa inicial seguida de una pérdida de conexión, inicio normal y tardío, reanudación, pausas intencionadas, pérdida de foco, cambios de posición, errores repetidos, parada y retirada de la notificación por inactividad. Al probar los mismos tres primeros casos en 1.23, la aplicación olvidaba el receptor y volvía al móvil.

En los dos escenarios TLS de radio, el receptor informa de un tiempo de emisión de 2.113 segundos. La pista se mantiene en el segundo 37, incluso tras perder el enlace y reanudar. Se verifica que el mensaje de carga indica `LIVE`, sin duración ni tiempo de inicio, y que el teléfono nunca envía una orden `SEEK` al receptor.

Para comprobar el propio flujo de audio, `bash Ondia/extras/test-cast-integration/run.sh /ruta/a/json.jar` valida el envío por HTTP con FFmpeg. Estas pruebas son complementarias a una comprobación física con cada modelo de receptor.
