-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.* <fields>;
}
-dontwarn org.bouncycastle.**
-dontwarn com.tom_roush.pdfbox.**
