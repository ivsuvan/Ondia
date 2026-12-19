# Sesiones y cola adaptable

Desde la raíz del proyecto ejecuta `python3 extras/test-session/run.py /ruta/json.jar` con el JDK y el JAR de org.json que utilizan las pruebas del DJ. La prueba ejecuta los métodos del servicio con almacenamiento y transporte simulados. Genera 200 temas y comprueba los cambios de lista, el historial de reproducción, los saltos por carátula, la desactivación del aleatorio y las peticiones manuales tanto para el tema siguiente como para el final de la cola.

`extras/test-dj/TestSessionOrder.java` utiliza las mismas instrucciones de compilación que el resto de las pruebas del DJ. Con veinte semillas comprueba que el tramo de mayor energía tiene un tempo medio superior al de apertura y respiro en una biblioteca sintética con metadatos de BPM y estilos variados. También comprueba la conservación de duplicados, los cambios de posición y el número de pistas cuyo perfil se consulta.

## Comprobación en el teléfono

1. Activa **Aleatorio DJ** y pulsa **Aleatorio** en una lista con distintos estilos. Observa la indicación del ambiente. En una selección de veinte canciones, la primera corresponde a la apertura, la quinta a la subida, la décima a la cima, la decimocuarta al respiro y la decimoséptima al cierre. Las colecciones largas tienen varios ciclos. El resultado musical depende de los estilos, del tempo y de la energía disponible.
2. Cambia de tramo tocando una canción de la cola. Comprueba que empieza la pista elegida, se conservan las anteriores y el DJ vuelve a preparar las siguientes. En el avance normal se protegen los doce temas previstos por el DJ.
3. Pide que una canción suene a continuación. Arrastra otra en la cola y elimina una tercera. Comprueba que se conserva la pista en curso. Cierra y abre la aplicación para verificar la recuperación de la cola.
4. Reproduce una lista completa. Añade una pista desde la biblioteca y quita otra aún no reproducida desde la lista. Las dos ediciones se deben reflejar en la cola. Al borrar la lista entera, la cola continúa de forma independiente. Los resultados de búsquedas y las sesiones descargadas mantienen su propia selección.
5. Desactiva **Aleatorio DJ**, vuelve a elegir el orden aleatorio y verifica que no cambia el orden de la cola al saltar de canción.
