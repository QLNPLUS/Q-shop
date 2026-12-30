pluginManagement { repositories { gradlePluginPortal(); mavenCentral(); maven("https://maven.kikugie.dev/releases") } }
plugins { id("dev.kikugie.stonecutter") version "0.10.2" }
rootProject.name = "qshop-multiversion"
val routing = java.util.Properties().apply {
    rootDir.resolve("dynamic-pricing-routing.properties").reader(Charsets.UTF_8).use { load(it) }
}
stonecutter { create(rootProject) {
    val native = rootDir.parentFile.resolve("platforms").listFiles().orEmpty().filter {
        it.resolve("gradle.properties").isFile && it.resolve("gradlew.bat").isFile &&
            it.name.substringBefore('-') in setOf("fabric","forge","neoforge")
    }.sortedBy { it.name }
    require(native.map { "target." + it.name }.toSet() == routing.stringPropertyNames().filter { it.startsWith("target.") }.toSet())
    require(native.size == 24)
    native.forEach { dir ->
        val props = java.util.Properties()
        dir.resolve("gradle.properties").reader(Charsets.UTF_8).use { props.load(it) }
        val actual = if (dir.name.startsWith("forge-"))
            Regex("net\\.minecraftforge:forge:([0-9.]+)-[0-9.]+").find(dir.resolve("build.gradle").readText())!!.groupValues[1]
        else props.getProperty("minecraft_version")
        require(actual == dir.name.substringAfter("-"))
        version(dir.name, actual)
    }
    vcsVersion = "fabric-1.20.1"
} }
