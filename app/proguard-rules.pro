# kotlinx.serialization: keep generated serializers of @Serializable classes.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class pt.aguiarvieira.vigilum.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class pt.aguiarvieira.vigilum.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# jsoup references optional re2j.
-dontwarn com.google.re2j.**
