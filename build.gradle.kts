// Plugins are applied per module on purpose. AGP 9 brings its own Kotlin support, and the Kotlin
// Gradle plugin must share a classloader with AGP. Declaring Kotlin here (without AGP) would load it
// in the root classloader where it cannot see AGP. AGP itself can't be declared here because the
// JVM-only build (-Pvcc.jvmOnly=true) must work without Google's Maven repository.
