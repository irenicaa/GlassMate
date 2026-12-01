# GlassMate payloads are serialized by field name across phone and Glass.
-keep class pro.irenica.glass.shared.** { *; }
-keepattributes Signature,*Annotation*
-keep class pro.irenica.glass.App { *; }
-keep class pro.irenica.glass.core.GlassService { *; }
-keep class pro.irenica.glass.extensions.notifications.NotificationService { *; }
