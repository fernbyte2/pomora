# ProGuard / R8 rules for Pomora (io.github.fernbyte2.pomora)
# 依赖库（Room / DataStore / Compose / Miuix / kotlinx-serialization）自带 consumer rules，
# 这里只保留本项目自身需要反射/序列化保持的类。

# ---------------------------------------------------------------------------
# kotlinx.serialization
# Task / PomoraSession 标注 @Serializable（JSON 备份导出用），
# 保持编译器插件生成的 serializer 与 Companion 不被 R8 剥离/改名。
# ---------------------------------------------------------------------------
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

-keep,includedescriptorclasses class io.github.fernbyte2.pomora.**$$serializer { *; }
-keepclassmembers class io.github.fernbyte2.pomora.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.fernbyte2.pomora.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ---------------------------------------------------------------------------
# Room 实体
# Room 生成的实现类直接引用实体 getter/setter，理论上无需 keep；
# 但 @Serializable 的 Task/PomoraSession 用 @Transient 标记了非 DB 字段，
# 保守起见保持实体字段名与构造器，避免未来反射/序列化踩坑。
# ---------------------------------------------------------------------------
-keep class io.github.fernbyte2.pomora.data.model.** { *; }

# ---------------------------------------------------------------------------
# androidx.datastore:preferences —— protobuf-lite 运行时按「字段名」反射访问
# 生成的 PreferencesProto$Value 等消息类；R8 若把 value_ 等字段改名，序列化时
# 会抛 "Field value_ for ... not found"。必须 keep 消息类及其字段原名。
# ---------------------------------------------------------------------------
-keep class androidx.datastore.preferences.** { *; }
-keepclassmembers class androidx.datastore.preferences.** {
    <fields>;
    <methods>;
}
-keep class androidx.datastore.preferences.protobuf.** { *; }

# ---------------------------------------------------------------------------
# 崩溃日志里保留异常堆栈的源码行号（LogViewer 依赖可读堆栈）
# ---------------------------------------------------------------------------
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
