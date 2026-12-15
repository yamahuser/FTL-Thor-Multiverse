plugins {
 id("com.android.library")
 id("org.jetbrains.kotlin.android")
}
android {
 namespace = "ftl.thor.multiverse"
 compileSdk = 34
 defaultConfig { minSdk = 26 }
 // THOR-PERSONAL: mods/modlist.json (the personal mod list, its pages and downloads) is read by the My mods screen.
 sourceSets["main"].assets.srcDir("../mods")
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies {
 api("org.jdom:jdom2:2.0.6.1")
 api(files("../app/libs/jorbis-core.jar"))
 implementation("org.slf4j:slf4j-api:1.7.25")
 implementation("org.jetbrains:annotations:24.0.1")
}
