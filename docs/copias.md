# Una copia de Ondia para iOS, Android y macOS

**Ajustes → Copias de seguridad** permite exportar una copia protegida por contraseña e importar la de otro sistema. Las apps con estos cambios pueden leer las copias anteriores de Android y Mac. Las versiones publicadas antes de incluir iOS no conocen el identificador de esa plataforma. Actualiza la app de destino antes de importar una copia del iPhone.

## Datos que viajan

| Contenido | Al restaurar |
|---|---|
| Favoritos, listas y cola | Se conserva el orden. Las referencias locales se vuelven a enlazar con archivos del destino. Si en Mac faltan canciones, puede aparecer «Cola restaurada» para recuperar el orden. |
| Archivos locales | La copia lleva referencias y metadatos. Vuelve a añadir la carpeta o los archivos originales. Las coincidencias ambiguas quedan pendientes. |
| Servidores | La dirección, el puerto y las credenciales se interpretan juntos. Se reconstruyen las rutas de escucha a partir del servidor. iOS requiere HTTPS. |
| Voces, guion y reproducción | Se trasladan las preferencias y las claves compatibles. Los ajustes propios de cada plataforma quedan en su bloque nativo. Cuando una opción no existe en el destino se usa un equivalente o el valor local. |
| Descargas, cachés y binarios | Se quedan en el dispositivo original. Los viajes se preparan de nuevo y los modelos se instalan en el nuevo dispositivo si están disponibles. |

Verifica en el resumen los servidores antes de aceptar. Conserva la contraseña en tu gestor de claves y nunca envíes un archivo real como caso de prueba. En iOS hay que volver a autorizar expresamente la IA externa tras la restauración.

## Contrato de intercambio

- La extensión es **.ondia** y el límite son 32 MiB. El formato binario sigue siendo ONDIABK v1. Se usa PBKDF2-HMAC-SHA256 con 600 000 iteraciones, sal aleatoria de 16 bytes, clave de 256 bits y AES-GCM con nonce aleatorio de 12 bytes. La cabecera está autenticada. Cada plataforma usa sus bibliotecas criptográficas habituales.
- El JSON cifrado incluye format, version, platform, createdAt, keys, options, tracks, shelves, queue y native. Los identificadores de plataforma son ios, android y mac. El tiempo compartido se expresa en milisegundos. Una app solo interpreta las extensiones que conoce. Las rutas privadas y los permisos de una instalación no se transfieren.
- El importador de cada cliente reconoce el mismo bloque común y traduce las referencias a su formato interno. La capa de seguridad de cada sistema administra sus propias claves.

## Prueba de interoperabilidad

Desde la raíz se puede ejecutar **bash tools/interop/test.sh /ruta/a/json.jar** en macOS con Xcode, JDK 17 o posterior, Node 22 o posterior, org.json y las dependencias de Mac instaladas. La prueba utiliza tres implementaciones y archivos temporales cifrados con datos ficticios. Primero escribe la copia de Mac. Swift la abre y vuelve a exportarla. El importador Java abre las copias de Mac y Swift y exporta la suya. Para terminar, Swift abre la de Android y Node abre las de Android e iOS. Los seis recorridos verifican la posición, la cola, las listas, los favoritos y las conexiones sin acceder a cuentas reales.

Los ensayos del entorno Linux sustituyeron CryptoKit por Swift Crypto, la derivación de CommonCrypto por la misma operación en OpenSSL y los servicios Android por sus equivalentes de prueba. La verificación con los almacenes de claves de dispositivos reales forma parte de la beta.
