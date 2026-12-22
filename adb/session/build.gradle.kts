plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":adb:wire"))
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}
