# Anthropic SDK: Jackson binds request/response models by reflection.
-keep class com.anthropic.core.** { *; }
-keep class com.anthropic.client.** { *; }
-keep class com.anthropic.models.beta.messages.** { *; }
-keep class com.anthropic.models.beta.AnthropicBeta { *; }
-keep class com.anthropic.models.messages.** { *; }
-keep class com.anthropic.services.blocking.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,KotlinMetadata
-keep class kotlin.Metadata { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class kotlin.reflect.** { *; }
-keep class kotlin.reflect.jvm.internal.** { *; }
-keepclassmembers class * { @com.fasterxml.jackson.annotation.* <fields>; @com.fasterxml.jackson.annotation.* <methods>; @com.fasterxml.jackson.annotation.* <init>(...); }
-dontwarn **

# MediaPipe / protobuf
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
# ML Kit
-keep class com.google.mlkit.** { *; }

# MediaPipe's Graph has `static FluentLogger logger`; Flogger finds its backend by reflection,
# so R8 renaming/stripping it makes Graph's static init throw -> NoClassDefFoundError.
-keep class com.google.common.flogger.** { *; }
-keep class com.google.common.** { *; }
-keep class com.google.android.odml.** { *; }
-keep class com.google.mediapipe.proto.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
