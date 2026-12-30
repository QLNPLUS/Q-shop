pluginManagement { repositories { gradlePluginPortal(); mavenCentral(); maven("https://maven.kikugie.dev/releases") } }
plugins { id("dev.kikugie.stonecutter") version "0.10.2" }
rootProject.name = "qshop-core-stonecutter-pilot"
stonecutter { create(rootProject) {
    // Pilot only: the other 22 native targets are deliberately not altered.
    listOf("fabric-1.20.1", "fabric-1.21.1").forEach { id ->
        val props = java.util.Properties()
        val file = rootDir.parentFile.resolve("platforms/$id/gradle.properties")
        file.reader(Charsets.UTF_8).use { props.load(it) }
        require(props.getProperty("minecraft_version") == id.substringAfter("-"))
        version(id, props.getProperty("minecraft_version"))
    }
    vcsVersion = "fabric-1.20.1"
} }
