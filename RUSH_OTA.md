# Rush OTA 4.20.16

- New stable package `cl.rush.launcher.ota` installs alongside 4.20.15 diagnostic. No destructive migration. Set up GPS Metrics (192.168.0.100:10110), TomTom and OBD again once if necessary. Subsequent updates use the same package/signing certificate.
- Create repository Actions secret `RUSH_OTA_SIGNING`: line 1 = strong password; line 2 = base64 PKCS12 containing alias rushota with the same password. Keep a private backup. Never commit it or include it in APK.
- Without this secret CI builds only a preview artifact under `cl.rush.launcher.ota.preview`. Do not distribute it as stable OTA.
- Run build workflow on branch `rush-launcher-42016-ota`. Stable CI publishes APK plus rush-ota.json on the versioned release.
- Future releases must use same signing secret and package ID, and increasing versionCode. Keep versioned OTA manifest and release naming.
- Start-up check and automatic Wi-Fi download via Android DownloadManager; no automatic silent installer. Tap Install when stationary and confirm Android UI. Check SHA-256, package, version and certificate. Offline maps remain bundled in full-size APK; no differential update.

## 4.20.17: compatibilidad de instalación
APK con firma v2/v3 verificada para Android API 26+, misma clave, paquete OTA y comprobación del certificado de 4.20.16 en CI. No cambiar minSdk ni bajar requisitos de seguridad. Si el instalador no analiza la APK, verificar descarga completa antes de reintentar.

## 4.20.18
Corrige comprobación de espacio sobre directorio existente mediante StatFs. Si DownloadManager falla, usa HTTPS directo reanudable con Range y control Wi-Fi, manteniendo verificación de tamaño, SHA-256, versión, paquete y firma antes de instalar. Primera instalación de la corrección desde 4.20.16/17 es manual porque el descargador anterior falla.

## 4.20.19
Rush Voice offline: frases españolas sintetizadas en compilación con eSpeak NG, WAV empaquetados; reproducción por audio multimedia, sin TTS Android ni internet. No lee nombres de calles ni salidas numeradas de rotondas. El test TTS Android permanece separado. Se conservan GPS Metrics y OTA.

Los WAV se empaquetan como assets/rush_voice/ sin compresión para permitir AssetManager.openFd. CI comprueba los 57 archivos, formato WAV y frecuencia de muestreo.

## 4.20.20
Descarga HTTPS directamente al directorio privado de Rush; evita rutas DownloadManager del fabricante. Diagnóstico separado de tamaño, SHA-256, paquete, versión y certificado; prueba API de certificados alternativa cuando la moderna no entrega datos. Mantiene rechazo estricto si no hay coincidencia. FileProvider limitado al directorio de actualizaciones privado.

## 4.20.22
Los perfiles CAN se guardan en un archivo privado AtomicFile, con fsync y lectura de confirmación, más copia SharedPreferences commit. Se migran perfiles anteriores válidos y se restauran al inicio. Las eliminaciones explícitas se conservan. No se inventan perfiles perdidos; deben recalibrarse. Prueba de corte de alimentación pendiente.

## 4.20.23
Arranque AutoKit y Spotify Top 20 (afinidad de los últimos seis meses, orden aleatorio, evita repetir la primera pista si hay alternativas). Selección explícita de dispositivo Spotify, scope user-top-read, Premium y conexión. Una vez por arranque Android (o por proceso si boot_count no está disponible); no fuerza arranque desde segundo plano. El emparejamiento y la reconexión de proyección los gestiona AutoKit. Si el equipo suspende sin reiniciar, no se garantiza un nuevo arranque. Prueba física pendiente.

## 4.21.0 — Rush Core
Android Auto host es gestionado por firmware; AutoKit adicional desactivado durante migración. Spotify espera 8 segundos y reintenta preflight hasta cuatro veces, sin repetir PUT incierto. Reactivación opcional en pantalla ON tras 90 s, solo si Rush está en primer plano y no cambia una reproducción activa. No detecta contacto real. NMEA un worker por endpoint, OBD reintento cada 15 s, panel de estado real de servicios. Exportación/restauración manual de cinco perfiles CAN JSON vía SAF, sin credenciales. No incluye nuevas rutas offline ni TPMS. Prueba física pendiente.

## 4.22.0 — Rush Guardian
Integra Rush Core 4.21.0 (corrige assertion CI de versión). Monitoreo preventivo de refrigerante, voltaje ATRV, MIL PID 01 y recordatorios configurables de mantenimiento. Señal sostenida y caducidad; tono opcional. Histórico local de 30 avisos y último escaneo de solo lectura. Kilometraje manual o copia de A6 cuando disponible, sin inventar datos ni intervalos del fabricante. Firma comparada con 4.20.23 por ser última versión publicada. Pruebas físicas pendientes.

