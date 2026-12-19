# La sesión de muestra

Ondia incluye tres temas instrumentales breves para probar la radio sin añadir archivos. Los nombres artísticos y los álbumes son ficticios. El script compone la música a partir de secuencias de notas y genera todos los sonidos con osciladores, ruido y filtros. No descarga canciones ni utiliza muestras de terceros.

| Archivo | Título | Artista | Álbum | BPM | Duración |
|---|---|---|---|---:|---:|
| 1.mp3 | La luz del patio | Sira Nilo | Domingo de miel | 84 | 60,000 s |
| 2.mp3 | Kilómetro azul | Doble Prisma | Noche orbital | 108 | 55,556 s |
| 3.mp3 | Sal en el aire | Cala Ámbar | Islas de papel | 122 | 57,049 s |

Las duraciones corresponden al audio decodificado. Algunas aplicaciones cuentan también el relleno del codificador MP3.

## Regenerar las pistas

La app lleva los MP3 ya preparados. Solo necesitas este procedimiento si quieres modificar la música. Instala Python 3.10 o posterior y FFmpeg con el codificador libmp3lame. Abre una terminal en la raíz del proyecto y ejecuta estos comandos en un entorno virtual Python.

```sh
python -m pip install numpy scipy
python extras/musica.py
```

El comando sobrescribe los tres MP3 de `app/src/main/assets/demo/`. Para regenerar una sola pista, añade su número, por ejemplo `python extras/musica.py 2`. Si cambias los nombres, el tempo o el número de compases, actualiza también `tracks.json`.

Las funciones `patio`, `carretera` y `sal` definen los arreglos. En las melodías, cada tupla indica el inicio en pulsos dentro del compás, la altura MIDI y la duración en pulsos. Cada compás tiene cuatro pulsos. La clase `Sesion` gestiona mezcla, panorámica, reverberación, eco y atenuación al golpe de bombo. FFmpeg codifica en estéreo a 44,1 kHz y 128 kb/s con etiquetas ID3.

## Fondos del DJ

Cada intervención tiene su propio fondo sin voces. Los tres archivos de 28 segundos se generan en estéreo a 44,1 kHz y 128 kb/s con las mismas dependencias. El reproductor desvanece el fondo al terminar la voz. Ejecuta `python extras/fondos.py` para regenerar los tres MP3 incluidos en `app/src/main/assets/booth/`.
