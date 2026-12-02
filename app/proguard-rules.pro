# Release builds are not minified yet. When enabling R8, keep SSHJ and BouncyCastle:
-keep class net.schmizz.** { *; }
-keep class com.hierynomus.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.slf4j.**
-dontwarn javax.naming.**
