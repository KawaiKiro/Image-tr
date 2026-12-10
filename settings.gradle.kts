pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Robolectric 의 안드로이드 런타임 jar(150~200MB)는 Maven Central 이 429(요청 과다)로 거절하는 일이 있다.
        // GitHub 빌드에서 실제로 그렇게 실패했다. 이런 큰 묶음만 구글이 운영하는 Maven Central 미러에서 먼저 찾는다.
        maven {
            name = "MavenCentralGoogleMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeGroup("org.robolectric")
                // ONNX Runtime 도 수십 MB 라 같은 이유로 미러에서 먼저 찾는다.
                includeGroup("com.microsoft.onnxruntime")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "manga-translator"
include(":app")
