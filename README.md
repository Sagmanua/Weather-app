# El tiempo · Weather

Aplicación Android en Kotlin, Jetpack Compose y Material 3. La búsqueda de ciudades y la previsión de siete días se inspiran en [Weather/app.py](https://github.com/Sagmanua/Telegram-bot/blob/main/Weather/app.py). El móvil consulta [Open-Meteo](https://open-meteo.com/en/docs) directamente. La ciudad inicial es Madrid.

## Abrir y ejecutar

1. Abre esta carpeta en Android Studio con JDK 17 y Android SDK 35.
2. Sincroniza Gradle y ejecuta el módulo `app` en un dispositivo Android 8 o posterior. Para probar Fused Location en un emulador, usa una imagen con Google Play Services.
3. También puedes generar el APK de depuración con `./gradlew :app:assembleDebug`.

## Cómo está organizada

- `MainActivity.kt` muestra los estados de la pantalla y conecta los permisos, los intents y el acelerómetro con la interfaz.
- `WeatherModel.kt` expone el estado de la pantalla mediante StateFlow y conserva la solicitud para reintentar.
- `WeatherData.kt` usa Retrofit y OkHttp para geocodificar y consultar la previsión. Room conserva una previsión y DataStore guarda la última búsqueda y las preferencias.
- `RainWorker.kt` comprueba la previsión de mañana con WorkManager. El aviso es opcional, se activa por encima del 60 % de probabilidad de precipitación y se limita a uno por fecha de previsión. El intervalo solicitado es de tres horas y Android decide la hora de ejecución.

## Comprobaciones en el dispositivo

- Busca una ciudad, gira el dispositivo y cambia el idioma del sistema.
- Cierra la app tras obtener una previsión y ábrela en modo avión. Comprueba que se muestra la copia guardada. Recupera la conexión y pulsa **Reintentar**.
- Deniega la ubicación y comprueba que la búsqueda sigue funcionando. Permite la ubicación aproximada desde el botón de la app o los ajustes y vuelve a probar.
- Prueba **Compartir**, **Ver en el mapa**, el cambio de unidades y la actualización al agitar.
- Activa los avisos y concede el permiso de notificaciones. Comprueba con WorkManager que solo hay un trabajo periódico y que al tocar un aviso se abre la app.
