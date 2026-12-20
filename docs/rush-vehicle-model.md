# Rush 3D Live — 11.3.2 preview
The original generic GLB is retained solely as a test fixture. When no user GLB is imported, Android shows the existing Toyota Rush photograph. The rendered model is not a CAN sensor display; the photo continues to use the previously calibrated CAN lights.

## Obtain the model
Capture the owner's parked car using overlapping views (preferably 40–80 sharp, evenly lit images, multiple heights). Avoid reflections, moving people, and changing lighting; shiny glass/bodywork can cause holes or distorted geometry. With permission to use the photos, reconstruct using AliceVision Meshroom (https://github.com/alicevision/Meshroom). Clean and orient the result in Blender, simplify and bake textures, and export one static GLB 2.0 scene. Use standard static triangle meshes, embedded PNG/JPEG textures, no external links, no Draco/KTX2/meshopt, max 12 MiB, 150,000 triangles, 16 textures (2048px each max; 12 million pixels combined). These limits are deliberately conservative for a car head unit. When supported, glTF-Transform (https://github.com/donmccurdy/glTF-Transform) can inspect and simplify the exported model. A real model is not supplied in this preview.

## Import
With the car parked and GPS/OBD confirming zero speed, navigate to Ajustes > Rush 3D Live > Importar GLB. Choose a file you own or are authorized to use. The app validates the GLB and saves it privately on the device. No network download or upload is used. Remove GLB restores the photo. Only load displayable models while stopped; GPU resources are released when driving, backgrounded or in economy mode.

## Runtime dependency
Use the signed-off version of Google model-viewer (4.1.0, Apache-2.0) locally, pinned with npm lockfile; the UMD distribution and license files are copied by CI. This integrates into the existing Android WebView without a second native rendering surface. Filament remains a future alternative if the physical head unit's WebView does not support WebGL2. No AR or remote model access.

## Validation and rollout
Preview branch only. Automated checks use the original fixture exclusively for a known valid GLB. Do not publish OTA until tests pass, the actual Rush is incorporated/verified, and a parked Carlinkit check confirms performance and fallback.
