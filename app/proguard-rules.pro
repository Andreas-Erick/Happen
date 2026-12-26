# The barcode scanner creates these by name. Its own rule keeps the classes but not their constructors.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# Keeps the shared error log readable. Unused code is still removed.
-dontobfuscate
