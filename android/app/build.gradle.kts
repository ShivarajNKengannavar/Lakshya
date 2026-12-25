plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.lakshya.mobile"
    compileSdk {
        version = release(36)
    }
    defaultConfig {
        applicationId = "com.lakshya.mobile"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "0.1.6"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.work)
    implementation(libs.okhttp)
    implementation(libs.androidx.security.crypto)
}

/** Bundles the website's intro film (site/intro.html and its animation library) into the app, so both always match. */
abstract class IntroAssetsTask : DefaultTask() {
    @get:InputFile abstract val introHtml: RegularFileProperty
    @get:InputFile abstract val gsap: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun copy() {
        val out = outputDir.get().asFile.resolve("intro")
        out.deleteRecursively(); out.resolve("vendor").mkdirs()
        introHtml.get().asFile.copyTo(out.resolve("intro.html"), overwrite = true)
        gsap.get().asFile.copyTo(out.resolve("vendor/gsap.min.js"), overwrite = true)
    }
}
val introAssets = tasks.register<IntroAssetsTask>("introAssets") {
    introHtml.set(rootProject.layout.projectDirectory.file("../site/intro.html"))
    gsap.set(rootProject.layout.projectDirectory.file("../site/vendor/gsap.min.js"))
}
androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(introAssets, IntroAssetsTask::outputDir) }
}
