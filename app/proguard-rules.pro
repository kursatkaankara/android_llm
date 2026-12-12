# JNI: native methods are looked up by class + method name.
-keep class io.github.kursatkaankara.localllm.llm.LlamaNative { *; }
# Called from native code during model loading.
-keep interface io.github.kursatkaankara.localllm.llm.LoadProgressListener { *; }
-keep class * implements io.github.kursatkaankara.localllm.llm.LoadProgressListener { *; }
