# kotlinx.serialization keeps what it needs through its bundled rules; routes
# for Navigation are @Serializable objects and classes in moe.studios.moedex.ui.
-keep @kotlinx.serialization.Serializable class moe.studios.moedex.** { *; }
