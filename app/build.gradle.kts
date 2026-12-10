plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.mangatranslate.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mangatranslate.app"
        minSdk = 26
        targetSdk = 35
        // 릴리스 워크플로가 태그와 실행 번호로 채운다. 로컬 빌드는 기본값을 쓴다.
        versionCode = (System.getenv("VERSION_CODE") ?: "3").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.2.0"
        // 64비트 ARM 폰용 라이브러리만 넣어 APK 크기를 줄인다(ONNX Runtime 이 ABI 하나에 20~30MB 다).
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // 서명 키 정보가 환경변수로 주어지면 그 키로, 없으면 디버그 키로 서명한다.
    // 같은 키로 서명해야 새 버전을 기존 앱 위에 그대로 설치할 수 있다.
    val keystoreFile = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() && file(it).exists() }
    signingConfigs {
        if (keystoreFile != null) {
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
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // 네이티브 라이브러리를 APK 안에서 압축해 내려받는 크기를 줄인다(설치할 때 풀린다).
    packaging { jniLibs { useLegacyPackaging = true } }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

// Robolectric 은 기본적으로 테스트 실행 중에 안드로이드 런타임 jar 를 직접 내려받는데,
// 그 요청이 실패하면(GitHub 빌드에서 실제로 실패했다) 렌더링 테스트가 전부 깨진다.
// 대신 Gradle 이 다른 의존성과 같은 방식으로 받아 두고, Robolectric 은 그 폴더만 보게 한다.
// 두 jar 는 같은 모듈의 서로 다른 버전이라, 한 구성에 같이 넣으면 Gradle 이 최신 버전 하나만 남긴다.
// 그래서 버전마다 구성을 따로 둔다.
val robolectricSdk34: Configuration by configurations.creating { isTransitive = false }
val robolectricSdk35: Configuration by configurations.creating { isTransitive = false }
val robolectricJars = layout.buildDirectory.dir("robolectric-jars")
// Sync 는 폴더를 받은 파일과 똑같이 맞춘다(예전 실행이 남긴 jar 가 문제를 가리지 못하게).
val copyRobolectricJars by tasks.registering(Sync::class) {
    from(robolectricSdk34, robolectricSdk35)
    into(robolectricJars)
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().asFile.absolutePath)
    testLogging {
        // 실패하면 원인 메시지까지 빌드 로그에 남긴다.
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    robolectricSdk34(libs.robolectric.android.all.v34)
    robolectricSdk35(libs.robolectric.android.all.v35)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.exifinterface)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.japanese)
    implementation(libs.onnxruntime.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.onnxruntime.desktop)
}
