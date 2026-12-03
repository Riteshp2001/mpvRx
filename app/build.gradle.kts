import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper

// SMBJ-RPC uses a desktop-only exception for malformed replies. Remap the dependency's
// references before D8/R8 so decoding failures stay catchable IOExceptions on Android.
// This fixes the missing runtime type instead of suppressing R8's missing-class diagnostic.
abstract class SmbRpcExceptionCompatibility : AsmClassVisitorFactory<InstrumentationParameters.None> {
  override fun isInstrumentable(classData: ClassData): Boolean =
    classData.className.startsWith("com.rapid7.client.dcerpc.")

  override fun createClassVisitor(
    classContext: ClassContext,
    nextClassVisitor: ClassVisitor,
  ): ClassVisitor =
    ClassRemapper(
      nextClassVisitor,
      object : Remapper(Opcodes.ASM9) {
        override fun map(internalName: String): String =
          if (internalName == "java/rmi/UnmarshalException") {
            "app/gyrolet/mpvrx/data/network/client/SmbRpcDecodeException"
          } else {
            internalName
          }
      },
    )
}

val kodiAbis = listOf("arm64-v8a", "armeabi-v7a", "x86")
val sideloadDistributions = setOf("standard")

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose.compiler)
  alias(libs.plugins.kotlinx.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.room)
  alias(libs.plugins.ktlint)
}

androidComponents {
  onVariants(selector().all()) { variant ->
    variant.instrumentation.transformClassesWith(
      SmbRpcExceptionCompatibility::class.java,
      InstrumentationScope.ALL,
    ) {}
  }
}

