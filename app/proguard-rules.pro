# Size: no "lateinit property not initialized" checks; using one too early is a plain null pointer
# exception instead. (Dropping Kotlin's other null checks makes the precompiled code bigger.)
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    void throwUninitializedPropertyAccessException(java.lang.String);
}