## 4.23.0 — Rush Trip
Historial independiente del contador manual: inicio por dos muestras de movimiento >3 km/h, cierre tras 180 s sin movimiento o 90 s sin lecturas; checkpoint nativo cada 15 s, recuperación de sesión interrumpida, hasta 365 viajes. GPS/NMEA priorizado y ECU de respaldo; sin extrapolar intervalos sin señal. Consumo parcial PID 5E o MAF estimado, precio CLP/L fijado al inicio, agregados de 7 días y mes actual, CSV local. No guarda coordenadas. Sin detección directa del contacto ni garantía de seguimiento en segundo plano; prueba física pendiente.

## 4.24.0 — Navigation Pro
Mantiene ruta calculada en memoria sin internet, aviso de salida de ruta sin instrucciones engañosas, respaldo opcional de una ruta OSRM/Valhalla hasta 24 h con recuperación manual junto a la ruta; búsqueda local de poblaciones de BD Chile. Zoom adaptativo antes de giros, maniobras por avance de polilínea y animación interpolada. No calcula rutas nuevas offline: la BD de teselas no posee restricciones de circulación. No incorpora límites de velocidad ni carriles sin fuente verificada. Firma comparada con 4.23.0. Prueba física pendiente.

## 4.25.0 — Voice Assistant
Reconocimiento Android bajo demanda (es-CL), sin escucha permanente ni grabaciones propias; puede usar red según proveedor. Comandos cerrados, Spotify en dispositivo elegido, estado Guardian y Trip, temas, casa/trabajo guardados con GPS y confirmación, búsqueda de estaciones y cancelación estacionado con velocidad reciente. TTS opcional si no hay ruta activa. No promete reconocimiento offline ni autonomía sin sensor. Pruebas físicas pendientes.

## 5.0.0 — Rush OS
Renovación de launcher (no sistema operativo/firmware). Centro de control por módulos, resumen de servicios reales, RAM y almacenamiento Android, perfil ligero opcional 2D y efectos reducidos con restauración de 3D anterior. Mantiene cinco accesos, mismo mapa y almacenamiento de datos, paquete y certificado; versionCode 81. No borra datos ni promete rendimiento medido. Prueba física pendiente.

## 5.1.0 — MultiStyle
Siete diseños originales inspirados en estilos automotrices (Premium, Sport, Modern, Digital Cockpit, Ultra, Carbon, Hybrid), distintas distribuciones en modo conducción, panel clásico conservado con nueva paleta. Selector en Ajustes > Diseños; 5 colores y original; tema día/noche/auto, persistencia local, una sola instancia de mapa y widgets. En pantallas reducidas, distribución adaptativa segura con mapa y sin imagen de vehículo. Sin logotipos de terceros ni recursos gráficos externos. Prueba física pendiente. VersionCode 82.

## 5.1.1 — Stability
Corrección basada en fotos de 5.1: retiene teselas cargadas durante cambios de fuente/zoom, cobertura extra para rotación, 2D durante ruta (preferencia 3D intacta fuera de ruta), recálculo con rumbo reciente TomTom/OSRM/Valhalla y filtro de respuestas alejadas o invertidas, evita sustituir ruta por actualización de tráfico; instrumentos sin relación de aspecto rígida, voz Piper Ald es-MX generada durante CI (modelo no incluido en APK; ficha de licencia en assets). Validación física pendiente.

## 5.2.0 — Smart Recovery
Registro local de 200 eventos con códigos y métricas allowlist (sin coordenadas, IP, URL, claves ni tokens), exportación JSON, pulso UI y cobertura de teselas. Hasta tres recuperaciones adicionales por incidente sostenido (mapa 15 s/45 s; NMEA 30 s/60 s); ELM activo nunca se interrumpe, reconexiones normales preexistentes continúan; NMEA sin posición válida durante 45 s reconecta con backoff. Spotify consulta manual sin iniciar música. Caída real de renderer: aviso nativo y reapertura manual estando estacionado; una ruta en memoria puede perderse. No detecta composición física de la pantalla ni repara bloqueos de firmware. Firma comparada con 5.1.1, versionCode 84, pruebas físicas pendientes.

