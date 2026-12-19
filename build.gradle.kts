import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile

plugins {
    alias(libs.plugins.kmp)
    alias(libs.plugins.serialization)
    alias(libs.plugins.android)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven)
}

group = "io.github.kaboom420"
version = "0.3.0"

kotlin {
    explicitApi()
    compilerOptions { allWarningsAsErrors.set(true) }
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()
    jvmToolchain(21)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    android {
        namespace = "io.github.kaboom420.binance"
        compileSdk = 37
        minSdk = 26
        withHostTest {}
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
    js {
        browser()
        nodejs()
    }
    wasmJs {
        browser()
        nodejs()
    }
    linuxX64()
    macosArm64()
    iosArm64()
    iosSimulatorArm64()

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("okHttp") {
                withJvm()
                withCompilations { it.target.name == "android" }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            api(libs.serialization.json)
            implementation(libs.ktor.core)
            implementation(libs.ktor.websockets)
            implementation(libs.hmac.sha2)
        }
        getByName("okHttpMain").dependencies { implementation(libs.ktor.okhttp) }
        getByName("androidDeviceTest").dependencies { implementation(libs.android.runner) }
        appleMain.dependencies { implementation(libs.ktor.darwin) }
        linuxMain.dependencies { implementation(libs.ktor.curl) }
        webMain.dependencies { implementation(libs.ktor.js) }
        if (providers.gradleProperty("live").orNull == "true") {
            commonTest { kotlin.srcDir("src/publicTest/kotlin") }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
            implementation(libs.ktor.mock)
        }
    }
}

// Keep local paths out of JS, Wasm and native artifacts and their source maps.
val relativeSources = "-Xklib-relative-path-base=${layout.projectDirectory.asFile.absolutePath}"
tasks.withType<KotlinNativeCompile>().configureEach { compilerOptions.freeCompilerArgs.add(relativeSources) }
tasks.withType<Kotlin2JsCompile>().configureEach { compilerOptions.freeCompilerArgs.add(relativeSources) }

val repositoryUrl = "https://github.com/KaBoom420/binance-kmp-connector"

dokka {
    moduleName.set("Binance KMP Connector")
    moduleVersion.set(project.version.toString())
    dokkaPublications.configureEach {
        failOnWarning.set(true)
        // Include shared typed services in both generated Futures product pages.
        // Dokka can link inherited enum members to an unrelated enum entry.
        // The two product pages link directly to the shared FuturesApi contract.
        suppressInheritedMembers.set(true)
        suppressObviousFunctions.set(true)
    }
    dokkaSourceSets.configureEach {
        reportUndocumented.set(true)
        sourceLink {
            localDirectory.set(layout.projectDirectory.dir("src"))
            remoteUrl.set(uri("$repositoryUrl/blob/v${project.version}/src"))
            remoteLineSuffix.set("#L")
        }
    }
    dokkaSourceSets.named("commonMain") {
        includes.from("docs/module.md")
        samples.from("src/commonTest/kotlin/io/github/kaboom420/binance/Examples.kt")
    }
}

// The generated site contains distributed JavaScript, icons and fonts.
val projectNotices = listOf("LICENSE", "NOTICE", "TRADEMARKS.md", "THIRD-PARTY-NOTICES.txt")
val licenseNotices = listOf("licenses/Binance-MIT.txt", "licenses/Binance-Postman-MIT.txt")
val documentationNotices = (projectNotices + licenseNotices)
    .map { layout.projectDirectory.file(it).asFile to it }
val documentationFolder = layout.buildDirectory.dir("dokka/html")
tasks.named("dokkaGeneratePublicationHtml") {
    inputs.files(documentationNotices.map { it.first })
    doLast {
        for ((file, path) in documentationNotices) {
            file.copyTo(documentationFolder.get().file(path).asFile, overwrite = true)
        }
    }
}

tasks.withType<Jar>().configureEach {
    if (name == "jvmJar" || name.endsWith("SourcesJar") || name.endsWith("DokkaJavadocJar")) {
        from(projectNotices) { into("META-INF") }
        from(licenseNotices) { into("META-INF/licenses") }
    }
}

mavenPublishing {
    coordinates(project.group.toString(), project.name, project.version.toString())
    if (providers.gradleProperty("central").orNull == "true") {
        publishToMavenCentral()
        signAllPublications()
    }
    pom {
        name.set("Binance KMP Connector")
        description.set("Independent Kotlin Multiplatform connector for Binance REST, WebSocket RPC and streams across Spot, Futures, Options and other products.")
        url.set(repositoryUrl)
        licenses {
            license {
                name.set("Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("KaBoom420")
                name.set("KaBoom420")
                url.set("https://github.com/KaBoom420")
            }
        }
        scm {
            url.set(repositoryUrl)
            connection.set("scm:git:$repositoryUrl.git")
            developerConnection.set("scm:git:ssh://git@github.com/KaBoom420/binance-kmp-connector.git")
        }
    }
}

publishing {
    repositories {
        maven {
            name = "staging"
            url = layout.buildDirectory.dir("staging").get().asFile.toURI()
        }
    }
}

tasks.named<org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest>("jsNodeTest") {
    useMocha { timeout = "60000" }
}

val jvmTests = tasks.named<Test>("jvmTest") {
    exclude("**/Public*Test*")
}

tasks.register<Test>("publicApiTest") {
    group = "verification"
    description = "Read public Binance market data via REST, WebSocket RPC and streams without credentials"
    testClassesDirs = jvmTests.get().testClassesDirs
    classpath = jvmTests.get().classpath
    include("**/Public*Test.class")
    exclude("**/PublicSoakTest*")
    outputs.upToDateWhen { false }
}

tasks.register<Test>("streamSoakTest") {
    group = "verification"
    description = "Monitor four public trade and order-book subscriptions for a fixed duration"
    testClassesDirs = jvmTests.get().testClassesDirs
    classpath = jvmTests.get().classpath
    include("**/PublicSoakTest.class")
    systemProperty("binance.soak.seconds", providers.gradleProperty("soakSeconds").orElse("600").get())
    testLogging.showStandardStreams = true
    outputs.upToDateWhen { false }
}
