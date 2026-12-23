plugins {
    id("com.android.application")
}

android {
    namespace = "com.starwire.game"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
        targetSdk = 34
    }

    // WIRED (ワイヤーフレーム版) と TEXER (テクスチャ版) は別アプリとして共存できる
    flavorDimensions += "edition"
    productFlavors {
        create("wired") {
            dimension = "edition"
            applicationId = "com.starwire.game"
            versionCode = 2
            versionName = "1.1.0"
            resValue("string", "app_name", "WIRED")
        }
        create("texer") {
            dimension = "edition"
            applicationId = "com.starwire.texer"
            versionCode = 1
            versionName = "1.0.0"
            resValue("string", "app_name", "TEXER")
        }
    }

    // android/debug.keystore があればそれで署名する (無ければ各環境の標準デバッグ鍵)
    signingConfigs {
        getByName("debug") {
            val ks = rootProject.file("debug.keystore")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 個人配布用: デバッグ鍵で署名して、そのままサイドロード可能な APK にする
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// npm run build の成果物 (game/dist = WIRED, game/dist-texer = TEXER) を flavor ごとの assets/www へコピー
val webDirs = mapOf("wired" to "../game/dist", "texer" to "../game/dist-texer")
webDirs.forEach { (flavor, dir) ->
    val cap = flavor.replaceFirstChar { it.uppercase() }
    val copy = tasks.register<Sync>("copyWeb$cap") {
        val src = rootProject.file(dir)
        from(src)
        into(layout.projectDirectory.dir("src/$flavor/assets/www"))
        doFirst {
            if (!src.resolve("index.html").exists()) {
                throw GradleException("$dir が見つかりません。先に 'npm run build' を実行してください。")
            }
        }
    }
    tasks.matching { it.name.startsWith("pre$cap") && it.name.endsWith("Build") }.configureEach { dependsOn(copy) }
}
