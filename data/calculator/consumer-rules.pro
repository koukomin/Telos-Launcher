# EvalEx 3.8.0 packages its rules under META-INF/proguard/evalex/evalex.pro,
# which AGP/R8 ignores because only top-level META-INF/proguard/*.pro files are loaded.
-keep class com.ezylang.evalex.operators.** { *; }
-keep class com.ezylang.evalex.functions.** { *; }
-dontwarn lombok.Generated