android {
  namespace = "app.gyrolet.mpvrx"
  compileSdk {
    version =
      release(37) {
        minorApiLevel = 2
      }
  }
  ndkVersion = "27.3.13750724"

  defaultConfig {
    applicationId = "com.gyrolet.kodirx"
    minSdk = 26
    targetSdk = 36
    versionCode = 30_699_990
    versionName = "3.2.0"

    vectorDrawables {
      useSupportLibrary = true
    }

    buildConfigField("String", "GIT_SHA", "\"${getCommitSha()}\"")
    buildConfigField("int", "GIT_COUNT", getCommitCount())

    ndk {
      abiFilters += kodiAbis
    }
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  flavorDimensions += "distribution"

  productFlavors {
    create("standard") {
      dimension = "distribution"
      buildConfigField("boolean", "IS_PLAY_STORE_BUILD", "false")
      buildConfigField("boolean", "ENABLE_UPDATE_FEATURE", "false")
      buildConfigField("boolean", "SCOPED_STORAGE_ONLY", "false")
      buildConfigField("boolean", "ENABLE_YTDLP", "true")
      buildConfigField("boolean", "ENABLE_TORRENT", "true")
      // Compatibility fields for existing Kotlin while playback and update code are migrated.
      buildConfigField("String", "UPDATE_APK_VARIANT", "\"\"")
      buildConfigField("String", "CI_STABLE_VERSION", "\"\"")
      buildConfigField("boolean", "MPV_SUPPORTS_VULKAN", "false")
      buildConfigField("boolean", "MPV_SUPPORTS_MEDIACODEC_VULKAN", "false")
      buildConfigField("boolean", "MPV_SUPPORTS_MOTION_INTERPOLATION", "false")
      buildConfigField("boolean", "MPV_SUPPORTS_DOLBY_VISION_DIRECT", "false")
      buildConfigField("boolean", "MPV_SUPPORTS_IN_PLACE_SURFACE", "false")
      buildConfigField("boolean", "MPV_SUPPORTS_FONGMI_EXTENSIONS", "false")

      proguardFile("src/sideload/proguard-rules.pro")
      externalNativeBuild {
        cmake {
          arguments += "-DMPVRX_ENABLE_YTDLP=ON"
        }
      }
    }
  }

  sourceSets {
    sideloadDistributions.forEach { flavor ->
      getByName(flavor).apply {
        // AGP's built-in Kotlin requires custom Kotlin directories on this source set.
        kotlin.directories.add("src/sideload/java")
        manifest.srcFile("src/sideload/AndroidManifest.xml")
        assets.directories.add("src/ytdlp/assets")
        jniLibs.directories.add("src/ytdlp/jniLibs")
      }
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }

  buildTypes {
    named("release") {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
    }

    named("debug") {
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-${getCommitCount()}"
      resValue("string", "app_name", "KodiRx-Debug")
    }
  }

  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    viewBinding = true
    buildConfig = true
    resValues = true
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      excludes += "META-INF/DEPENDENCIES"
      excludes += "META-INF/LICENSE*"
      excludes += "META-INF/NOTICE*"
      excludes += "META-INF/*.kotlin_module"
      excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
    jniLibs {
      // Kodi loads native add-ons from the extracted native library directory.
      useLegacyPackaging = true
      // Other dependencies still supply x86_64 binaries, but Kodi does not.
      excludes += "**/x86_64/**"
      pickFirsts += "**/libc++_shared.so"
    }
  }

  @Suppress("UnstableApiUsage")
  androidResources {
    generateLocaleConfig = true
  }

  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
}

kotlin {
  compilerOptions {
    freeCompilerArgs.addAll(
      "-opt-in=com.google.accompanist.permissions.ExperimentalPermissionsApi",
      "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
      "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
    )
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

composeCompiler {
  includeSourceInformation = false
}

room {
  schemaDirectory("$projectDir/schemas")
}

// Ship no ART profiles: AGP otherwise compiles the AndroidX libraries' own profiles into each release.
tasks.configureEach {
  if (name.startsWith("compile") && name.endsWith("ArtProfile")) enabled = false
}

configurations.configureEach {
  // AndroidX pulls ProfileInstaller in only to install those profiles.
  exclude(group = "androidx.profileinstaller", module = "profileinstaller")
}

dependencies {
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidsvg)
  implementation(libs.androidx.material3.android)
  implementation(libs.google.material)
  debugImplementation(libs.androidx.ui.tooling)
  implementation(libs.bundles.compose.navigation3)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.work.runtime)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.kmp.vibrate)
  implementation(libs.androidx.compose.constraintlayout)
  implementation(libs.androidx.constraintlayout)
  implementation(libs.composables.material.symbols.rounded.filled.android)
  implementation(libs.composables.material.symbols.rounded.filled.cmp)
  implementation(libs.mediasession)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.palette)

  implementation(platform(libs.koin.bom))
  implementation(libs.bundles.koin)

  implementation(libs.seeker)
  implementation(libs.compose.prefs)
  implementation(libs.markdown.renderer.m3)

  implementation(libs.accompanist.permissions)

  implementation(libs.room.runtime)
  ksp(libs.room.compiler)

  implementation(libs.kotlinx.immutable.collections)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.timber)
  implementation(libs.okhttp)
  implementation(libs.jsoup)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.exoplayer.core)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.effect)
  implementation(libs.androidx.media3.transformer)
  implementation(libs.androidx.media3.ui)
  implementation(platform(libs.sora.editor.bom))
  implementation(libs.sora.editor)
  implementation(libs.sora.language.textmate)

  coreLibraryDesugaring(libs.desugar.jdk.libs)

  implementation(libs.truetype.parser)
  implementation(libs.fsaf)
  implementation(libs.mediainfo.lib)
  implementation(libs.google.cast.framework)

  implementation(variantOf(libs.kodilib) { artifactType("aar") })
  // The standalone Kodi AAR does not declare its runtime dependencies.
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.androidx.tvprovider)
  implementation(libs.gson)

  // Network protocol libraries
  implementation(libs.smbj)
  implementation(libs.dcerpc) {
    // Reuse the existing SMBJ/crypto stack and use Android's Guava flavor.
    exclude(group = "com.hierynomus", module = "smbj")
    exclude(group = "org.bouncycastle", module = "bcprov-jdk18on")
    exclude(group = "com.google.guava", module = "guava")
  }
  implementation(libs.guava)
  implementation(libs.commons.net)
  implementation(libs.jsch)
  implementation(libs.sardine.android) {
    exclude(group = "xpp3", module = "xpp3")
  }
  implementation(libs.libarchive.android)
  implementation(libs.nanohttpd)
  implementation(libs.reorderable)
  implementation(libs.androidx.biometric)
  implementation(libs.telephoto.zoomable)
  implementation(libs.haze.blur)
  implementation(libs.kyant.backdrop)
  implementation(libs.kyant.shapes)

  sideloadDistributions.forEach { flavor ->
    "${flavor}Implementation"(libs.libtorrent4j)
    "${flavor}Implementation"(libs.libtorrent4j.android.arm64)
    "${flavor}Implementation"(libs.libtorrent4j.android.arm)
    "${flavor}Implementation"(libs.libtorrent4j.android.x86)
  }
}

// ---------------- Git helpers ----------------

fun getCommitCount(): String = runCommand("git rev-list --count HEAD") ?: "0"

fun getCommitSha(): String = runCommand("git rev-parse --short HEAD") ?: "unknown"

fun runCommand(command: String): String? =
  try {
    val parts = command.split(' ')
    val process =
      ProcessBuilder(parts)
        .redirectErrorStream(true)
        .start()

    val output =
      process.inputStream
        .bufferedReader()
        .readText()
        .trim()

    process.waitFor()
    output.ifEmpty { null }
  } catch (e: Exception) {
    null
  }
