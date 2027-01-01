plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val pcManager=providers.gradleProperty("pcManager").orNull=="true"
android {
    sourceSets["main"].java.srcDir(if(pcManager)"src/pc/java" else "src/offline/java")
    if(pcManager){
        sourceSets["debug"].manifest.srcFile("src/pc/AndroidManifest.xml")
        sourceSets["release"].manifest.srcFile("src/pc/AndroidManifest.xml")
        sourceSets["main"].assets.srcDir("../desktop/dist")
    }
    System.getenv("MINT_KEYSTORE")?.let { path ->
        val privateKey = signingConfigs.create("privateRelease") {
            storeFile = file(path)
            storePassword = requireNotNull(System.getenv("MINT_STORE_PASSWORD"))
            keyAlias = requireNotNull(System.getenv("MINT_KEY_ALIAS"))
            keyPassword = requireNotNull(System.getenv("MINT_KEY_PASSWORD"))
        }
        buildTypes.getByName("release").signingConfig = privateKey
    }
    namespace = "dev.mint.mobile"
    buildFeatures { compose = true }
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.mint.mobile"
        minSdk = 28
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.0-alpha"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    if(pcManager) implementation(project(":bridge"))
    implementation(project(":ledger"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.work:work-runtime:2.10.1")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("net.zetetic:sqlcipher-android:4.9.0")
    implementation("androidx.sqlite:sqlite:2.5.2")
    testImplementation("junit:junit:4.13.2")
}

if(pcManager){
    val web=tasks.register<Exec>("buildPcManager"){
        workingDir(rootProject.file("desktop"))
        inputs.dir(rootProject.file("desktop/src"))
        inputs.files(rootProject.file("desktop/index.html"),rootProject.file("desktop/package-lock.json"),rootProject.file("desktop/tsconfig.json"))
        outputs.dir(rootProject.file("desktop/dist"))
        commandLine(if(System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm","run","build")
    }
    tasks.matching{it.name in setOf("preDebugBuild","preReleaseBuild")}.configureEach{dependsOn(web)}
    tasks.matching{it.name in setOf("mergeDebugAssets","mergeReleaseAssets")}.configureEach{dependsOn(web)}
}
