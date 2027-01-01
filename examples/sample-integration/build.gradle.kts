plugins {
    java
}

group = "com.reportdesk.examples"
version = "1.13.0"

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
}

dependencies {
    // ReportDesk API surface only. Integration code must never touch
    // com.reportdesk.* implementation classes outside com.reportdesk.api.
    compileOnly(project(":"))

    // Same baseline as ReportDesk itself: compiling against the oldest 1.20 API
    // guarantees the example runs on every supported server core.
    compileOnly("org.spigotmc:spigot-api:1.20.1-R0.1-SNAPSHOT")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
    // compileOnly(project(":")) resolves to the root shadow jar (the plain jar is disabled),
    // so every compile task must declare its dependency on that output explicitly.
    dependsOn(rootProject.tasks.named("shadowJar"))
}

tasks.processResources {
    filteringCharset = "UTF-8"
}

// The example jar is a plain plugin jar: no shading needed because it depends on
// nothing beyond the Bukkit API and ReportDesk's own API interfaces.
tasks.jar {
    archiveBaseName.set("ReportDeskSampleIntegration")
}
