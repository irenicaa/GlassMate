# Glass GDK is supplied by the device and must keep its public names.
-keep class com.google.android.glass.** { *; }
# JSON wire payload names and fields form the GlassMate protocol.
-keep class pro.irenica.glass.shared.** { *; }
-keepattributes Signature,*Annotation*
-dontwarn java.lang.invoke.MethodHandleInfo
-dontwarn javax.annotation.Nullable
-dontwarn org.conscrypt.**
