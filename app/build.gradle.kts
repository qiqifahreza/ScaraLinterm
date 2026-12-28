plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// AAPT rejects Markdown under res. Keep the per-folder guides in Git only.
val packagedRes = layout.buildDirectory.dir("generated/scaraRes")
val prepareScaraResources = tasks.register<Sync>("prepareScaraResources") {
    from("src/main/res") { exclude("**/README.md") }
    into(packagedRes)
}

android {
    sourceSets.getByName("main").res.setSrcDirs(listOf(packagedRes))
    namespace = "com.rootterm.launcher"
    compileSdk = 37
    androidResources {
        noCompress += "tgz"
        ignoreAssetsPatterns += "README.md"
    }

    defaultConfig {
        applicationId = "com.rootterm.launcher"
        minSdk = 31
        targetSdk = 37
        versionCode = 4
        versionName = "1.3.0-beta.1"
    }

    ndkVersion = "28.2.13676358"
    externalNativeBuild.ndkBuild.path = file("src/main/jni/Android.mk")

    val releaseStore = providers.environmentVariable("ROOTTERM_KEYSTORE").orNull
    if (releaseStore != null) {
        signingConfigs.create("distribution") {
            storeFile = file(releaseStore)
            storePassword = providers.environmentVariable("ROOTTERM_STORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("ROOTTERM_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("ROOTTERM_KEY_PASSWORD").get()
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("distribution")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = true
    }
}

// The upstream AAR contains Java classes and obsolete JNI binaries only.
// Use its classes alongside our NDK-built libtermux.so on every ABI.
val emulatorArchive = configurations.create("emulatorArchive") { isTransitive = false }
val extractEmulator = tasks.register<Sync>("extractEmulator") {
    from(emulatorArchive.elements.map { zipTree(it.single().asFile) }) { include("classes.jar") }
    into(layout.buildDirectory.dir("emulator"))
}

dependencies {
    add(emulatorArchive.name, "com.termux.termux-app:terminal-emulator:0.118.0@aar")
    implementation(files(layout.buildDirectory.file("emulator/classes.jar")).builtBy(extractEmulator))
    testImplementation("junit:junit:4.13.2")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.activity:activity-compose:1.13.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("com.termux.termux-app:terminal-view:0.118.0") {
        exclude(group = "com.termux.termux-app", module = "terminal-emulator")
    }
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}

tasks.named("preBuild") { dependsOn(prepareScaraResources) }
