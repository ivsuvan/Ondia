# Propinas en Ondia 2.5.0 beta 2

**Compilación 5 · StoreKit**

Las dos propinas son compras consumibles que se pueden repetir. Todas las funciones están disponibles sin pagar. Ninguna compra inicia una suscripción.

| Nombre | Identificador de producto | Precio base en España |
|---|---|---:|
| Un café para Ondia | `es.ivsu.ondia.tip.one` | 1 € |
| Dos cafés para Ondia | `es.ivsu.ondia.tip.two` | 2 € |

## Configuración

1. En Xcode, ejecuta **Ondia Propinas** para simular los productos de `Tests/Propinas.storekit`. Los esquemas **Ondia** y **Ondia CarPlay** se ejecutan sin esa configuración local.
2. Para publicar tu propia versión, configura las dos [compras dentro de la app](https://developer.apple.com/help/app-store-connect/manage-in-app-purchases/create-consumable-or-non-consumable-in-app-purchases/) en App Store Connect con los identificadores de tu aplicación. La app muestra el precio localizado que devuelve StoreKit. Antes de enviar la primera versión a revisión, adjunta en ambas fichas una captura real de **Ajustes → Apoyar a Ondia** con los dos importes visibles y selecciona los dos productos en la versión de la app.
3. Archiva con **Ondia**. Para probar los productos configurados en App Store Connect, usa [TestFlight en el entorno de pruebas de Apple](https://developer.apple.com/documentation/storekit/testing-at-all-stages-of-development-with-xcode-and-the-sandbox). Las compras de prueba no generan cargos.

## Validación

- En una instalación limpia, pulsa **Probar la radio**. Abre **Biblioteca → Temas** sin búsquedas ni filtros y toca el banner del café. Debe abrir la misma pantalla que **Ajustes → Apoyar a Ondia**.
- Prueba por separado la **×** del banner y **Quitar el banner gratis** en modo avión. Al volver a abrir la app, la sugerencia debe seguir oculta y Ajustes debe conservar el acceso.
- Comprueba ambos precios. Cancela una compra y simula otra pendiente. La sugerencia solo debe ocultarse al recibir una transacción verificada de uno de los dos productos o cuando el usuario la quite gratis. Prueba a repetir una propina desde Ajustes.
- Activa **Ask to Buy** en el entorno de pruebas y reinicia Ondia mientras la solicitud espera aprobación. Comprueba que se conserva el importe y que la autorización elimina el aviso. Si la familia la rechaza, pulsa **Ya se resolvió la solicitud** y confirma que quieres retirar el aviso. Esto solo descarta el recordatorio local, sin iniciar ni cancelar pagos.

En Linux, ejecuta `bash iOS/Tests/Tips/run.sh` desde la carpeta del proyecto para probar la lógica de compra con respuestas simuladas de StoreKit. Las pruebas no realizan cargos ni acceden a una cuenta.

Las [notas para App Review](TestFlight.md#notas-para-app-review) incluyen los pasos de acceso y los dos identificadores.
