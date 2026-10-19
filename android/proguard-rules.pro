# The script runner calls into native code by name.
-keep class com.dokar.quickjs.** { *; }

# Saved values are JSON read back into these classes by name.
-keepclassmembers @kotlinx.serialization.Serializable class com.blazify.video.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.blazify.video.**$$serializer { *; }

# Optional logging the network library looks for.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**

# The problem report names the screens opened, by their class names.
-keepnames class com.blazify.video.ui.frame.Screen$*
