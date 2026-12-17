# YTBS Bot R8 kuralları
# Ayarlar enum adlarıyla saklanıyor: adlar değişmesin
-keep enum com.lexi.ytbsbot.** { *; }
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*
-renamesourcefileattribute SourceFile

# YTBS sayfasından çağrılan köprü
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
