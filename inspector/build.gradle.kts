plugins {
    id("com.android.application")
}

android {
    namespace = "com.kunukuntla.a11yinspector"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kunukuntla.a11yinspector"
        minSdk = 26
        targetSdk = 35
        // CI passes the run number so every build installs over the last one.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = "1.0.$versionCode"
        // Supabase sign-in: the project's URL and anon (public) key, from CI's secrets.
        // (The anon key is public by design - Supabase's row-level security protects the data.)
        fun setting(prop: String, env: String, default: String) =
            ((project.findProperty(prop) as String?) ?: System.getenv(env))?.takeIf { it.isNotBlank() } ?: default
        val supabaseUrl = setting("supabaseUrl", "SUPABASE_URL", "https://qzzcpuvcrhbasnnsfvgt.supabase.co")
        val supabaseKey = setting("supabaseKey", "SUPABASE_ANON_KEY",
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InF6emNwdXZjcmhiYXNubnNmdmd0Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3Njk1NDc2MTgsImV4cCI6MjA4NTEyMzYxOH0._MAMf4jVmNBarBLM1nSKdbjeq7lxRUjfQCnf5cxK4X8")
        buildConfigField("String", "SUPABASE_URL", "\"${supabaseUrl.trim()}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${supabaseKey.trim()}\"")
        // ⬆ In-app updates: the branch this build comes from (CI passes it); empty = no update check.
        val updateChannel = (project.findProperty("updateChannel") as String?)?.trim() ?: ""
        buildConfigField("String", "UPDATE_CHANNEL", "\"$updateChannel\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        // The same fixed debug key as the main app, so updates install over the old one.
        getByName("debug") {
            storeFile = file("../app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
            // Shipped as a release would be: not debuggable. Android then compiles and optimises the
            // app fully (a debuggable app runs with fewer speed optimisations), R8 optimises the code
            // too, and the app's private folder (its sign-in) can't be read over a USB cable with
            // "run-as". Same key as before, so phones update over the old build as always.
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}


dependencies {
    testImplementation("junit:junit:4.13.2")
}
