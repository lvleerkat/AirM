# MediaPipe's native code calls back into these Java classes by name.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**
-dontwarn javax.annotation.**
-dontwarn javax.lang.model.**
-dontwarn com.google.errorprone.annotations.**
# MediaPipe logs through Flogger, which finds its caller by class name.
-keep class com.google.common.flogger.** { *; }
# Optional profiling and graph-template protos are not shipped in tasks-vision and are never used.
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
