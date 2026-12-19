# Precarga y caché de streaming en Android

En **Ajustes → Conexión**, activa **Guardar música en caché** para reutilizar las canciones que reproduces. Funciona aunque la precarga esté desactivada. Cuando una pista pasa a sonar, Ondia completa en segundo plano los tramos que falten, incluso si adelantas o retrocedes. Solo guarda la copia definitiva cuando dispone de todos los bytes. Los temas de la cola pendientes de reproducción permanecen en la precarga temporal.

Conserva la cuenta y el catálogo para volver a escuchar los temas guardados. Puedes elegir un límite de 1, 5, 10 o 25 GiB o dejar que Ondia guarde música mientras quede espacio libre. Al alcanzar el límite, salen primero los temas que llevan más tiempo sin sonar. Desactivar el ajuste suspende el uso de las copias y las mantiene en el móvil. **Vaciar caché** elimina las copias y descargas parciales de streaming. Conserva los archivos locales, la precarga y las sesiones sin conexión.

## Precarga temporal

En **Ajustes → Conexión**, la opción de precarga admite tres o cuatro posiciones de la cola. También puedes desactivarla. Se seleccionan las cuatro siguientes de forma predeterminada. En una cola con dos temas locales y dos remotos solo se descargan los dos remotos. La repetición de una canción y el temporizador de fin de tanda limitan la ventana.

El servicio usa datos móviles cuando el teléfono está conectado por esa vía. Al pausar se cancelan las transferencias pendientes. Al mover canciones o saltar a otra parte de la lista, conserva las descargas completas que siguen en la ventana y da prioridad a la primera canción pendiente. El servidor de Ondia y Subsonic utilizan el mismo mecanismo.

Los archivos son temporales y privados. La reserva admite hasta 64 MiB por tema y deja libres al menos 64 MiB en el teléfono al estimar el espacio. Cada copia se mantiene mientras la necesiten la cola, un reproductor o el analizador. La pista actual puede seguir en caché cuando empieza a prepararse la siguiente ventana. Al cambiar de cuenta o renovar el catálogo se retiran las copias anteriores. Un tema demasiado grande, incompleto o sin espacio se intenta reproducir directamente desde el servidor. Los fallos de red se reintentan en segundo plano hasta dos veces por tema de la ventana.

Para escuchar un viaje completo sin red, utiliza **Sesiones sin conexión**. La precarga solo cubre las pistas que ya se han completado. Las carátulas, letras y voces pueden requerir sus propias conexiones.

## Pruebas

Desde la raíz del proyecto, con JDK 17 o superior y un JAR de org.json, ejecuta `bash extras/test-stream-cache/run.sh /ruta/json.jar`. Se usan datos inventados y un servidor HTTP en un puerto efímero del propio equipo.

El ensayo prueba Subsonic mediante POST y respuesta de longitud desconocida, los rangos HTTP del servidor Ondia, la rotación de credenciales, varios lectores, los saltos de posición y la cancelación con una respuesta bloqueada. Comprueba que los archivos truncados y demasiado grandes se rechazan. Al final apaga el servidor y verifica lecturas de las cuatro canciones. Las pruebas de JVM sustituyen las API de Android y no comprueban la decodificación del teléfono.

También verifica el relevo entre pistas, la recuperación de intervalos saltados y el aislamiento de las cuentas. Desactiva y vacía la caché durante transferencias bloqueadas, comprueba la recuperación de copias dañadas y fuerza la retirada del archivo más antiguo con un fichero disperso de 1 GiB. Tras apagar el servidor, abre de nuevo la caché y lee las dos fuentes con la precarga desactivada.

En un teléfono, prueba el avance tras completar la precarga y activar el modo avión. Comprueba que puedes buscar en las pistas preparadas y reordenarlas. Para probar cambios de lista, vuelve a conectar la red y salta a otra selección mientras se llena la ventana. El contador debe seguir el nuevo orden.
