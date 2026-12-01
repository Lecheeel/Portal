// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    dependencies {
        constraints {
            // Keep these constraints on the build classpath, where AGP resolves these libraries.
            add("classpath", "com.google.guava:guava:33.7.2-jre")
            add("classpath", "org.bouncycastle:bcpkix-jdk18on:1.86")
            add("classpath", "org.bouncycastle:bcprov-jdk18on:1.86")
            add("classpath", "org.bouncycastle:bcutil-jdk18on:1.86")
            add("classpath", "org.apache.commons:commons-lang3:3.18.0")
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.6")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.jetbrains.kotlin.jvm) apply false
    alias(libs.plugins.jetbrains.kotlin.serialization) apply false
    alias(libs.plugins.jetbrains.kotlin.compose) apply false
}

subprojects {
    configurations.configureEach {
        if (name.startsWith("unified-test-platform-")) {
            // AGP resolves each Android test tool on a separate host classpath.
            dependencyConstraints.addAll(listOf(
                "com.google.guava:guava:33.7.2-jre",
                "org.apache.commons:commons-lang3:3.18.0",
                "org.apache.httpcomponents:httpclient:4.5.14",
                "org.bouncycastle:bcpkix-jdk18on:1.86",
                "org.bouncycastle:bcprov-jdk18on:1.86",
                "org.bouncycastle:bcutil-jdk18on:1.86",
            ).map { project.dependencies.constraints.create(it) })
        }
    }
}
