plugins {
    application
}

group = "playground"
version = "0.1.0"

val lwjglVersion = "3.3.6"
val imguiVersion = "1.88.0" // 1.89+ Linux natives need glibc 2.38; 1.88 runs on glibc 2.33+
// Natives for every supported desktop so one build runs on Windows, macOS (Apple Silicon/Intel) and Linux.
val lwjglNatives = listOf("natives-windows", "natives-linux", "natives-macos-arm64", "natives-macos")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
    for (module in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-stb")) {
        implementation("org.lwjgl:$module")
        for (natives in lwjglNatives) runtimeOnly("org.lwjgl:$module::$natives")
    }
    implementation("io.github.spair:imgui-java-binding:$imguiVersion")
    implementation("io.github.spair:imgui-java-lwjgl3:$imguiVersion")
    for (os in listOf("windows", "linux", "macos")) runtimeOnly("io.github.spair:imgui-java-natives-$os:$imguiVersion")

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "playground.Main"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

// Single runnable jar for all platforms: java -jar build/libs/electrical-playground-desktop-all.jar
tasks.register<Jar>("fatJar") {
    group = "distribution"
    archiveClassifier = "all"
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes("Main-Class" to "playground.Main", "Enable-Native-Access" to "ALL-UNNAMED")
    }
    from(sourceSets.main.get().output)
    from(configurations.runtimeClasspath.map { cp -> cp.map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/*/module-info.class", "module-info.class")
}
