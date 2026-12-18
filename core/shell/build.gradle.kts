plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.dmedit.core.shell"
    compileSdk = 34

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets.getByName("test").resources.srcDir(
        rootProject.file("app/src/main/assets/profiles/soul_knight/presets")
    )
    testOptions.unitTests.all {
        val main = rootProject.file("app/src/main")
        it.inputs.files(main.resolve("AndroidManifest.xml"), main.resolve("assets/profiles/soul_knight/profile.json"))
        it.inputs.dir(main.resolve("assets/profiles/soul_knight/schemas"))
        it.inputs.dir(main.resolve("assets/profiles/soul_knight/catalogs"))
        it.systemProperty("appMainDir", main.absolutePath)
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:native-bridge"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.libsu.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
