# Motor v15 — 3D Beta, retro y mundos grandes

- **Importación 100 % offline**: los proyectos se importan desde un `.zip` local (sin APIs, conexiones ni descargas). Se valida el ZIP, se detecta la carpeta raíz y se aplican límites de seguridad (4096 entradas, 64 MiB por archivo, 256 MiB en total).
- **Sección 3D (Beta)**: nuevo nodo `3D` en el editor visual con modos Modelo, Cámara 3D y Luz 3D. Importa `.obj` y `.glb` (32 MiB), con textura del GLB, textura de los assets o color de material. Transformaciones completas de posición, rotación y escala, normalización por tamaño, giro automático, 8 luces y cámara con campo de visión.
- **Efectos retro configurables**: pixelación 2D, dithering Bayer, reducción de bits, líneas de barrido, viñeta, corrección de color (brillo, contraste, saturación, temperatura), niebla, texturas afinadas y vértices fijados a rejilla. Preajustes PS1 y PS2.
- **Mundos por chunks**: carga y descarga progresiva de escenas grandes con presupuesto de tiempo por fotograma, radios de carga/conservación y eventos `chunkIn`/`chunkOut`. Modelos 3D agrupados por X/Z y nodos 2D por X/Y.
- **Rendimiento Android**: búfer 3D de altura configurable con límite de píxeles y triángulos, caché de modelos con presupuesto de memoria y liberación al pausar, reutilización de búferes y cero asignaciones por vértice.
- **Compatibilidad**: los proyectos v14 se abren y guardan sin cambios. Todo el texto nuevo de la interfaz está en español.
- **Documentación**: `DOCUMENTACION.txt` explica los nuevos nodos, efectos, chunks, bloques y límites.

Incluye `motor-v15.zip` con el APK, la herramienta HTML sin conexión y la documentación. El nodo 3D se marca como Beta: los formatos `.obj` y `.glb` se validan, pero mallas muy grandes o materiales avanzados pueden simplificarse. La primera aparición de un modelo se analiza en el hilo de dibujo y después queda en caché; se admite una textura base por modelo y los materiales PBR se reducen a color y textura.

Pruebas automáticas de los módulos sin Android: **282 pruebas correctas** (`tests/run-tests.sh`), además de la compilación de la plantilla y del editor en el flujo de GitHub Actions.