## 5.3.0 — Offline Navigation
Integración opcional con el servicio Android de BRouter (MIT): https://github.com/abrensch/brouter/blob/master/docs/developers/android_service.md . Requiere BRouter oficial (btools.routingapp) instalado y segmentos RD5 de toda la ruta descargados previamente; perfil car-vario con parámetros de preferencias, sin beeline ni offroad. IPC local AIDL, cálculo en segundo plano, tiempo máximo y resultado comprimido/normalizado, validación de extremos y geometría, instrucciones a partir de voicehints del motor. Modo predeterminado online; modo automático con respaldo local y modo solo BRouter. La cobertura no se verifica hasta calcular. Sin tráfico ni geocodificación de direcciones offline, restricciones dependientes de datos OSM; prueba física pendiente. VersionCode 85.

## 5.4.0 — Smart Backup
Archivo JSON schema 1 de hasta 512 KiB, exportación con selector Android, validación previa, confirmación estacionado y del mismo vehículo, restauración de perfiles CAN, preferencias GPS/ELM/startup/Guardian, historial de viajes finalizados, modo offline/Recovery y pantalla; Casa/Trabajo opcionales. Excluye viaje activo, ruta activa, historial de alertas Guardian, tokens Spotify, API key TomTom, mapas y APKs. Archivo sin cifrado: incluye IP local y MAC. Restauración reemplaza historiales, no los combina. Diario de restauración nativo y confirmación web; no es transacción atómica entre almacenes, guardar respaldo previo. Emparejamiento Bluetooth y autorización de apps externas son manuales. VersionCode 86. Prueba física pendiente.

## 5.5.0 — Vehicle Pro
PID 2F (nivel combustible) y 46 (temperatura exterior), sondeo de solo lectura compartido con ELM, máximo una petición adicional por 15 s y no consulta PIDs anunciados como no compatibles. Autonomía orientativa usando capacidad nominal confirmada y rendimiento ponderado de viajes finalizados con cobertura suficiente; no inventa valores y puede incluir estimación MAF. Consulta por voz, estado CAN real reciente, presiones de neumáticos manuales fechadas (no TPMS automático, sin alarmas). Capacidad de tanque incluida en Smart Backup; registro manual de neumáticos no incluido. Sin cambios de firmware ni escrituras ECU. VersionCode 87. Prueba física pendiente.

## 5.6.0 — Vehicle Care
Historial local de hasta 24 mediciones manuales de presión en frío, migración del registro 5.5, diferencia en PSI frente a la anterior y recordatorio visual en el módulo (intervalo personal 7–90 días, 30 por defecto). Edición/borrado con comprobación de vehículo estacionado. Sin TPMS automático, diagnóstico de fugas, notificación en segundo plano ni presión recomendada inventada. El historial permanece en almacenamiento web local y no está incluido en Smart Backup schema 1. Conserva paquete, firma OTA y mapa Chile; compara certificado con 5.5.0. VersionCode 88. Prueba física pendiente.

## 5.7.0 — Smart Backup Plus
Smart Backup schema 1 incluye historial manual de neumáticos (24 registros) e intervalo de revisión. Validación estricta en Java y JavaScript de tamaño, fechas, duplicados, PSI y rango de intervalo. Respaldo anterior sin el campo conserva el historial local; respaldo nuevo con lista vacía lo reemplaza explícitamente. Mejora la reversión de preferencias web ante errores, incluyendo claves auxiliares. No cifra archivos ni crea respaldo automático; la restauración entre almacenes sigue sin ser transacción atómica. Misma firma y paquete OTA, mapa nacional reutilizado de 5.6.0. VersionCode 89. Prueba física pendiente.

## 5.8.0 — Performance Pro
Perfil automático (predeterminado), fluido o ahorro gráfico. Dos muestras Android lowMemory para entrar a ahorro y tres normales para salir; no reacciona a lecturas desconocidas. Ahorro reduce interpolación visual a 10 Hz, sin recortar cobertura raster ni cambiar GPS, tráfico, voz u OBD. Cancela animaciones de mapa con documento oculto y resincroniza al volver, conserva geometría alternativa proyectada por zoom y evita escrituras DOM redundantes; Vehicle Pro difiere renderizado cuando su sección está oculta. Preferencia incluida en Smart Backup. No modifica prioridades de procesos, firmware ni promete reducción cuantificada de RAM/arranque; medición física pendiente. VersionCode 90, mapa y certificado de 5.7.0.

