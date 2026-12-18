# Keep rules for NexTV release builds (R8 full mode)

# Keep line numbers and source file names for crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.nextv.**$$serializer { *; }
-keepclassmembers class com.nextv.** {
    *** Companion;
}
-keepclasseswithmembers class com.nextv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.nextv.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# Room database & entities / DAOs
-keep class * extends androidx.room.RoomDatabase
-keep class com.nextv.data.db.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Dagger Hilt & AndroidX Lifecycle ViewModels
-keep class dagger.hilt.** { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class com.nextv.**_Factory { *; }
-keep class com.nextv.**_HiltModules* { *; }
-keep class * implements dagger.hilt.internal.GeneratedComponent { *; }
-keepclassmembers,allowobfuscation class * {
    @javax.inject.Inject <init>(...);
}

# Google Tink & DataStore AEAD
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.shaded.protobuf.**
-keep class com.google.crypto.tink.shaded.protobuf.** { *; }
-keep class androidx.datastore.** { *; }

# Ktor Client, OkHttp, Okio & Coroutines
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Unsafe

# ZXing QR matrix generation
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Coil 3 image loader & Compose TV
-dontwarn coil3.**
-dontwarn androidx.tv.**

# Media3 ExoPlayer, HLS, DASH, OkHttpDataSource & Extractors
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory {
    public <init>(androidx.media3.datasource.DataSource$Factory);
}
-keep class androidx.media3.exoplayer.dash.DashMediaSource$Factory {
    public <init>(androidx.media3.datasource.DataSource$Factory);
}
-keep class androidx.media3.datasource.okhttp.OkHttpDataSource** { *; }
-keepclassmembers class androidx.media3.exoplayer.source.DefaultMediaSourceFactory { *; }
-keep class * implements androidx.media3.extractor.Extractor {
    public <init>(...);
}
-keep class * extends androidx.media3.exoplayer.BaseRenderer { *; }
-keep class androidx.media3.decoder.** { *; }
-dontwarn androidx.media3.**
