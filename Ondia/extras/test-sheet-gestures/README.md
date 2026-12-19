# Cierre de menús con un gesto

Ejecuta desde la raíz de Ondia con Python 3, Playwright y Chromium instalados.

```sh
python3 extras/test-sheet-gestures/gestures.py
```

Puedes indicar la ruta de Chromium con `CHROMIUM_BIN` y guardar capturas del arrastre con `SHOTS_DIR`. La prueba carga los archivos web y las canciones de demostración de la aplicación. Emula el puente de Android y envía eventos táctiles de Chromium mediante CDP. No necesita servidor, credenciales ni red.

Comprueba el desplazamiento bajo el dedo en los nueve estilos, la cancelación y el cierre por distancia o velocidad. Verifica el comportamiento de la cola, las listas con desplazamiento propio, los controles de formulario, la selección de texto, la navegación durante el gesto, Cast, la confirmación de borrado y el submenú de letras. También comprueba pantallas pequeñas, orientación horizontal y movimiento reducido.

Para comprobar además los gestos del reproductor, ejecuta `python3 extras/test-gestures/gestures.py`.
