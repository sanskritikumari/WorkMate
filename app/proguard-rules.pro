# kotlinx.serialization: keep generated serializers of network DTOs and mock backend state
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-keep,includedescriptorclasses class com.workmate.app.**$$serializer { *; }
-keepclassmembers class com.workmate.app.** { *** Companion; }
-keepclasseswithmembers class com.workmate.app.** { kotlinx.serialization.KSerializer serializer(...); }
# Retrofit service interfaces
-keep,allowobfuscation interface com.workmate.app.core.network.WorkMateApi
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
