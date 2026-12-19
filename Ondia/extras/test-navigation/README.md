# Regresión de la interfaz Android

Estas pruebas se ejecutan desde la raíz de Ondia con Node, Playwright y Electron. Usan un catálogo ficticio, interceptan los mensajes enviados al servicio de Android y bloquean la navegación de red. No requieren claves, modelos ni una cuenta.

```sh
node extras/test-navigation/navigation.cjs
```

Para probar el HTML y los recursos extraídos de un APK, define `TEST_PATH` con la ruta absoluta de `assets/index.html`. La variable opcional `SHOTS_DIR` indica dónde guardar las capturas de depuración. `ELECTRON_BIN` permite elegir otro ejecutable de Electron.

## Cobertura

El recorrido comprueba temas claro y oscuro en 320 × 680, 390 × 836 y 720 × 360 píxeles. Revisa los desbordamientos horizontales, la visibilidad de los controles del reproductor y los errores de ejecución.

- **En el aire** permite cambiar la cola, programar la pausa, abrir las letras y saltar a un verso. Las pruebas verifican la posición enviada al servicio y el ajuste de sincronización.
- **Biblioteca** conserva la búsqueda, los filtros, el acceso a tandas, las operaciones con listas y estilos, la importación de música y las conexiones a servidores. La sincronización de Subsonic se simula mientras se escribe en la otra fuente.
- **Mi DJ** conserva la frecuencia de intervención, volumen y pautas personales. El recorrido abre los motores de voz, cambia la voz de Android y configura ElevenLabs con guion de OpenAI sobre un catálogo simulado. Verifica que se mantienen las 51 claves predeterminadas de Ondia 1.16 en el formulario enviado al servicio.
- **Ajustes** incluye búsqueda, retorno desde Fuentes, controles de sonido, apariencia, claves, voces, análisis, personalización de emisora y sincronización de letras.
- **Mezcla al ritmo** se prueba desactivada, activada y con una transición simulada. Se validan unidades, límites, BPM, cambios de ajustes y restablecimiento. Las sesiones sin conexión mantienen los controles de mezcla y las restricciones del modo de viaje.

## Comparar con la versión anterior

Descomprime los recursos de ambos APK en directorios separados y pasa las dos carpetas al comparador. Si omites la segunda, se utiliza la carpeta de recursos del proyecto.

```sh
node extras/test-navigation/compare.cjs /ruta/anterior/assets /ruta/actual/assets
ONDIA_116=1 TEST_PATH=/ruta/anterior/assets/index.html node extras/test-navigation/navigation.cjs
TEST_PATH=/ruta/actual/assets/index.html node extras/test-navigation/navigation.cjs
```

El comparador detecta cambios en nombres literales de acciones, eventos, mensajes y opciones. Un cambio intencionado de identificador también dispara la revisión. El recorrido de referencia avisa del recorte de títulos largos existente en la cuadrícula horizontal de 1.16. En la nueva interfaz se exige que el reproductor quepa en pantalla.

El puente nativo y el audio están simulados. Para evaluar el resultado sonoro hay que ejecutar las pruebas de audio y escuchar las transiciones en Android. Los ensayos específicos de sesiones, notificaciones y catálogo de voces están en las carpetas `test-trips-ui`, `test-pill-ui` y `test-eleven-ui`.

