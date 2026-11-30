# Keep BouncyCastle provider classes (reflection-based).
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Keep our model JSON shape if you switch to reflection-based serializers.
-keep class com.example.devicebindingpoc.model.** { *; }

# AndroidX Security
-keep class androidx.security.crypto.** { *; }

# We do NOT use kotlinx.serialization; org.json needs no rules.
