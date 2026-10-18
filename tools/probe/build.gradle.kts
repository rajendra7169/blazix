plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.coroutines.core)
}

application {
    mainClass = "com.blazify.video.tools.probe.ProbeKt"
}
