# Preserve line numbers and file names for Play Console crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve enum names and model classes persisted by name in Room & DataStore
-keep class com.example.model.** { *; }

# Preserve Room database, DAO, and entities
-keep class com.example.database.** { *; }

# Preserve Android system entry points and IPC callbacks
-keep class com.example.notification.MissedCallNotificationListener { *; }
-keep class com.example.worker.** { *; }