## 5.9.0 — Smart Dashboard
Dos accesos rápidos configurables (Mapa, destino, tablero OBD, Spotify, AutoKit), Inicio/Apps/Ajustes fijos. Widget de tamaño existente: Viaje, Vehículo, Navegación o Automático (ruta activa, movimiento GPS sostenido, viaje en otros casos); no afirma estacionamiento ni contacto por ausencia de velocidad. Lecturas de combustible y voltaje con caducidad y refrigerante según último paquete OBD. Edición estacionado con comprobación nativa. Preferencias incluidas en Smart Backup; sin nuevo mapa ni cambios de rutas, firmware o sensores. VersionCode 91. Prueba física y resolución 800x480 pendientes.

## 6.0.0 — Drive Intelligence
Favoritos locales y aprendizaje opcional (desactivado por defecto) de destinos con ruta aceptada, una vez por selección y sin contar recálculos; máximo 24, expiración de no favoritos tras 90 días sin uso, orden por frecuencia, franja de seis horas y laborable/fin de semana. Casa/Trabajo existentes, sugerencias al enfocar búsqueda corta, selección con confirmación y velocidad reciente. Sin navegación automática, inferencia de viajes completados ni envío del historial a terceros; destinos inteligentes excluidos de Smart Backup por privacidad. Se conserva historial reciente anterior independiente. Mismo paquete, firma y mapa de 5.9.0. VersionCode 92. Prueba física pendiente.

## 6.1.0 — Navigation Engine Pro
Seguimiento por corredor de avance y rumbo con ventana temporal, validación de prefijo desde origen solicitado y posición actual, umbral de desvío adaptativo 35–85 m (65 m NMEA sin precisión), cuatro muestras y enfriamiento 12 s; caducidad GPS 10 s, velocidad desconocida no habilita búsquedas. Validación de geometría y tiempo máximo de solicitud. Teselas prioritarias por centro, retención acotada y fallback TomTom → OSM → local sin bucles; recuperación parcial sostenida, fondo neutro y aviso de cobertura; tráfico solo sobre teselas TomTom cargadas. Sin nueva cartografía ni ETA de tráfico dinámica, sin promesa de eliminar todos los retrocesos o medir FPS. Prueba física pendiente. VersionCode 93, firma y mapa de 6.0.0.

La respuesta de ruta que llega con GPS caducado se descarta y no se anuncia como válida; se reintenta con una lectura reciente respetando límites de solicitudes.

## 6.2.0 — Fluid Navigation
Cámara 2D con cuadros ligeros de transformación CSS: mapa, trazado y tráfico se desplazan juntos desde un ancla común. Redibujado completo al superar 64 px, 1,2 s, cambiar zoom, geometría, dimensiones o proveedor, y al cargar teselas; perspectiva 3D conserva render anterior. Cadencia visual objetivo hasta ~30 Hz en fluido y ~15 Hz en ahorro (no FPS medidos). Giro por arco corto. Prioridad en sentido de marcha dentro del presupuesto de cobertura existente, sin precarga masiva; caché DOM acotada de teselas ya descargadas, máximo 48 retenidas, reuso solo misma generación/fuente hasta 30 s. Diagnóstico de sesión de cuadros ligeros, redibujados, tiempo JS y teselas reutilizadas. No extrapola GPS, no cambia motor de ruta ni cobertura offline. Prueba física pendiente. VersionCode 94, firma OTA y mapa de 6.1.0.

## 6.3.0 — Smart Routing
ETA por tiempos acumulados de instrucciones TomTom y duraciones OSRM/Valhalla cuando son coherentes; respaldo proporcional si faltan. Consulta opcional TomTom cada 5 min como máximo con ruta activa, GPS e internet: executor independiente y validación bidireccional muestreada del recorrido restante; solo actualiza ETA, nunca cambia ruta. Puede rechazar coincidencias válidas por simplificación o no detectar diferencias pequeñas entre muestras. Sin clave, BRouter offline o respuesta no equivalente mantiene estimación anterior. Avisos de voz por velocidad, etapa corta no retrocede a etapa larga. Alternativas ordenadas por tiempo y revalidación al seleccionarlas detenido; tras 2 min o 150 m solicita rutas nuevas. Preferencia incluida en Smart Backup, desactivada por defecto para controlar cuota. VersionCode 95, firma y mapa de 6.2.0. Prueba física y API real pendientes.

## 6.4.0 — GPS Precision Pro
Filtro nativo compartido GNSS/Red/iPhone NMEA, rechaza lecturas fuera de orden, saltos hasta segunda lectura coherente, precisión >120 m incluso en primera referencia, coordenadas que permanecen dentro de 4 m durante 12 s con velocidad >=8 km/h. Conserva GNSS frente a red durante 30 s y reduce antigüedad máxima Android a 8 s. RMC valida UTC fecha/hora y descarta timestamps repetidos o anteriores dentro de sesión/reconexión TCP; no presupone precisión ni depende del reloj Android para comparar fechas. Ajuste exclusivamente visual a ruta activa con precisión <=15 m, desviación <=12 m, rumbo <=30 grados, velocidad reciente >=8 y fuera de extremos del segmento; coordenadas originales siguen al navegador y registros. Sin extrapolación en túneles ni garantía de ubicación GNSS; contador local de decisiones de sesión. VersionCode 96, firma OTA y mapa 6.3.0. Prueba física pendiente.

