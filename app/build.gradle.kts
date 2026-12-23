plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.kotlin.compose)
    id("com.google.dagger.hilt.android")
//    id("kotlin-kapt")
    id("com.google.devtools.ksp")
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.beeregg2001.komorebi"
    compileSdk = 35

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            // ★ true にすると、分割版(25MB)と、Universal版(50MB)の両方を出力してくれます！
            isUniversalApk = true
        }
    }

    defaultConfig {
        applicationId = "com.beeregg2001.Komorebi.recshelf"
        minSdk = 24
        targetSdk = 34
        versionCode = 19 // 数値を1つ上げる
        versionName = "1.1.1-Stable"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // --- C++ ビルド設定 (1/2): ABIの設定 ---
        externalNativeBuild {
            cmake {
                // 必要に応じて C++ コンパイラ引数を追加
                cppFlags("-std=c++17")
            }
        }
        ndk {
            // 低スペック端末(Android TV等)で一般的なアーキテクチャに限定してビルド時間を短縮
            // 実機が 64bit なら arm64-v8a、32bit なら armeabi-v7a です
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a"))
        }
    }

    // --- C++ ビルド設定 (2/2): CMakeLists.txt のパス指定 ---
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.30.5"
        }
    }

    // NDKのバージョンを明示的に指定（Android Studio の SDK Manager でインストール済みのもの）
    // 指定しない場合は最新が使われますが、固定したほうがビルドが安定します
    // ndkVersion = "25.1.8937393"

    // 署名の鍵は環境変数で渡す(GitHub Actions 用)。未指定なら release は未署名のまま
    val keystoreFile = System.getenv("KEYSTORE_FILE")
    if (keystoreFile != null) {
        signingConfigs {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
//            isMinifyEnabled = true       // コード圧縮を有効化
//            isShrinkResources = true     // 未使用の画像やリソースも削除
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time などの Java 8+ API を Android 7.0(API 24)以降で利用する。
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true // ★ BuildConfigクラスの生成を有効化
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.addAll(
                "-Xjvm-default=all",
                // ↓ この行を追加：TV Material3 の実験的API警告を無視（許可）します
                "-opt-in=androidx.tv.material3.ExperimentalTvMaterial3Api"
            )
        }
    }
}
configurations.all {
    resolutionStrategy {
        // 全ての Media3 モジュールをローカルの独自ビルドに強制上書きする
        val customVersion = "1.7.1-komorebi"
        force("androidx.media3:media3-exoplayer:$customVersion")
        force("androidx.media3:media3-extractor:$customVersion") // パッチ本体！
        force("androidx.media3:media3-ui:$customVersion")
        force("androidx.media3:media3-common:$customVersion")
        force("androidx.media3:media3-decoder:$customVersion")
        force("androidx.media3:media3-datasource:$customVersion")
        force("androidx.media3:media3-database:$customVersion")
        force("androidx.media3:media3-container:$customVersion")
        force("androidx.media3:media3-exoplayer-hls:$customVersion")
    }
}
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

//kapt {
//    correctErrorTypes = true
//}

// app/build.gradle.kts
//configurations.all {
//    resolutionStrategy {
//        // Kotlin 2.x のメタデータを正しく読み取れるバージョンに強制
//        force("org.jetbrains.kotlinx:kotlinx-metadata-jvm:0.9.0")
//        force("org.jetbrains.kotlin:kotlin-stdlib:2.1.0")
//        force("org.jetbrains.kotlin:kotlin-reflect:2.1.0")
//    }
//}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // 1. Compose BOM を最新に近いバージョンに更新 (ここが最重要)
    // 2023.10.01 だと Tv-Foundation 1.0.0-alpha11 と互換性がありません
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))

    // 2. 各ライブラリの指定 (バージョンは BOM が管理するので書かない)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation") // 追加
    implementation("androidx.compose.ui:ui-graphics")       // 追加

    // 【追加】拡張アイコンセット (CastConnected, Dns, Tv 等を使用するため)
    implementation("androidx.compose.material:material-icons-extended")

    // --- TV用ライブラリ ---
    // これらは BOM に含まれないため、バージョンを固定します
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.tv:tv-foundation:1.0.0-rc01")

    // --- Hilt ---
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("com.google.dagger:hilt-android:2.59.2")
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.runtime)
    "baselineProfile"(project(":baselineprofile"))
    ksp("com.google.dagger:hilt-compiler:2.59.2")

    // --- Retrofit ---
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // --- OkHttp ---
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    testImplementation("junit:junit:4.13.2")

    // --- Room (KSPへの移行を推奨) ---
    val room_version = "2.7.0-alpha11" // 2.7.0より安定している2.6.1を一旦推奨
    implementation("androidx.room:room-runtime:$room_version")
    implementation("androidx.room:room-ktx:$room_version")
    implementation("androidx.room:room-paging:$room_version")
    ksp("androidx.room:room-compiler:$room_version") // kaptからkspへ

    // --- Media3 ---
    val media3_version = "1.7.1-komorebi"
    implementation("androidx.media3:media3-exoplayer:$media3_version")
    implementation("androidx.media3:media3-ui:$media3_version")
    implementation("androidx.media3:media3-common:$media3_version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3_version")
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+1")

    // --- その他 ---
    implementation("io.coil-kt:coil-compose:2.5.0")
    implementation("androidx.paging:paging-runtime:3.3.0")
    implementation("androidx.paging:paging-compose:3.3.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.android.material:material:1.12.0")

    // Maven Central版の正しいID (DanmakuFlameMaster -> dfm)
    implementation("com.github.ctiao:dfm:0.9.25")

    // NDK Bitmap (バージョンは 0.9.21 を指定する必要があります)
    implementation("com.github.ctiao:ndkbitmap-armv7a:0.9.21")
//    implementation("com.github.ctiao:ndkbitmap-armv5:0.9.21")
//    implementation("com.github.ctiao:ndkbitmap-x86:0.9.21")

    compileOnly("org.checkerframework:checker-qual:3.33.0")

    // Baseline Profiles のインストールを管理するライブラリ
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")

    // Hilt Worker (これがないと HiltWorkerFactory が解決できず KAPT がエラーになります)
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Gemini
    implementation("com.google.ai.client.generativeai:generativeai:0.7.0")

    // --- Ktor Local Server & QR Code ---
    // BOMを使って、Geminiが裏で使うKtorクライアントとローカルサーバーのバージョンを強制統一
    implementation(platform("io.ktor:ktor-bom:2.3.12"))
    implementation("io.ktor:ktor-server-core") // ← バージョン番号はBOMが管理するので消す
    implementation("io.ktor:ktor-server-cio")  // ← バージョン番号はBOMが管理するので消す
    implementation("com.google.zxing:core:3.5.3")

    // ★ 追加: SMB (ファイルライブラリ) 用
    implementation("eu.agno3.jcifs:jcifs-ng:2.1.10")

//    implementation("org.videolan.android:libvlc-all:3.7.0")
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
}
