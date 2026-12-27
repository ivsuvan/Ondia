# Detección local de canto en Ondia

El modelo de 45.396 bytes identifica tramos de canto o voz en una mezcla musical. Solo sirve como ayuda para montar las presentaciones. Las guitarras, las cuerdas o una voz muy baja pueden confundir al detector.

Se procesa hasta medio minuto inicial de PCM mono a 16 kHz. Cada 512 ms se calculan 210 medidas del espectro y su variación temporal con FFT de 512 muestras y ventana de Hann. Una red densa de dos capas ocultas de 48 y 16 unidades ReLU y salida sigmoide estima la presencia de voz. Las dos versiones de la aplicación usan los mismos coeficientes float32 en orden little endian. Se descartan ventanas silenciosas. La decisión exige dos detecciones altas próximas y protege también los indicios anteriores. El valor cero indica que el comienzo debe dejarse libre. Un resultado negativo indica falta de una estimación acústica. En ese caso aún puede usarse una letra con tiempos.

El entrenamiento usó mezclas simuladas con distintos niveles, velocidades, reverberación, filtros y ruido. Se reservaron ocho clips de siete intérpretes ausentes del entrenamiento para pruebas. Se utilizaron las tres maquetas de Ondia, los fondos de su cabina y ejemplos de voz sintética de Kokoro y Piper. El resto del material utilizado se identifica a continuación. El paquete contiene el modelo entrenado y el código de inferencia. Las grabaciones de los conjuntos de datos quedan fuera de la distribución.

## Créditos

- R. M. Bittner, K. Pasalo, J. J. Bosch, G. Meseguer-Brocal y D. Rubinstein, 2021. [vocadito. A dataset of solo vocals with f0, note, and lyric annotations](https://doi.org/10.5281/zenodo.5578807). Voces convertidas a mono a 16 kHz, seleccionadas con marcas de frecuencia fundamental y mezcladas con bases instrumentales. [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- [LibriSpeech SLR12](https://www.openslr.org/12/), V. Panayotov, G. Chen, D. Povey y S. Khudanpur. Lecturas de Garth Comira, Anders Lankford y Heather Barnett. [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- [Vibe Ace](https://freemusicarchive.org/music/Kevin_MacLeod/Jazz_Sampler/Vibe_Ace) y [Dance of the Sugar Plum Fairy](https://freemusicarchive.org/music/Kevin_MacLeod/Classical_Sampler/Dance_of_the_Sugar_Plum_Fairy), Kevin MacLeod. [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
- [Jazz Trumpet Loops Pack in F](https://freesound.org/s/77711/), Mihai Sorohan. [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
- [Accelerating snare drum](https://librosa.org/data/audio/snare-accelerate.txt), Brian McFee, basado en una [muestra de sakebeats](https://freesound.org/people/sakebeats/sounds/176345/) bajo CC0. [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- [Hungarian Dance No. 5](https://musopen.org/music/43805-hungarian-dance-no-5-in-f-sharp-minor-woo-1-string-orchestra-arr/), Brahms, US Army Strings. Dominio público.

Los ejemplos de voz hablada e instrumentos proceden de la colección de ejemplos de librosa. Se remuestrearon y combinaron en ventanas de duración breve. Las condiciones de atribución anteriores corresponden a las obras de origen. Sus autores no patrocinan ni avalan Ondia.
