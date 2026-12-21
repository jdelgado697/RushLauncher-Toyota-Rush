# Rush 3D Live — Toyota Rush moderno

La reconstrucción anterior fue retirada de la aplicación porque no representaba satisfactoriamente la carrocería moderna. Se conserva únicamente como fixture de pruebas, fuera del APK.

- Inicio/Tablero: fotografía local `rush_gray.webp` del Rush moderno gris, incluso sin internet.
- Pulsa **3D > Ver Rush moderno 3D · Internet** con velocidad confirmada en reposo. Se abre el [Toyota Rush de Nieve5677](https://sketchfab.com/3d-models/toyota-rush-4fbaf5dc051249daa9a6a23384f794c6) por Sketchfab. Es un modelo de la generación moderna, no necesariamente el acabado XLI exacto.
- El visor es una WebView independiente sin puente Rush, acceso a archivos ni permisos de ubicación/micrófono; solo permite la navegación de marco principal al modelo exacto. Se destruye al cerrar, perder velocidad reciente/estar en movimiento o salir de primer plano. El ahorro gráfico bloquea la apertura.
- **No incluido como GLB:** Sketchfab exige una cuenta autenticada para descargar archivos. Usamos su visor público, sin copiar la geometría. El modelo en línea requiere conectividad y soporte WebGL del Android Box.
- Para obtener 3D offline, descarga un GLB autorizado y usa el selector **Importar GLB**. Tamaño hasta 12 MiB y 150.000 triángulos, texturas PNG/JPEG embebidas; el GLB importado es visible en reposo, si compatible. Sus luces no reflejan CAN.
- Los tests de Chrome comprueban la foto, GLB importado y las puertas de velocidad/ahorro para el acceso en línea; CI comprueba las restricciones de la WebView y compila Android. Validación física de Carlinkit pendiente.
