# Odín · RushLauncher 11.0.0 RC

Base: 10.0.0 OTA, mismo identificador de paquete, versionCode 142, firma OTA existente.
- Inicio automático tras conceder permiso de micrófono. Espera por nombre mediante ventanas de reconocimiento **en dispositivo** de Android 12+ cuando está disponible. No es un motor dedicado de palabra de activación; el fabricante puede emitir sonidos, tener intervalos sin escucha o detener el reconocimiento. Si no existe, no se inicia captura continua; pulsar micrófono permite usar el proveedor Android, que puede utilizar internet.
- En el modo local la ventana de órdenes dura 45 segundos. Voz TTS española instalada, tono reducido (.78); no se garantiza una voz masculina concreta. Pulsa micrófono para interrumpir localmente. En modo IA se usan audio dúplex, VAD, interrupción y voz cedar. La conversación se cierra tras 90 segundos sin voz del usuario, al salir del launcher, apagar pantalla, desactivar o ceder prioridad a navegación.
- No se escriben grabaciones o transcripciones en disco por Rush. El proveedor Android manual y OpenAI pueden procesar datos según su política. Solo se envía audio a OpenAI tras activación y configuración explícita.
- Acciones pasan por VoiceCommand y las comprobaciones de MainActivity y WebView. No se modifica ECU ni se elimina la confirmación estacionado. Consultas de OBD/ETA entregan los datos disponibles al asistente. Las otras acciones se notifican como solicitadas, no confirmadas.

## Configurar conversación natural (no incluida como servicio alojado)
1. Desplegar server/odin_session.py en un servidor propio detrás de HTTPS. Instalar flask y gunicorn; establecer OPENAI_API_KEY y ODIN_ACCESS_TOKEN (token aleatorio de al menos 32 caracteres); ejecutar gunicorn --bind 127.0.0.1:8000 odin_session:app desde server/. Configurar proxy TLS, límites de solicitudes y presupuesto del proyecto OpenAI. Nunca subir las claves al repositorio.
2. Estacionado, abrir Ajustes > Odín > Configurar conversación IA. Introducir URL HTTPS terminada en /session y token de acceso al servidor, no la clave OpenAI. El token queda en preferencias privadas de Android; revocar/cambiar si se pierde el equipo. La clave OpenAI permanece en el servidor, que entrega una credencial efímera.
3. Conceder micrófono, decir Odín, comprobar audio y comandos. La API genera costos independientes de ChatGPT Plus.
4. Validar Carlinkit: reconocimiento local es-CL instalado, acceso al micrófono real, cancelación de eco, latencia, audio simultáneo GPS/Spotify, desconexión/red, reactivación, destino confirmado y ausencia de falsos disparos. No promover a actualización estable hasta pasar estas pruebas.

## Alcance
No se ha validado físicamente el hardware ni desplegado un servidor con credenciales reales. Modo local no es un modelo generativo ni ofrece interrupción por voz durante TTS. La conversación en apps externas no está habilitada: el micrófono se cierra al salir del primer plano por privacidad y compatibilidad.
