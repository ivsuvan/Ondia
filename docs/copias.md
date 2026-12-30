# Una copia de Ondia para iOS, Android y macOS

Los ajustes de guion incluyen la preferencia de variedad. Las claves de API, incluida la de Grok, pueden viajar en la copia cifrada. Las autorizaciones de ChatGPT y de Google se quedan en el dispositivo. Para recuperarlas hay que volver a iniciar sesión. Consulta la [guía de conexiones](cuentas.md).

**Ajustes → Copias de seguridad** permite exportar una copia protegida por contraseña e importar la de otro sistema. Las apps con estos cambios pueden leer las copias anteriores de Android y Mac. Las versiones publicadas antes de incluir iOS no conocen el identificador de esa plataforma. Actualiza la app de destino antes de importar una copia del iPhone.

## Datos que viajan

| Contenido | Al restaurar |
|---|---|
| Favoritos, listas y cola | Se conserva el orden. Las referencias locales se vuelven a enlazar con archivos del destino. Si en Mac faltan canciones, puede aparecer «Cola restaurada» para recuperar el orden. |
| Estadísticas | Mac 2.5 e iOS 2.5 beta 2 combinan las escuchas de copias compatibles de Mac, Android e iOS. Android 2.4.4 recupera las escuchas de sus propias copias. |
| Archivos locales | La copia lleva referencias y metadatos. Vuelve a añadir la carpeta o los archivos originales. Las coincidencias ambiguas quedan pendientes. |
| Servidores | La dirección, el puerto y las credenciales se interpretan juntos. Se reconstruyen las rutas de escucha a partir del servidor. iOS requiere HTTPS. |
| Voces, guion y reproducción | Se trasladan las preferencias y las claves compatibles. Los ajustes propios de cada plataforma quedan en su bloque nativo. Cuando una opción no existe en el destino se usa un equivalente o el valor local. |
| Descargas, cachés y binarios | Se quedan en el dispositivo original. Los viajes se preparan de nuevo y los modelos se instalan en el nuevo dispositivo si están disponibles. |

Verifica en el resumen los servidores antes de aceptar. Conserva la contraseña en tu gestor de claves y nunca envíes un archivo real como caso de prueba. En iOS hay que volver a autorizar expresamente la IA externa tras la restauración.

## Sincronización opcional de escuchas

En Mac 2.5 abre **Estadísticas → Sincronizar y recuperar**. En iOS 2.5 beta 2 abre **Biblioteca → Estadísticas → Sincronizar escuchas**. Usa una carpeta privada dedicada en iCloud Drive y la misma contraseña de ocho caracteres o más en los dos. Con la sincronización desactivada, el historial sigue siendo local. No hace falta una cuenta de Ondia.

Cada instalación guarda su propio archivo cifrado `Ondia-listening-….ondia`. Incluye los identificadores de escucha y de tema, fecha, duración, título, artista y género. Las claves de servicios, la música, las listas y las preferencias quedan fuera. Cuando dos archivos contienen la misma escucha, se conserva la duración mayor. Cada reproducción distinta recibe su propio identificador.

Los dispositivos comprueban la carpeta al abrir y cada dos minutos mientras la app está activa. Puedes usar **Sincronizar ahora** para adelantar la comprobación. El tiempo de llegada depende del proveedor. Si aparece un error, descarga los archivos pendientes, comprueba los permisos y verifica la contraseña. No borres los originales. Se admiten hasta 32 archivos de 32 MiB cada uno con 128 MiB por carpeta y 150.000 escuchas combinadas.

Desconectar conserva tanto el historial local como las copias externas. En Mac también se puede elegir **Abrir una copia** para combinar solo las escuchas de un archivo sin restaurar los ajustes. Las copias antiguas de Mac anteriores a la versión 2.5 no incluían estadísticas.

## Contrato de intercambio

- La extensión es **.ondia** y el límite son 32 MiB. El formato binario sigue siendo ONDIABK v1. Se usa PBKDF2-HMAC-SHA256 con 600 000 iteraciones, sal aleatoria de 16 bytes, clave de 256 bits y AES-GCM con nonce aleatorio de 12 bytes. La cabecera está autenticada. Cada plataforma usa sus bibliotecas criptográficas habituales.
- El JSON cifrado incluye format, version, platform, createdAt, keys, options, tracks, shelves, queue y native. Los identificadores de plataforma son ios, android y mac. El tiempo compartido se expresa en milisegundos. Una app solo interpreta las extensiones que conoce. Las rutas privadas y los permisos de una instalación no se transfieren.
- El importador de cada cliente reconoce el mismo bloque común y traduce las referencias a su formato interno. La capa de seguridad de cada sistema administra sus propias claves.

## Prueba de interoperabilidad

Desde la raíz se puede ejecutar **bash tools/interop/test.sh /ruta/a/json.jar** en macOS con Xcode, JDK 17 o posterior, Node 22 o posterior, org.json y las dependencias de Mac instaladas. La prueba utiliza tres implementaciones y archivos temporales cifrados con datos ficticios. Primero escribe la copia de Mac. Swift la abre y vuelve a exportarla. El importador Java abre las copias de Mac y Swift y exporta la suya. Para terminar, Swift abre la de Android y Node abre las de Android e iOS. Los seis recorridos verifican la posición, la cola, las listas, los favoritos y las conexiones sin acceder a cuentas reales.

Los ensayos del entorno Linux sustituyeron CryptoKit por Swift Crypto, la derivación de CommonCrypto por la misma operación en OpenSSL y los servicios Android por sus equivalentes de prueba. La verificación con los almacenes de claves de dispositivos reales forma parte de la beta.
