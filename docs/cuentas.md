# Cuentas y variedad del DJ

En **Mi DJ** abre la sección de cuentas, elige el acceso y selecciona quién escribe y quién habla. Puedes usar una voz del sistema con un guionista en línea, o pedir a un servicio que lea un guion local. Guardar una clave y comprobar el catálogo son operaciones independientes de generar una prueba de voz.

| Conexión | Guion | Voz | Qué hace falta |
| --- | --- | --- | --- |
| [ChatGPT](https://developers.openai.com/siwc/token-sharing-open-source/sign-in) | Modelos permitidos por el plan | Elige otro motor | Autorizar a Ondia en el navegador y conceder el permiso para usar el plan. La disponibilidad depende de la cuenta y del espacio de trabajo. |
| [Gemini](https://ai.google.dev/gemini-api/docs/oauth) | Gemini 3.8 Flash | [30 voces](https://ai.google.dev/gemini-api/docs/speech-generation) | Una [clave de AI Studio](https://aistudio.google.com/apikey) o una cuenta de Google con acceso a un proyecto configurado. |
| [Grok](https://docs.grok.com/developers/quickstart) | Grok 4.7 | [28 voces](https://docs.grok.com/developers/model-capabilities/audio/text-to-speech) | Una [clave de la consola de xAI](https://console.x.ai/) con acceso a los modelos elegidos. |
| [OpenAI API](https://platform.openai.com/api-keys) | Sí | Sí | Clave de API con los permisos correspondientes. Su consumo se factura por separado del plan de ChatGPT. |

El acceso a Gemini se contabiliza en el proyecto. El de Grok se contabiliza en la API de xAI. Las cuotas personales de las aplicaciones de chat de Google y Grok no se trasladan a Ondia. El catálogo indica qué puedes elegir en la aplicación. La cuenta, los permisos, la región y el saldo pueden limitar la generación efectiva.

## Dos formas de empezar

- Para escribir con tu **plan de ChatGPT**, pulsa **Continuar con ChatGPT**. Completa la autorización, vuelve a Ondia y selecciona el modelo de guion. Elige la voz del dispositivo si prefieres evitar cargos de síntesis. Para comprobar el cupo del plan, abre [Uso de ChatGPT](https://chatgpt.com/settings/usage).
- Para usar **Gemini o Grok** como locutor, guarda la clave del servicio. En el selector de voz elige el proveedor y el nombre del locutor. Probar una voz y preparar intervenciones pueden consumir saldo. La comprobación de catálogo no garantiza que la cuenta tenga acceso al modelo de voz.

## Conectar Google con un proyecto propio

La alternativa directa en las cuatro versiones es la clave de AI Studio. Para autorizar con Google, habilita la API de Gemini en tu proyecto de Google Cloud y configura la pantalla de consentimiento y el [cliente OAuth adecuado](https://console.cloud.google.com/apis/credentials). Google pide el permiso amplio `cloud-platform`. Utiliza una cuenta con permiso para consumir los servicios del proyecto. Ondia utiliza el proyecto para Gemini.

- **Android**. Registra el paquete `es.ivsu.ondia` con el certificado que firma tu instalación. La huella SHA-1 del APK de desarrollo 2.4.7 es `68:29:49:EE:FB:B4:94:A9:48:D7:CE:0C:79:39:FD:0E:11:1A:48:9C`. Introduce el ID del proyecto en la ficha de Gemini y elige una cuenta del sistema. Requiere el autenticador de Google en el dispositivo.
- **Mac y Windows**. Crea un cliente OAuth de escritorio. Introduce los datos del cliente y el ID del proyecto en la aplicación, autoriza en el navegador y regresa a Ondia.
- **iPhone y iPad**. Registra un cliente OAuth de iOS con el identificador de tu app. En Xcode define `ONDIA_GOOGLE_CLIENT_ID` y `ONDIA_GOOGLE_PROJECT` antes de compilar para habilitar el botón de Google. Sin estos dos identificadores utiliza la clave de AI Studio. No se distribuye ningún secreto de cliente.

Las sesiones OAuth se quedan en el dispositivo y se excluyen de la copia cifrada de Ondia. Las claves de API sí pueden viajar en esa copia. Si quieres retirar un permiso en todos los dispositivos, revisa también los accesos autorizados en la web del proveedor.

## Cuándo reutilizar un guion

En **Mi DJ**, en los ajustes de guion o personalidad, elige **Variedad de guiones**. La selección se guarda. Solo se recuperan textos compatibles con el contexto y los ajustes del DJ. El tamaño de la memoria y el número de intervenciones que se dejan pasar dependen de la plataforma.

| Modo | Qué escucharás |
| --- | --- |
| Automática | Adapta la reutilización al margen de solicitudes conocido. Es el ajuste inicial. |
| Ahorro | Da prioridad a recuperar un guion compatible. Evita volver a decir el anterior de inmediato. |
| Equilibrada | Espacia las repeticiones y alterna presentaciones guardadas y nuevas. |
| Máxima variedad | Prescinde de los guiones guardados y pide cambiar el enfoque. Respeta los límites y no garantiza que un modelo genere siempre una frase inédita. |

En Automática se aplica Ahorro si quedan como máximo dos solicitudes o un 20 % del cupo. Por encima del 60 % se prioriza la variedad. Entre ambos valores, o si se desconoce el margen, se usa Equilibrada. La regla de dos solicitudes tiene prioridad. Si el proveedor no comunica su cuota puedes fijar un tope diario para guiar el ajuste. Por ejemplo, con un tope de 50 y sin datos remotos, tras 20 solicitudes pasa de Máxima variedad a Equilibrada y tras 40 a Ahorro.

## Qué miden las estadísticas

Los contadores de Ondia son locales. El tope diario se reinicia a medianoche del dispositivo. Cero desactiva ese tope. Es un número de peticiones, sin equivalencia fija en euros o en minutos. Un guion y su voz pueden gastar dos solicitudes, y reutilizar el texto puede requerir sintetizar de nuevo el audio. También cuentan las pruebas y la preparación anticipada.

Los tokens y la cuota restante solo se pueden mostrar cuando el proveedor los comunica. Un límite de peticiones por minuto puede corresponder a un modelo concreto. Para ver consumos de otros equipos o saldo global, consulta el panel del proveedor. Agotar el plan de ChatGPT no habilita automáticamente la clave de pago de OpenAI.
