import com.android.build.api.withAndroid
import de.infix.testBalloon.gradlePlugin.internal.layer.kotlin2420.withTestBalloon
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPom
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.api.tasks.bundling.Jar
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.plugins.signing.Sign
import org.gradle.plugins.signing.SigningExtension
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.kotlin.gradle.ExperimentalJsTestDsl
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.net.URI

fun KotlinMultiplatformExtension.compilerOptions(withWasmMetadata: Boolean = false) {
    targets.configureEach { target ->
        val targetName = target.name
        target.compilations.configureEach { compilation ->
            compilation.compileTaskProvider.configure {
                compilerOptions {
                    freeCompilerArgs.add("-Xexpect-actual-classes")
                    freeCompilerArgs.add("-Xdont-warn-on-error-suppression")
                    if (targetName == "wasmJs" || targetName == "js" || (withWasmMetadata && targetName == "metadata")) {
                        optIn.add("kotlin.js.ExperimentalWasmJsInterop")
                    }
                    if (!freeCompilerArgs.get()
                            .contains("-Xwarning-level=SERIALIZABLE_WITH_ON_TYPE_HAS_NO_EFFECT:disabled")
                    ) {
                        freeCompilerArgs.add("-Xwarning-level=SERIALIZABLE_WITH_ON_TYPE_HAS_NO_EFFECT:disabled")
                    }
                }
            }
        }
    }
}

fun KotlinMultiplatformExtension.kotlinJsTargets(withNode: Boolean = true) {
    js {
        useEsModules()
        browser {
            @OptIn(ExperimentalJsTestDsl::class)
            test {
                it.headless.set(true)
                it.chromium()
                it.withTestBalloon(this@js)
            }
        }
        if (withNode) {
            nodejs {
            }
        }
        compilerOptions {
            target.set("es2015")
        }
    }
}

fun KotlinMultiplatformExtension.kotlinWasmTargets(withNode: Boolean = true) {
    wasmJs {
        useEsModules()
        browser {
            @OptIn(ExperimentalJsTestDsl::class)
            test {
                it.headless.set(true)
                it.chromium()
                it.withTestBalloon(this@wasmJs)
            }
        }
        if (withNode) {
            nodejs {
            }
        }
        compilerOptions {
            target.set("es2015")
        }
    }
}

fun KotlinMultiplatformExtension.kotlinJvmTargets(target: String = "25") {
    jvmToolchain {
        it.languageVersion.set(JavaLanguageVersion.of(target))
    }
    jvm {
        compilations.configureEach {
            it.compileTaskProvider.configure {
                compilerOptions {
                    freeCompilerArgs.add("-Xjsr305=strict")
                }
            }
        }
    }
}

fun KotlinJvmProjectExtension.kotlinJvmTargets(target: String = "25") {
    jvmToolchain {
        it.languageVersion.set(JavaLanguageVersion.of(target))
    }
}

/**
 * API level the android artefacts are compiled against.
 *
 * AGP 9 refuses to combine `com.android.library` with `org.jetbrains.kotlin.multiplatform`, so the
 * android target of a multiplatform module comes from `com.android.kotlin.multiplatform.library`
 * and is configured through an `android {}` block of the kotlin extension rather than a top level
 * `android` block. That block is contributed by the Android Gradle plugin as a target preset, so
 * it is only visible in the build script of a module that applies the plugin - which is why the
 * android target is configured there and not from this file.
 */
const val androidCompileSdk = 37

/**
 * Lowest android api level the client supports.
 */
const val androidMinSdk = 21

/**
 * Bytecode level of the android compilations. Deliberately lower than the JVM toolchain, so that
 * the tooling the plugin drives stays able to read the output.
 */
val androidJvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11

