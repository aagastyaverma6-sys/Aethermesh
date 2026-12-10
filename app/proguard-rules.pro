-keep class org.nehuatl.llamacpp.** { *; }
-keepclassmembers class org.nehuatl.llamacpp.** { *; }
-keepclasseswithmembers class * {
    native <methods>;
}
-keep class com.example.ai.ChatMessageEntity { *; }
-keep class com.example.ai.AetherDatabase* { *; }
-dontwarn org.nehuatl.llamacpp.**
