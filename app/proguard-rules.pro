# Keep the fields used by Gson and retain existing JSON keys in the Room cache.
-keepclassmembers class com.example.weather.Forecast { <fields>; }
-keepclassmembers class com.example.weather.Place { <fields>; }
-keepclassmembers class com.example.weather.Day { <fields>; }
