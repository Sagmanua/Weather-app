# Diario de desarrollo · Weather

Registro técnico retrospectivo de los ocho pasos de la tarea. Completa las pruebas pendientes con tus propias observaciones del dispositivo.

1. **Base.** Se usa Compose con Material 3, ViewModel y StateFlow. La interfaz representa carga, éxito, error y búsqueda sin resultados. Las cadenas están disponibles en español e inglés. Queda probar rotación y cambio de idioma.
2. **Red.** Retrofit y OkHttp consultan Open-Meteo por HTTPS. El repositorio traduce la respuesta y la interfaz muestra las condiciones con iconos. La búsqueda de Madrid y la previsión se observaron en el emulador.
3. **Errores.** Se distinguen problemas de conexión, timeout, HTTP y JSON. Se añadió una salida explícita para la cancelación de corrutinas. Se conserva Reintentar y los logs de depuración muestran el código HTTP. Queda simular cada fallo.
4. **Ubicación.** Fused Location usa permiso aproximado, solicitado al pulsar el botón. Se comprobó el diálogo con la ubicación apagada y la apertura de los ajustes. Queda confirmar la obtención de una posición aproximada y la carga posterior.
5. **Intents.** Compartir abre el selector con ciudad y condiciones, sin coordenadas. El mapa usa un intent implícito `geo:`. El aviso usa un intent explícito a MainActivity. Queda probar las apps receptoras.
6. **Sensores.** El acelerómetro se registra con la pantalla activa y aplica un intervalo de 2,5 s entre sacudidas. Se indica la actualización con un mensaje. Queda comprobar la detección en un dispositivo.
7. **Segundo plano.** Room conserva la última previsión. WorkManager usa un trabajo periódico único de tres horas, condicionado a tener red. El aviso es opcional, se deduplica por día y comprueba el permiso de Android 13+. Queda probar el arranque en modo avión y la entrega del aviso.
8. **Seguridad.** DataStore guarda ciudad y unidades. Se bloquea HTTP, se desactiva la copia de seguridad y se activa R8 en release. Se conservan los campos serializados de Room para que la caché siga siendo legible.
