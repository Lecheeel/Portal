pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven ( url = "https://maven.aliyun.com/nexus/content/repositories/google")
        maven ( url = "https://maven.aliyun.com/nexus/content/groups/public/" )
        maven ( url = "https://maven.aliyun.com/nexus/content/repositories/jcenter")
        maven (url = "https://maven.pkg.jetbrains.space/public/p/ktor/eap")
        maven (url = "https://dl.bintray.com/kotlin/kotlin-eap" )
        maven (url = "https://jitpack.io" )
    }
    components {
        // These two Android test tools bring in different gRPC/Netty versions.
        val nettyModules = listOf(
            "buffer", "codec", "codec-http", "codec-http2", "codec-socks", "common",
            "handler", "handler-proxy", "resolver", "transport", "transport-native-unix-common",
        )
        for (tool in listOf("com.google.testing.platform:core", "com.android.tools.emulator:proto")) {
            withModule(tool) {
                allVariants {
                    withDependencyConstraints {
                        for (module in nettyModules) add("io.netty:netty-$module:4.1.137.Final")
                        add("com.google.guava:guava:33.7.2-jre")
                    }
                }
            }
        }
    }
}

buildscript {
    repositories {
        mavenCentral()
        maven {
            url = uri("https://storage.googleapis.com/r8-releases/raw")
        }
    }
    dependencies {}
}

rootProject.name = "LocationService"
include(":app")
include(":xposed")
include(":system-api")
include(":nmea")
include(":core")
include(":detector")
include(":designsystem")
