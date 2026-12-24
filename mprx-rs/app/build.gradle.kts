plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose.compiler)
}

android {
    namespace = "com.mprx.rs"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.mprx.rs"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            // arm64-v8a is the priority ABI (NFR-SIZE-02).
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(17))
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.media)
    implementation(libs.androidx.documentfile)
}

// ---------------------------------------------------------------------------
// Native pipeline: prebuilt libmpv.so (from the official mpv-android release)
// + the Rust core built with cargo-ndk. Both land in jniLibs/arm64-v8a.
// ---------------------------------------------------------------------------

val mprxRootDir = projectDir.parentFile
val coreDir = mprxRootDir.resolve("core")
val jniLibsDir = projectDir.resolve("src/main/jniLibs/arm64-v8a")

val fetchMpvLibs = tasks.register<Exec>("fetchMpvLibs") {
    group = "native"
    description = "Downloads the pinned mpv-android release and extracts libmpv + deps."
    workingDir = mprxRootDir
    commandLine("${mprxRootDir}/scripts/fetch_mpv_libs.sh")
    outputs.dir(jniLibsDir)
    outputs.upToDateWhen { jniLibsDir.resolve("libmpv.so").isFile }
}

val buildRustCore = tasks.register<Exec>("buildRustCore") {
    group = "native"
    description = "Cross-compiles mprx-core for arm64-v8a with cargo-ndk and copies the .so."
    workingDir = coreDir
    commandLine("${mprxRootDir}/scripts/build_core.sh")
    outputs.file(jniLibsDir.resolve("libmprx_core.so"))
    // Re-run when any Rust source changes.
    inputs.dir(coreDir.resolve("src"))
    inputs.file(coreDir.resolve("Cargo.toml"))
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(fetchMpvLibs, buildRustCore)
}
