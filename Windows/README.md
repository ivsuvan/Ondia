# Ondia para Windows · 2.4.0

Primera versión de escritorio para Windows x64, con ventanas WPF y el motor de audio de Ondia compilado como DLL de Rust. El ejecutable autocontenido incorpora .NET 8. Para abrirlo, extrae el ZIP y ejecuta Ondia.exe. La aplicación no lleva firma Authenticode.

## Primeros pasos

- En **Biblioteca**, arrastra archivos o carpetas, pulsa Añadir música o usa Ctrl + O. La app indexa tus archivos y guarda una copia de las carátulas. Los originales se quedan en su ubicación.
- En **Conexión**, escribe la URL HTTPS completa de Subsonic, incluido el puerto si procede, el usuario y la contraseña. Esta versión consulta search3 con paginación y reproduce mediante stream. Usa una conexión directa sin redirecciones en las consultas de la biblioteca.
- En **Radio**, busca emisoras mediante Radio Browser o guarda un enlace HTTPS directo al audio. Las favoritas y las escuchas quedan en el equipo. La radio en directo omite el DJ y la mezcla entre temas.
- En **Mezcla**, elige una transición de 0, 4, 8, 12 o 16 segundos y activa la nivelación. El motor analiza los primeros 30 segundos de cada archivo local al prepararlo. Para las fuentes remotas aprovecha los BPM disponibles en los metadatos. Cuando falta un pulso fiable aplica un fundido.
- En **Mi DJ**, elige la frecuencia y las voces instaladas en Windows o usa OpenAI o ElevenLabs. Guarda los ajustes antes de probar una voz. La app prepara la locución en segundo plano e intenta lanzarla sobre los últimos 4,5 segundos del tema. Si la voz aún no está lista, continúa la música.
- En **Listas**, importa M3U de archivos ya indexados o pide una selección al modelo de guion. Desde el menú de cada tema puedes añadirlo a una lista, moverlo en la cola y editar sus etiquetas.
- En **Letra**, lee el texto incrustado, abre archivos LRC o TXT o deja un LRC con el nombre de la canción en la misma carpeta. Pulsa una línea con tiempo para ir a ese punto.
- En **Estadísticas**, consulta el historial y abre Wrapped para recorrer tarjetas. Se reproducirá música de tu biblioteca durante la historia. Las imágenes se exportan como PNG sin audio.
- En **Personalizar**, elige entre ocho diseños. Surco hace avanzar la aguja hasta el borde de la etiqueta. En iPod Classic, gira la rueda del ratón sobre el control circular para buscar en la canción.

## Datos y servicios

Ondia conserva la biblioteca, la posición y las preferencias en `%LOCALAPPDATA%\Ondia`. Las claves y la contraseña de Subsonic se protegen mediante DPAPI para el usuario actual de Windows. Los nombres, las rutas, las URL de radio, los metadatos, las letras y las estadísticas se guardan en local. Evita pegar credenciales en las URL.

El guion admite un endpoint HTTPS compatible con Chat Completions. Sin configurarlo, las presentaciones utilizan frases breves locales. Con guion externo se envían los metadatos de los temas y las instrucciones de personalidad. Las solicitudes de listas usan una muestra de hasta 450 temas. Traducir envía la letra al proveedor de guion tras confirmar. Las voces externas reciben únicamente la locución y requieren su propia clave. Los servicios externos pueden tener un coste.

## Alcance y verificación

La interfaz y la reproducción utilizan componentes de Windows. Los formatos dependen de los códecs multimedia instalados. Las ediciones N requieren los componentes multimedia de Windows. Las URL de emisoras deben ser flujos de audio compatibles. Esta primera edición carece de Google Cast, DJ universal, descargas por horas y restauración de copias de otras plataformas. La base de datos del móvil no se comparte automáticamente.

La compilación de distribución se hizo en Linux para Windows x64, con comprobación del empaquetado y de las funciones de Rust. La reproducción, la interfaz y las voces aún necesitan validación en Windows real.

## Compilación

Conserva el directorio `engine` como hermano de `Windows`. Los módulos utilizados son `audio.rs`, `beat.rs` y `mix.rs`. El icono procede de los recursos de Ondia.

En Windows x64, usa PowerShell 7, .NET SDK 8.0.428, Rust estable y las herramientas de compilación de C++ de Visual Studio con el destino x86_64-pc-windows-msvc.

```powershell
cd Windows
./build.ps1
```

En Linux x64, instala el mismo SDK de .NET, Rust con el destino `x86_64-pc-windows-gnu` y el enlazador `x86_64-w64-mingw32-gcc`. El paquete se compiló con Rust 1.101.0 y MinGW-w64. La restauración de NuGet está fijada por el archivo de bloqueo.

```sh
cd Windows
./build-linux.sh
```

Los scripts ejecutan las pruebas del motor y generan el paquete en `bin/portable`. Los requisitos de compilación se limitan a quien quiera modificar el código.

## Licencias

El código propio se distribuye bajo GPLv3. El ZIP de distribución incluye las fuentes de esta edición y avisos de terceros. Se utilizan [TagLibSharp 2.3.0](https://github.com/mono/taglib-sharp) bajo LGPL 2.1, [NAudio 2.2.1](https://github.com/naudio/NAudio) bajo MIT, .NET y System.Speech de Microsoft, y la biblioteca estándar de Rust. Para enlazar una versión modificada de TagLibSharp, sustituye la referencia en Ondia.csproj y actualiza el archivo de bloqueo con `dotnet restore --force-evaluate` antes de volver a compilar.
