import java.util.Properties
plugins { java }
val routing = Properties().apply {
    rootDir.resolve("dynamic-pricing-routing.properties").reader(Charsets.UTF_8).use { load(it) }
}
val profile = routing.getProperty("target." + project.name) ?: error("No native pricing profile for " + project.name)
val pricingEnabled = routing.getProperty("profile." + profile)?.split(',')?.filter { it.isNotBlank() }?.toSet()
    ?: error("Missing pricing profile " + profile)
val pricingFlags = routing.getProperty("flags").split(',')
require(pricingEnabled.all { it in pricingFlags })
stonecutter {
    constants { pricingFlags.forEach { flag -> put(flag, flag in pricingEnabled) } }
}
tasks.register<Sync>("exportDynamicPricingSources") {
    from(sourceSets.main.get().java)
    include("com/qshop/trade/DynamicPricingService.java")
    into(layout.buildDirectory.dir("qshop-pricing-export"))
}

// A read-only plan and an explicit, optional native check/build per Stonecutter node.
apply(from = rootDir.resolve("native-entry.gradle.kts"))
