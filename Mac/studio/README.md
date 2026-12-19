# Motor de voz local de Ondia 1.7

La instalación se inicia desde **Mi DJ → Voz del DJ → Estudio de voces → VoxCPM2 en este Mac**. La descarga de varios gigabytes es opcional. Se necesita un Mac con Apple Silicon y macOS 14 o posterior. El objetivo es usar Metal a través de PyTorch MPS. Si MPS no está disponible, se puede intentar la generación por CPU, mucho más lenta. Se recomiendan 16 GB de memoria como mínimo. La latencia depende del equipo, del texto y de la cola.

## Archivos y procedencia

- [OpenBMB VoxCPM 2.0.3](https://github.com/OpenBMB/VoxCPM/tree/2.0.3) y [VoxCPM2](https://huggingface.co/openbmb/VoxCPM2/tree/7936080b41163874f38610f46f438e2c0757f9fd) tienen licencia Apache 2.0. El instalador comprueba el SHA-256 de los seis archivos de inferencia. Las huellas están en `install.cjs`. No se descarga código de tokenización del repositorio del modelo.
- El instalador usa [uv 0.11.11](https://pypi.org/project/uv/0.11.11/) de Astral, obtenido con huella fija de PyPI. Instala CPython 3.11 de [python-build-standalone](https://github.com/astral-sh/python-build-standalone) en una carpeta privada. El entorno de voz se prepara con los binarios arm64 y universales de `requirements.txt`. Las descargas de Python y de sus paquetes requieren acceso a Astral, GitHub y PyPI. Las licencias de las dependencias forman parte de sus respectivas distribuciones. Se instalan solo los componentes utilizados por la inferencia.
- La referencia de Luna en `luna-ref.wav` procede del audio sintético `ui/voces/luna.wav` generado por descripción con VoxCPM2, sin grabaciones de una persona. Se convirtió a PCM mono de 16 kHz para el condicionamiento. Los demás perfiles iniciales se diseñan al solicitarlos y conservan la primera referencia.
- El protocolo del servidor es compatible con el catálogo y la síntesis de [VoiceStudio](https://github.com/debpalash/VoiceStudio). El cliente de Ondia puede utilizar ese programa como servicio externo independiente. El modo integrado llama a VoxCPM2 directamente.

## Grabaciones de referencia

Se admite una grabación propia o autorizada de hasta 120 segundos. El Mac convierte una copia temporal a PCM mono de 16 kHz con afconvert. El selector calcula la duración por muestras, compara la energía, la saturación y la variación de la señal en ventanas de 20 ms y favorece los cortes cerca de las pausas. Si la toma ya cabe, se conserva salvo silencios largos en los extremos. Para tomas más largas se buscan hasta cinco opciones de un máximo de 15 segundos. Cada opción se reconstruye como WAV sin las etiquetas del original. Es una estimación acústica. No separa distintos locutores ni elimina la música.

La escucha, la síntesis de prueba y el perfil aceptado usan el mismo recorte. Cambiar de opción invalida la síntesis anterior. Al guardar, descartar o salir de la edición se liberan las alternativas. La selección se realiza sin conexión ni nuevas descargas.

## Prioridad y cancelación

El catálogo y la síntesis del Mac usan una conexión directa entre el reproductor y el motor local. La API de red se utiliza cuando compartes la voz con Android o conectas un servicio externo. La cola admite un único cálculo activo. Las pruebas, el diseño de una voz y las intervenciones manuales se atienden antes que los trabajos automáticos. Solo se retoma un trabajo interrumpido si el reproductor aún lo necesita.

Un canal privado entre Node y Python entrega la cancelación al modelo por identificador. El motor consulta ese canal durante la inferencia, notifica su avance y puede seguir cargado para la petición siguiente. Si no confirma la cancelación, se detiene el proceso. Hay límites independientes para la carga, la inactividad y la duración total de la generación. El siguiente uso vuelve a cargar el motor si hace falta. Se conserva en memoria como máximo una referencia de un perfil guardado, identificada por una huella del audio.

## Datos locales

Los motores, las referencias y los perfiles se guardan bajo `~/Library/Application Support/Ondia/Estudio`. Los ajustes y las credenciales se gestionan desde el proceso principal. Activa el uso compartido solo en una red privada de confianza. La conexión HTTP local carece de cifrado. El servicio se limita a una dirección IPv4 seleccionada y una clave de sesión. La API ofrece únicamente el catálogo y la síntesis. No permite descargar archivos de referencia, cambiar perfiles, instalar motores o acceder a la música. Las peticiones de síntesis pueden incluir datos privados del guion.

La síntesis se procesa en serie. Un proceso Python recibe instrucciones por entrada estándar y devuelve WAV mono de 48 kHz. El modelo se libera tras ocho minutos de inactividad. Al cancelar, el reproductor descarta la locución y evita que se reproduzca tarde. Los perfiles personalizados se eliminan por separado del modelo.

## Pruebas

Ejecuta `npm test` en la carpeta Mac. Las pruebas de `test/priority.test.cjs` cubren la interrupción de la precarga, los saltos y el uso de una voz guardada. Las de `test/engine.test.cjs` comprueban el protocolo y la recuperación. Las pruebas unitarias del procesamiento de voz se ejecutan con un Python que tenga NumPy y SoundFile mediante `python3 test/studio_worker.py`. En macOS comprueba también el primer arranque, la descarga, el botón de prueba, el cambio de perfil, el envío por red privada y la cancelación durante una locución. La validación en Linux no cubre Metal, la reproducción física, la autorización del cortafuegos de macOS ni el rendimiento de cada Mac.
