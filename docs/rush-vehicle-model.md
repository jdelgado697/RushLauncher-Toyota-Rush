# Rush 3D Live — Toyota Rush 2021 (reconstrucción de referencia)

El modelo incluido en 11.3.2 es una reconstrucción 3D original basada en referencias visuales del Rush 2018–2021, no un escaneo fotogramétrico, un modelo CAD de Toyota ni una representación exacta de una unidad concreta. La geometría y los materiales se crearon en Blender; no se copiaron texturas de las fotografías. Color plata metalizado; equipamiento y detalles visuales aproximados.

## Vista del modelo compilado

![Frontal](rush-model/frontal.jpg)
![Trasera](rush-model/trasera.jpg)
![Lateral](rush-model/lateral.jpg)

Dimensiones nominales de referencia: 4.435 m largo, 1.695 m ancho sin espejos, 1.705 m alto y 2.685 m entre ejes. Fuentes visuales: [folleto Toyota Chile septiembre de 2020](https://tcl-s3-bucket.s3.amazonaws.com/media/documents/Rush.pdf), [folleto Toyota Mauritius](https://www.toyotamauritius.com/sites/default/files/brochures/toyota_rush_brochure.pdf), [vista lateral Toyota Guatemala](https://www.toyota.com.gt/vehiculo/toyota-rush-guatemala) y [vistas Toyota Rush 2021 AutoFun](https://www.autofun.co.id/berita/toyota-rush-2021-andalkan-mesin-15-l-bertenaga-104-ps-varian-tertingginya-dibanderol-rp260-jutaan-26987).

## Integración
- GLB local: 1,381,604 bytes, 44,540 triángulos, 17 mallas, 0 texturas externas, SHA-256 `9361090341dce698f76d3e58c661062227772bed5f7298a53cf9dd8eff990f23`.
- Se muestra el modelo incluido cuando la velocidad está confirmada en reposo, y la foto de respaldo al conducir, en ahorro gráfico o si falla WebGL. No se infieren estados CAN a partir de las luces decorativas del modelo.
- El modelo importado por el usuario tiene prioridad. En ajustes > Rush 3D Live > Restablecer Toyota se vuelve al modelo integrado.
- Motor: Google model-viewer 4.1.0 fijado por lockfile y generado en CI. No requiere conexión para el GLB. Si la unidad no soporta WebGL2 o no puede renderizar, conserva la foto.
- Los test usan el GLB real incluido y luz/velocidad simulada. Esta rama es de preview, no publica OTA automáticamente. Validación física del Carlinkit y aprobación del aspecto pendientes.

## Edición / reconstrucción
`blender -b -t 4 -P scripts/build_toyota_rush.py -- salida --render`

La generación es reproducible; se exporta un GLB 2.0 autónomo. Para una versión exacta del vehículo particular: reconstrucción con decenas de fotos solapadas propias (AliceVision Meshroom), limpiar la geometría, texturizar, optimizar hasta 150.000 triángulos, 12 MiB y PNG/JPEG embebidos; importar el resultado con el selector Android.
