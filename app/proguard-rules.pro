# Size: no "lateinit property not initialized" checks; using one too early is a plain null pointer
# exception instead. The same for Kotlin's other null checks.
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    void throwUninitializedPropertyAccessException(java.lang.String);
}
-processkotlinnullchecks remove
