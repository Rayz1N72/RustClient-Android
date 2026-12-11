-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable

-keep class com.discord.** { *; }
-keep class org.rustclient.launcher.core.discord.DiscordPresenceNative { *; }

-keep,includedescriptorclasses class org.levimc.** { *; }

-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}

-keep,includedescriptorclasses class org.rustclient.launcher.core.minecraft.MinecraftActivity { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.util.NativeBridgeHelper { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.preloader.** { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.mods.Mod { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.mods.ModManager { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.mods.inbuilt.ExternalModBridge { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.mods.inbuilt.ExternalModBridge$* { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.mods.inbuilt.nativemod.** { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.content.nbt.NbtTag { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.content.nbt.NbtDocument { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.content.nbt.NativeNbt { *; }
-keep,includedescriptorclasses class org.rustclient.launcher.core.content.leveldb.WorldDatabase { *; }
-keep class org.rustclient.launcher.R$drawable { *; }
-keep class org.rustclient.launcher.** implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

-keep class org.rustclient.launcher.settings.FeatureSettings {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.auth.MsftAccountStore$MsftAccount {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.versions.VersionProfileMetadata {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.util.InstanceBackupManager$BackupManifest {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.curseforge.models.** {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.modcatalog.ModCatalog {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.modcatalog.ModCatalog$* {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.news.NewsFeed {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.news.NewsItem {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.news.ChangelogManager$Changelog {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.news.ChangelogManager$Section {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.news.ChangelogManager$Item {
    !static !transient <fields>;
    <init>();
}

-dontwarn java.awt.**
-dontwarn javafx.**
-dontwarn javax.swing.**
-dontwarn com.sun.net.httpserver.**
-dontwarn java.net.http.**
-dontwarn reactor.**
-dontwarn org.reactivestreams.**
-dontwarn io.netty.**
-dontwarn net.lenni0451.commons.httpclient.executor.HttpClientExecutor
-dontwarn lombok.Generated

-keep class org.rustclient.launcher.core.play.PlayAccountStore$Account {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.play.GameRelease {
    !static !transient <fields>;
    <init>();
}

-keep class org.rustclient.launcher.core.play.GameDownloads$Downloaded {
    !static !transient <fields>;
    <init>();
}


# RUST CLIENT native core bridge (JNI symbol names must survive R8).
-keep class org.rustclient.launcher.rust.RustCore { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