El watchdog Android no reinicia el receptor mientras llega NMEA aceptado. Un salto rechazado no autoriza acciones de estacionamiento basadas en velocidad GPS cero; si existe velocidad positiva se mantiene la indicación de movimiento para la comprobación nativa.

## 6.5.0 — Offline Navigation Pro
Histéresis de conexión (2 s pérdida y 8 s recuperación, muestreo 3 s); el tráfico se suspende al detectar conexión no validada. Teselas transparentes 1x1 no cuentan como cargadas; reintento por tesela 15–120 s y diagnóstico de teselas locales y totales, no prueba de cobertura vial. BD local reintenta apertura con espera 10–120 s y no almacena mosaicos generados con error SQL; conserva fichero existente, sin recopia automática de BD corrupta. Reintentos de ruta 10–120 s según fallos, se reactivan al cambiar conectividad o modo; no sustituyen una ruta válida solo por recuperar internet. BRouter expone estado del último cálculo, no confirma cobertura de otros trayectos. Mismo conjunto de datos Chile y mismos requisitos de segmentos/perfil car-vario; sin estimación de ahorro de datos ni nuevos mapas. VersionCode 97; prueba física pendiente.

## 6.6.0 — Navigation Voice Pro
Piper incluido predeterminado; modo opcional Android con voz española local confirmada (preferencia es-CL, es-MX/es-US), nombres de calles y expansión de Av., Pje., Gral.; rotondas con salida solo si proveedor informa número (OSRM). Si no hay voz local preparada, se usa Piper; error asíncrono de Android deshabilita voz local para próximos avisos, sin repetir maniobra caducada. Volumen relativo 50/75/100%, frecuencia normal o solo aviso próximo y solicitud opcional de ducking mediante foco Android; Spotify/AutoKit pueden ignorarlo. No modifica volumen global. Evita duplicación tras recálculo por 12 s y limita reproducción a 12 s, protege foco con identificador de utterance. Ajustes incluidos en Smart Backup. No añade modelos de voz ni altera audio fuera de Rush. VersionCode 98, firma y mapa de 6.5.0. Prueba física pendiente.

Se cancela audio pendiente al caducar el GPS y se evita que el mensaje de ruta calculada interrumpa una maniobra ya anunciada. Inicialización TTS protegida contra callbacks de un motor sustituido.

## 6.7.0 — Navigation Interface Pro
Pantalla completa: guía persistente con icono 35 px, texto 18 px y distancia 20 px; controles laterales desplazables, acciones 44 px, resumen independiente de distancia, minutos y llegada, estados GPS caducado/desvío sin ETA anterior. Tablero conserva guía breve y chip compacto; se reservan zonas para atribución, cobertura y controles. Modo cartográfico auto/día/noche independiente, TomTom usa estilo nativo y OSM/local atenúa raster (no cartografía vectorial nocturna). Preferencia incluida en Smart Backup, cambio estacionado. No cambia motor de navegación, dataset Chile ni firma. VersionCode 99. Prueba visual en WebView 800x480 y otros estilos pendiente.

## 6.8.0 — Navigation Safety Pro
TomTom Routing v1 solicita speedLimit y usa únicamente secciones SPEED_LIMIT con maxSpeedLimitInKmh válido, un solo leg y geometría sin decimación (índices originales). No usa velocidad de tráfico ni infiere límites en OSRM/BRouter; omite límites cerca de fronteras, con datos conflictivos, GPS no preciso, rumbo no reciente o ruta de más de 30 min. Aviso visual tras 3 s de exceso, tolerancia configurable 0/5/10 km/h (solo aviso). Cambios de dirección geométricos opt-in, no son evaluación de riesgo ni velocidad segura. Descanso sugerido tras 60/90/120 min de movimiento observado con ruta activa (15 min detenido observado reinician contador), no detector de fatiga; distancia integrada de velocidad, estimada, sin contabilizar huecos >5 s. Registro volátil máximo 40 incidencias sin coordenadas; preferencias en backup. Solo avisos visuales, no interfieren voz. VersionCode 100, mismos mapas y firma. Prueba física/API real pendiente.
