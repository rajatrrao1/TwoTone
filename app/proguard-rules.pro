# Keep the real names, so the crash log stays readable.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# jsoup can use these when they are there; Two Tone doesn't ship them.
-dontwarn com.google.re2j.**
-dontwarn org.jspecify.annotations.**
