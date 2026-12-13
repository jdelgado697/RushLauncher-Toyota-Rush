# Odín · RushLauncher 11.0.1 RC

Base: 10.0.0 OTA, mismo identificador de paquete, versionCode 143, firma OTA existente.
- Inicio automático tras conceder permiso de micrófono. Motor Vosk 0.3.47 y modelo español pequeño 0.42 (Apache 2.0; https://alphacephei.com/vosk/models) incluidos por CI. Reconocimiento continuo local mientras el launcher está visible, con filtro de prefijo Odín sobre resultados finalizados. No es un modelo acústico entrenado específicamente para la palabra Odín: hay que medir sensibilidad, falsos positivos, memoria y CPU en el TBox. Si falla, se intenta reconocimiento en dispositivo Android 12+; la activación manual puede usar proveedor Android en línea. El ZIP del modelo se extrae una vez a almacenamiento privado sin guardar audio.
- En el modo local la ventana de órdenes dura 45 segundos. Voz TTS española instalada, tono reducido (.78); no se garantiza una voz masculina concreta. Pulsa micrófono para interrumpir localmente. En modo IA se usan audio dúplex, VAD, interrupción y voz cedar. La conversación se cierra tras 90 segundos sin voz del usuario, al salir del launcher, apagar pantalla, desactivar o ceder prioridad a navegación.
- No se escriben grabaciones o transcripciones en disco por Rush. El proveedor Android manual y OpenAI pueden procesar datos según su política. Solo se envía audio a OpenAI tras activación y configuración explícita.
- Acciones pasan por VoiceCommand y las comprobaciones de MainActivity y WebView. No se modifica ECU ni se elimina la confirmación estacionado. Consultas de OBD/ETA entregan los datos disponibles al asistente. Las otras acciones se notifican como solicitadas, no confirmadas.

## Configurar conversación natural (no incluida como servicio alojado)
1. Desplegar server/odin_session.py en un servidor propio detrás de HTTPS. Instalar flask y gunicorn; establecer OPENAI_API_KEY y ODIN_ACCESS_TOKEN (token aleatorio de al menos 32 caracteres); ejecutar gunicorn --bind 127.0.0.1:8000 odin_session:app desde server/. Configurar proxy TLS, límites de solicitudes y presupuesto del proyecto OpenAI. Nunca subir las claves al repositorio.
2. Estacionado, abrir Ajustes > Odín > Configurar conversación IA. Introducir URL HTTPS terminada en /session y token de acceso al servidor, no la clave OpenAI. El token queda en preferencias privadas de Android; revocar/cambiar si se pierde el equipo. La clave OpenAI permanece en el servidor, que entrega una credencial efímera.
3. Conceder micrófono, decir Odín, comprobar audio y comandos. La API genera costos independientes de ChatGPT Plus.
4. Validar Carlinkit: modelo local Vosk incluido y reconocimiento español chileno, acceso al micrófono real, cancelación de eco, latencia, audio simultáneo GPS/Spotify, desconexión/red, reactivación, destino confirmado y ausencia de falsos disparos. No promover a actualización estable hasta pasar estas pruebas.

## Alcance
No se ha validado físicamente el hardware ni desplegado un servidor con credenciales reales. Modo local no es un modelo generativo ni ofrece interrupción por voz durante TTS. La conversación en apps externas no está habilitada: el micrófono se cierra al salir del primer plano por privacidad y compatibilidad.

## Distribución del modelo
La compilación obtiene el ZIP de la URL versionada del proveedor oficial mediante HTTPS, valida tamaño, integridad ZIP y estructura, y registra SHA-256. No se dispone de una huella publicada por el proveedor para comparación independiente. El modelo y la biblioteca son Apache 2.0; conservar el contenido de licencia original del archivo y las atribuciones. El motor incrementa tamaño de APK y uso de memoria; medirlo antes de promover a estable.

## 11.0.2 – Ejecución y diagnóstico
Se amplía el catálogo con frases naturales, se acepta la activación separada «o din», se conserva el turno si vence mientras se reconoce, se usa la fuente MIC de Android y se muestran nivel aproximado de audio, frase, comando y resultado sin guardarlos. Si no hay un dispositivo Spotify configurado se envían controles básicos al reproductor multimedia activo. Las favoritas requieren Spotify autorizado y dispositivo elegido. La IA generativa sigue necesitando el servidor. No se eliminan bloqueos de seguridad de navegación. Publicación OTA estable por petición del propietario, sujeta a prueba física.
