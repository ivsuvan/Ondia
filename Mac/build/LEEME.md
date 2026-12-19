# Preparar Ondia para macOS

Para escuchar música basta con descomprimir la app y copiar **Ondia.app** a Aplicaciones. Este directorio es para quien quiera reconstruir el paquete desde el proyecto.

## Crear un ZIP nuevo

La arquitectura de destino es arm64. El reproductor usa Electron para macOS 13 o posterior. El complemento de las voces locales está compilado para macOS 14. Para usar todas las funciones conviene tener macOS Sonoma 14 o posterior. Necesitas Rust 1.90, Python 3.10 o posterior, Node.js 24 con npm, curl, unzip y zip. Para firmar en un Mac se utiliza codesign. En Linux x86_64 se descarga el ejecutable de firma rcodesign 0.29.0.

Abre la terminal en la raíz del proyecto, junto a `package.json`, y ejecuta estos comandos.

```sh
rustup target add wasm32-unknown-unknown
bash ../engine/build-mac.sh
npm ci --omit=dev
python3 model-runtime/fetch.py
python3 build/package.py
```

El ZIP aparecerá junto a la carpeta del proyecto con el nombre `Ondia-Mac-2.0.0-arm64.zip`. Puedes cambiar la ruta mediante `--dest` y la carpeta de descarga con `--cache`. Si modificas `icon.svg`, instala Inkscape y añade `--new-icon` al comando de empaquetado. El proyecto ya trae `build/Ondia.icns` con los tamaños Retina.

Se descarga la [distribución oficial de Electron 45.7.0](https://github.com/electron/electron/releases/tag/v45.7.0) para Apple Silicon. El script comprueba la huella SHA-256 de la distribución antes de descomprimirla. En Linux aplica el mismo control a [Apple Codesign 0.29.0](https://github.com/indygreg/apple-platform-rs/releases/tag/apple-codesign%2F0.29.0). La caché se puede reutilizar en compilaciones posteriores.

Tras la descarga, la carpeta `model-runtime` contiene el módulo de síntesis de voz arm64 y sus bibliotecas. El script conserva estos archivos dentro de `Contents/Resources/app`, junto al código y las dependencias de ejecución. La carpeta de compilación, las pruebas y los archivos locales de entorno se excluyen.

## Comprobar la distribución

La firma ad hoc permite verificar la integridad del código. Este proceso no acredita la identidad del desarrollador con un certificado Developer ID ni envía la aplicación a Apple para su notarización.

El verificador incluido comprueba las páginas SHA-256 de los binarios Mach-O, los sellos de recursos y las referencias entre los componentes de la app. También comprueba la integridad del ZIP, los enlaces simbólicos y los permisos de ejecución. En macOS se añade la validación con la herramienta de Apple. Para repetirla tras descomprimir el ZIP en el Mac, abre una terminal en la carpeta que contiene la app.

```sh
codesign --verify --deep --strict --verbose=2 Ondia.app
codesign --display --verbose=2 Ondia.app
```

La validación de integridad no sustituye a una prueba de reproducción y síntesis en el Mac. Para conocer las opciones de la primera apertura, consulta la [guía de Apple](https://support.apple.com/es-es/102445).

