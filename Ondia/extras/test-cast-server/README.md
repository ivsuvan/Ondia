# Audio de Ondia para Cast

El teléfono comparte el audio con la dirección IP del receptor conectado, también cuando la música procede de Subsonic o de un servidor de Ondia. Al desconectar cierra el puerto y cancela las transferencias.

En directo, una ruta aleatoria permanece abierta durante la emisión y transporta los bloques de audio codificado. El receptor puede consultar las cabeceras con `HEAD` sin consumir la mezcla. Cada `GET` se incorpora al directo, incluso si pide un rango. El servidor omite la longitud total y anuncia `Accept-Ranges: none`.

Al enviar una canción original se conserva su formato y su compatibilidad depende del receptor. Al cambiar de tema se sustituye la ruta y se cortan las transferencias de la pista anterior.

En **DJ por pistas**, el teléfono publica cada locución preparada como un archivo independiente con longitud conocida. El receptor puede consultar la duración y pedir rangos. Cuando comienza la canción presentada, el móvil revoca el acceso a la locución.

El receptor recibe audio por HTTP dentro de la red local. Elige un receptor conocido y una red de confianza. Las direcciones del servidor de música, las claves de acceso y las rutas de los archivos permanecen en el móvil.

Si Subsonic omite la longitud, el móvil intenta medir la pista durante la preparación y reutiliza los datos leídos. Si la medida sigue pendiente, solo usa el tamaño del catálogo cuando coincide el formato original y no hay señales de transcodificación. Con catálogos antiguos o transferencias largas sin tamaño conocido, el receptor puede limitar los saltos hasta que se reciba la pista completa.

## Prueba local

Desde la raíz del proyecto Android, con JDK 17 o posterior y org.json, ejecuta `bash extras/test-cast-server/run.sh /ruta/json.jar`. Los sockets utilizan exclusivamente direcciones de loopback y los servicios simulados tienen credenciales ficticias.

Se comprueban las peticiones GET, HEAD y OPTIONS, las cabeceras CORS del receptor, los rangos abiertos, cerrados y de sufijo, las respuestas sin tamaño, una transcodificación y las direcciones IPv6 comprimidas. Se verifica que las señales de diagnóstico distingan una petición de audio de una entrega de bytes, que la detección del formato reutilice la conexión de música y que una segunda IP quede excluida. Al retirar una emisión se comprueba que dos lectores que esperan el siguiente bloque de audio salgan de la espera.

Con FFmpeg instalado, ejecuta también `bash extras/test-cast-integration/run.sh /ruta/json.jar`. Un receptor TLS simulado solicita música local y de un servidor Subsonic de prueba, pasa al directo y vuelve a una pista original. También pide una locución en MP3 y otra en WAV. Comprueba los bytes de ambas, decodifica cada pista y simula pausa, búsqueda y reanudación antes de marcar su final. El ensayo prepara una muestra AAC de ocho segundos con FFmpeg a partir de dos temas de demostración y una voz sintética. Después verifica la entrega por HTTP, la decodificación y las diferencias entre los controles de pista y radio.

Al añadir la ruta al JAR de Jump3r como segundo argumento, el ensayo repite el traspaso con MP3. Usa `AirMixer`, `AirPcm` y `AirMp3` de la app para emitir la voz y dos canciones a distinta velocidad en un fundido de dos segundos. Compara la suma de las tres entradas con el sonido decodificado en destino y exige que cada capa supere el error de reconstrucción en al menos 6 dB durante el fundido. FFmpeg sustituye al decodificador de Android. La temporización en el teléfono y el comportamiento de un altavoz físico requieren pruebas aparte.
