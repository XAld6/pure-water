pluginManagement {
    repositories {
        val isCi = System.getenv("CI") == "true"
        if (isCi) {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
        // 国内开发优先走腾讯云/阿里云镜像，CI 环境下镜像仅作兜底
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        if (!isCi) {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val isCi = System.getenv("CI") == "true"
        if (isCi) {
            google()
            mavenCentral()
        }
        // 腾讯云镜像同时代理了 google() 与 mavenCentral() 的内容，
        // 本地开发放最前面减少超时；CI 环境下放官方源之后兜底。
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/public")
        if (!isCi) {
            google()
            mavenCentral()
        }
    }
}

rootProject.name = "PureWater"
include(":app")
