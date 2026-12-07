pluginManagement {
    repositories {
        // 国内镜像优先：插件解析走腾讯云/阿里云，失败再回落到官方源。
        // 之前重构版把镜像全删了，导致国内网络下首轮依赖解析经常超时。
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 腾讯云镜像同时代理了 google() 与 mavenCentral() 的内容，
        // 放在最前面可以显著减少国内网络下的下载失败与超时。
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
    }
}

rootProject.name = "PureWater"
include(":app")
