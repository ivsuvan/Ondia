# Voces locales de Ondia para Apple Silicon

Los modelos se instalan desde la propia aplicación. En la primera descarga se necesita conexión a GitHub o el archivo original del modelo sin descomprimir. Una vez instalado, el sintetizador se ejecuta en un proceso local de Electron. Selecciona también la escritura local del guion si quieres evitar la consulta a una API de texto.

## Paquetes de datos

- [Kokoro 82M v1](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2) es la conversión multilingüe de [hexgrad](https://huggingface.co/hexgrad/Kokoro-82M), Apache 2.0. Incluye estilos de voz de distintos idiomas. Ondia habilita los tres timbres en español, Dora, Álex y Santa. El acento varía según el timbre. La descarga ocupa unos 350 MB y se requieren 800 MB libres para instalarla.
- [Piper SHARVARD INT8](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-es_ES-sharvard-medium-int8.tar.bz2) incluye dos voces en castellano de España. [Corpus SHARVARD](https://datashare.ed.ac.uk/handle/10283/574), C. Mayo, M. Cooke, V. Aubanel y M. L. García Lecumberri, LISTA Consortium, 2013, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/). La descarga ocupa unos 23,5 MB y se requieren 70 MB libres.

Ondia verifica la longitud y el SHA-256 de los dos paquetes, tanto si usa la descarga integrada como si eliges un archivo local. La instalación utiliza el programa tar de macOS. El programa solo activa el modelo tras comprobar que están presentes sus archivos.

## Preparar el motor de voz

Desde la carpeta `Mac`, ejecuta `python3 model-runtime/fetch.py`. El script verifica el archivo npm y cada uno de los tres componentes que va a extraer. Si tienes el paquete original, puedes usar `python3 model-runtime/fetch.py --archive /ruta/paquete.tgz`. Los binarios quedan fuera del control de versiones.

## Motor incluido

Se han usado los tres archivos nativos necesarios de [sherpa-onnx-darwin-arm64 1.13.8](https://www.npmjs.com/package/sherpa-onnx-darwin-arm64/v/1.13.8). Estos archivos se firman junto con la app. El SHA-256 del archivo npm original antes de la firma es `e1abc1d9676478996574de922e55714d80b4500b860bc4e7349aa01cd0ea4929`. Los pesos de voz son independientes del motor.

- [sherpa-onnx 1.13.8](https://github.com/k2-fsa/sherpa-onnx/tree/v1.13.8), equipo Next-gen Kaldi. Véase LICENSE-sherpa.
- [ONNX Runtime 1.28.2](https://github.com/microsoft/onnxruntime/tree/v1.28.2), Microsoft. Véanse LICENSE-onnxruntime y ThirdPartyNotices-onnxruntime.txt.
- [eSpeak NG](https://github.com/espeak-ng/espeak-ng), empleado para la conversión fonética en español. Véase LICENSE-espeak-ng.

Se conserva esta versión de sherpa-onnx porque admite la conversión fonética con los datos de eSpeak NG incluidos en los archivos originales. Las versiones 2.0 cambian el modo de proporcionar fonemas y requieren ajustes antes de poder sustituir este motor.

## Ensayo de instalación y síntesis

Desde la carpeta del proyecto, ejecuta `node --test test/models.test.cjs`. Si tienes los dos archivos .tar.bz2 originales en una carpeta, ejecuta `ONDIA_TEST_MODEL_PACKS="/ruta/a/los/modelos" node --test test/models.test.cjs`. El ensayo opcional instala cada modelo en un directorio temporal, comprueba la recuperación al reiniciar y elimina sus archivos. En un Mac con Apple Silicon comprueba además la generación de audio PCM de las cinco voces.

