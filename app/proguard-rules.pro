-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class app.glasstavern.**$$serializer { *; }
-keepclassmembers class app.glasstavern.** {
    *** Companion;
}
-keepclasseswithmembers class app.glasstavern.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
