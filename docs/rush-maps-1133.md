# Rush Launcher 11.3.3 — Cartografía satelital y continuidad raster

Ajustes > Cartografía y tráfico TomTom Orbis: OSM, TomTom vial, Satelital o Híbrido.
Satelital utiliza [Orbis v2 Satellite Tile](https://docs.tomtom.com/map-display-api/documentation/tomtom-orbis-maps/v2/raster/satellite-tile).
Híbrido agrega [Map Tile hybrid PNG](https://docs.tomtom.com/map-display-api/documentation/tomtom-maps/v2/raster/map-tile) (carreteras y rótulos transparentes) sobre la imagen aérea. La clave personal existente debe habilitar ambos endpoints; no se incluye una clave ajena. Los modos aéreos requieren red y pueden consumir cuota. Si la API falla, se conserva mapa vial OSM, luego mapa local; sin conexión se usa Chile offline. Se indica cuando no hay imágenes o etiquetas completas. El mapa offline no contiene fotografías satelitales.

## Renderizado
- Un lienzo base de resolución limitada compone imágenes válidas, respaldo de padres y sectores retenidos; no se leen píxeles de imágenes externas. Una única superficie se transforma en vez de múltiples texturas separadas. Si no existe Canvas se conserva la ruta DOM anterior.
- Dos píxeles de solapamiento en la base, sin filtros independientes por imagen en el modo compuesto. Cobertura completa de la ventana, incluido el margen para giro/cámara y perspectiva. Se evita truncar la rejilla visible.
- Perspectiva 3D opcional (2D por defecto si aún no hay preferencia guardada); en modo satélite/híbrido, ahorro gráfico o pantallas muy anchas se usa 2D estable sin cambiar la preferencia guardada. La ruta SVG, posición, búsqueda y tráfico permanecen independientes.
- Tests: política de fuentes y límites de zoom, orden de pintura, navegador Chromium con teselas simuladas y caída de red/API. No prueban autenticación ni la GPU física del Carlinkit.

Se conserva la aplicación y firma OTA; no se modifican GPS, lógica de ruta, Odín o Spotify.
