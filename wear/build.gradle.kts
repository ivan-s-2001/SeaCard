plugins { alias(libs.plugins.android.application) }

android {
    namespace = "ru.merrcurys.seacard.wear"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig {
        applicationId = "ru.merrcurys.seacard.quick"
        minSdk = 28
        targetSdk = 37
        versionCode = 30
        versionName = "4.0.0-watch"
    }
    sourceSets.getByName("main").res.srcDir(rootProject.file("shared/brand/res"))
    sourceSets.getByName("main").java.srcDir(rootProject.file("shared/watch/src/main/java"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}