/**
 * The default hierarchy template extended with a `client` group holding every Ktor-backed target.
 *
 * The default template keeps the Android target out of the `jvm` group, so without this the
 * android target would not see a single line of the JVM client implementation. Sharing the client
 * half is what keeps the android and native flavours from becoming further copies of it - the
 * server half stays in `jvmMain` and is therefore not published for either.
 *
 * Inside the group `jvmAndAndroid` narrows further to the two JVM-flavoured targets, because they
 * are the only ones with `java.math.BigDecimal` and system properties available to them.
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun KotlinMultiplatformExtension.kiluaHierarchyTemplate() {
    applyDefaultHierarchyTemplate {
        common {
            group("client") {
                group("jvmAndAndroid") {
                    withJvm()
                    // Not the built-in withAndroidTarget(): the android target of a multiplatform
                    // module is created by AGP and is not a KGP KotlinAndroidTarget.
                    @Suppress("UnstableApiUsage")
                    withAndroid()
                }
                group("native") {
                    withLinux()
                }
            }
        }
    }
}

/**
 * The Kotlin/Native targets a module publishes, as far as the host running the build supports.
 *
 * Declaring an apple target on a host that cannot build it fails the build outright, so the apple
 * targets are only registered where Xcode is available. Linux and mingw cross-compile klibs from
 * any host, which is what lets the common case of a linux-only client be developed anywhere.
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun KotlinMultiplatformExtension.kotlinNativeTargets() {
    val host = System.getProperty("os.name").orEmpty()
    val onAppleHost = host.contains("Mac") || host.contains("Darwin")
    if (onAppleHost) {
        iosArm64()
        iosX64()
        iosSimulatorArm64()
        macosArm64()
    }
    linuxX64()
    linuxArm64()
    mingwX64()
}

const val kiluaRpcProjectName = "Kilua RPC"
const val kiluaRpcProjectDescription = "Fullstack RPC library for Kotlin/Wasm and Kotlin/JS"
const val kiluaRpcUrl = "https://github.com/rjaros/kilua-rpc"
const val kiluaRpcVcsUrl = "scm:git:git://github.com/rjaros/kilua-rpc.git"

fun MavenPom.defaultPom() {
    name.set(kiluaRpcProjectName)
    description.set(kiluaRpcProjectDescription)
    inceptionYear.set("2024")
    url.set(kiluaRpcUrl)
    licenses {
        it.license {
            it.name.set("MIT")
            it.url.set("https://opensource.org/licenses/MIT")
            it.distribution.set("https://opensource.org/licenses/MIT")
        }
    }
    developers {
        it.developer {
            it.id.set("rjaros")
            it.name.set("Robert Jaros")
            it.url.set("https://github.com/rjaros/")
        }
    }
    scm {
        it.url.set(kiluaRpcUrl)
        it.connection.set(kiluaRpcVcsUrl)
        it.developerConnection.set(kiluaRpcVcsUrl)
    }
}

fun Project.setupPublishing() {
    val isSnapshot = hasProperty("SNAPSHOT")
    extensions.getByType(PublishingExtension::class.java).run {
        publications.withType(MavenPublication::class.java).all {
            if (!isSnapshot) it.artifact(this@setupPublishing.tasks.getByName("javadocJar"))
            it.pom {
                it.defaultPom()
            }
        }
    }
    extensions.getByType(SigningExtension::class.java).run {
        if (!isSnapshot) {
            // CI supplies the armored key and its passphrase as project properties. Without them the
            // extension keeps Gradle's default signatory, so a local keyring still works unchanged.
            val signingKey = this@setupPublishing.findProperty("signingKey")?.toString()
            val signingPassword = this@setupPublishing.findProperty("signingPassword")?.toString()
            if (signingKey != null && signingPassword != null) {
                useInMemoryPgpKeys(signingKey, signingPassword)
            }
            sign(extensions.getByType(PublishingExtension::class.java).publications)
        }
    }
    // Workaround https://github.com/gradle/gradle/issues/26091
    tasks.withType(AbstractPublishToMaven::class.java).configureEach {
        val signingTasks = tasks.withType(Sign::class.java)
        it.mustRunAfter(signingTasks)
    }
}

fun Project.setupDokka(path: String = "modules/") {
    tasks.register("javadocJar", Jar::class.java) {
        // javadocJar is empty, but it is required for publishing to Maven Central. Dokka generates the actual documentation.
        it.archiveClassifier.set("javadoc")
    }

    extensions.getByType(DokkaExtension::class.java).run {
        dokkaSourceSets.configureEach {
            it.sourceLink {
                it.localDirectory.set(projectDir.resolve("src"))
                it.remoteUrl.set(URI("https://github.com/rjaros/kilua-rpc/tree/main/$path${project.name}/src"))
                it.remoteLineSuffix.set("#L")
            }
        }
    }
}
