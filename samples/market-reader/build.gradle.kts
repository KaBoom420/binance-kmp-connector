plugins {
    kotlin("jvm") version "2.5.0"
    application
}

repositories {
    exclusiveContent {
        forRepository {
            maven { url = uri("../../build/staging") }
        }
        filter { includeGroup("io.github.kaboom420") }
    }
    mavenCentral()
}

dependencies {
    implementation("io.github.kaboom420:binance-kmp-connector:0.2.0")
}

kotlin { jvmToolchain(21) }
application { mainClass.set("MainKt") }
