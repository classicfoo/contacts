plugins { id("com.android.application") }
android {
    namespace = "com.classicfoo.contacts"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.classicfoo.contacts"
        minSdk = 29
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.2"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.googlecode.ez-vcard:ez-vcard:0.12.1") {
        exclude(group = "org.jsoup")
        exclude(group = "org.freemarker")
        exclude(group = "com.fasterxml.jackson.core")
    }
    testImplementation("junit:junit:4.13.2")
}
