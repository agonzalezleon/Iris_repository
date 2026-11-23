IRIS - Entrega 2 Preview corregida

CORRECCIONES
- Se restauro la estructura visual aprobada: identidad IRIS, banner, Mis casos, historial, Solicitud, Respuesta, Secuencia, Evidencia e Inspector.
- Los nombres largos de archivos ya no deforman la cabecera; aparecen abreviados y la ruta completa queda en tooltip.
- Selector admite .log, .txt y todos los archivos.
- El procesamiento real ya no recorre el log Visa completo una vez por cada transaccion. La evidencia Visa se indexa en una sola pasada.
- Procesamiento ejecutado con SwingWorker; Cancelar descarta el resultado parcial.
- Busqueda DE11 conserva ceros iniciales.

PRUEBA BACKEND VISA REAL
Con el log Visa suministrado durante el desarrollo:
- 649 operaciones identificadas
- 1,279 mensajes extraidos
- 587 valores DE11 distintos indexados
- procesamiento backend aprox. 2.6 s en el entorno de desarrollo

NOTA HPDH
El log HPDH con PAN real no se incluyo en el entorno de desarrollo. El extractor usa los patrones confirmados en el documento de referencia y debe validarse localmente. Si el resumen HPDH resulta 0 o un DE11 no aparece, compartir solo el resumen/diagnostico sin RAW ni PAN.

EJECUCION
run-iris-restored.bat
