import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

version = "0.1.0"

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.common)
    implementation(compose.foundation)
    implementation(libs.koin.core)
    implementation(libs.okio)
    // Only the native graphics library differs between systems. Runtime only, so the portable builds below can bring their own.
    runtimeOnly(compose.desktop.currentOs)
}

val appMainClass = "app.thraize.nori.desktop.MainKt"

/** What the packaged Java runtime keeps; `suggestRuntimeModules` lists what the code refers to. */
val runtimeModules = listOf(
    "java.desktop", "java.instrument", "java.logging", "java.management", "java.naming",
    "jdk.accessibility", // screen readers
    "jdk.crypto.ec", // most sites' TLS certificates
    "jdk.unsupported",
)

val appJvmArgs = listOf("-Xmx2g", "-Dfile.encoding=UTF-8")

// Installers, each built on the system it is for: ./gradlew :desktopApp:packageDistributionForCurrentOS
compose.desktop {
    application {
        mainClass = appMainClass
        jvmArgs += appJvmArgs
        buildTypes.release.proguard { isEnabled.set(false) }
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "Nori"
            packageVersion = version.toString()
            description = "A quiet, icon-first manga reader"
            vendor = "Nori"
            modules(*runtimeModules.toTypedArray())
            windows {
                iconFile.set(file("icons/nori.ico"))
                menu = true
                shortcut = true
                perUserInstall = true
                // Lets a newer installer replace this one. Never change it.
                upgradeUuid = "348FB95D-70A3-4365-9072-342F032A47E5"
            }
            linux {
                iconFile.set(file("icons/nori.png"))
                packageName = "nori"
                menuGroup = "Graphics"
                appCategory = "graphics"
            }
            macOS {
                packageVersion = "1.0.0" // for development: macOS refuses a version that starts with 0
            }
        }
    }
}

// Portable builds for Windows and Linux from any system: tools/desktop/package-portable.sh adds the Java runtime and launcher.
listOf("windows-x64", "linux-x64").forEach { target ->
    val taskSuffix = target.split("-").joinToString("") { it.replaceFirstChar(Char::uppercase) }
    val classpath = configurations.create("runtime$taskSuffix") {
        isCanBeConsumed = false
        isCanBeResolved = true
        extendsFrom(configurations.implementation.get())
        val host = configurations.runtimeClasspath.get().attributes
        host.keySet().forEach { key ->
            @Suppress("UNCHECKED_CAST")
            attributes.attribute(key as Attribute<Any>, host.getAttribute(key)!!)
        }
    }
    dependencies.add(classpath.name, "org.jetbrains.compose.desktop:desktop-jvm-$target:${libs.versions.compose.get()}")
    val jars = tasks.register<Sync>("collectJars$taskSuffix") {
        from(tasks.jar, classpath)
        into(layout.buildDirectory.dir("portable/$target/jars"))
        // Two libraries can ship a jar of the same name (Compose's runtime has an androidx one and a JetBrains one): keep both.
        val taken = mutableSetOf<String>()
        doFirst { taken.clear() }
        eachFile { if (!taken.add(name)) name = "${file.parentFile.name.take(8)}-$name" }
        duplicatesStrategy = DuplicatesStrategy.FAIL
    }
    tasks.register("preparePortable$taskSuffix") {
        group = "compose desktop"
        description = "Collects what tools/desktop/package-portable.sh needs for $target."
        dependsOn(jars)
        val settings = layout.buildDirectory.file("portable/$target/app.properties")
        val text = listOf(
            "version=$version", "mainClass=$appMainClass", "mainJar=${tasks.jar.get().archiveFileName.get()}",
            "modules=${runtimeModules.joinToString(",")}", "jvmArgs=${appJvmArgs.joinToString(" ")}",
        ).joinToString("\n", postfix = "\n")
        inputs.property("text", text)
        outputs.file(settings)
        doLast { settings.get().asFile.writeText(text) }
    }
}
