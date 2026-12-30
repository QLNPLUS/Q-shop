plugins { java }
// Export exactly the two reviewed API-sensitive business classes. No compilation
// or cross-loader dependency is performed by the Stonecutter-side build.
tasks.register<Sync>("exportQShopPilot") {
    from(sourceSets.main.get().java)
    include("com/qshop/api/CurrencyService.java", "com/qshop/trade/DynamicPricingService.java")
    into(layout.buildDirectory.dir("qshop-pilot-export"))
}
