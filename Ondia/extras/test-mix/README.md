# Mezcla al ritmo en Android

Desde la raíz del proyecto, con Python 3, JDK 17 y el JAR de org.json de las pruebas de DJ, ejecuta `python3 extras/test-mix/run.py /ruta/json.jar`.

El programa compila el código de mezcla del servicio, la precarga, las curvas, la ganancia y la velocidad con un reloj y reproductores virtuales. Simula pistas locales, sesiones guardadas y fuentes remotas. Prueba los límites de tempo con distintas velocidades, la corrección de un retraso inicial, las cancelaciones, los errores, el relevo sin volver al inicio y la recuperación del tempo. No abre conexiones ni reproduce audio real.

También comprueba los datos que recibe el rodillo de carátulas. Durante cada mezcla, el progreso sigue la posición de salida y el tiempo restante refleja la velocidad de reproducción. Se comprueban el punto de igual volumen, los identificadores de ambas canciones y la posición de la entrante en la cola. Al ocultar la pantalla dejan de enviarse los eventos `mixFrame`. Al volver, el estado incluye el progreso actual.

`TestBeatMix`, en la carpeta de pruebas del DJ, verifica el cálculo de las fases y la potencia de los fundidos. Las pruebas de precarga del DJ comprueban que se conserva el audio preparado y que el mezclador respeta los turnos, también durante las sesiones sin conexión.

## Comprobación en un teléfono

1. Activa **Ajustes → Mezcla al ritmo**, selecciona ocho segundos y un límite del 12 %. Desactiva las intervenciones para oír el primer cruce. Si conservas la biblioteca de demostración, deja pasar del segundo tema al tercero.
2. Verifica los dos BPM en el reproductor. Al terminar el primer tema, la posición de la canción siguiente debería mostrar los segundos que ya han sonado. Comprueba que se recupera la velocidad elegida sin repetir el inicio.
3. Repite con las intervenciones activadas, con una sesión guardada en modo avión y después con dos archivos del servidor. Una intervención prevista debe conservar la entrada de la canción. Con un pulso incierto se usa un fundido sin acelerar.
4. Mientras se mezclan, comprueba que la carátula y el texto de la siguiente canción entran juntos. Oculta la aplicación y vuelve antes del relevo. El rodillo debe continuar en el punto de la mezcla que suena. Pausa, cambia la posición o sustituye el tema siguiente para cancelar el cruce. Si avanzas directamente a la pista entrante, comprueba que sigue sonando desde el punto que había alcanzado y que su carátula se queda en primer plano.
5. Activa **Mezclar BPM muy distintos** y escoge el margen del 8 %. Pasa de la primera muestra de 84 BPM a la tercera de 122 BPM. Si se detectan ambos ritmos, el indicador debe mostrar una relación 2:3 y la pista de 122 BPM debe acelerar hasta los 126 BPM antes de recobrar la velocidad normal. En un par sin relación sencilla dentro del margen, como 68 y 186 BPM, comprueba el relevo breve sobre un pulso común sin cambiar la velocidad.
6. Desactiva **Mezclar BPM muy distintos**. Si los ritmos quedan demasiado alejados, volverá el fundido sin ajuste de tempo. Un cambio de cola o de modo de repetición debe retirar la preparación que ya no corresponda.

La sincronía acústica real depende de los descodificadores, de la salida utilizada, de la estabilidad del tempo y de que el segundo reproductor esté preparado. En caso de fallo de precarga se conserva el cambio de canción normal.

