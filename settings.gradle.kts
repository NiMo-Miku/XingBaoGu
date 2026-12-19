pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public")
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public")
        google()
        mavenCentral()
    }
}

rootProject.name = "xingbaogu"

// 阶段 1：纯 JVM 模块（不需要 Android SDK）
include(":core:model")
include(":core:common")
include(":domain")
include(":core:database")
include(":core:datastore")
include(":core:ui")
include(":core:network")

// 阶段 2+ 再启用（需要 Android SDK）：
// include(":feature:bill")
// include(":feature:statistics")
// include(":feature:calendar")
// include(":feature:asset")
// include(":feature:settings")
include(":app")
