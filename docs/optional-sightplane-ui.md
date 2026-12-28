# Optional Sightplane UI for QShop, Requester and SellBox

**Experimental branch only.** Manual testing: Minecraft 1.20.1 Forge 47.4.20 (Java 17) or 1.21.1 NeoForge 21.1.248 (Java 21). The existing matching **Sightplane UI Library surface1** is the sole optional visual dependency. The host Sightplane mod and Sightplane Config Mod are **not required**. Use the QShop, Requester and SellBox files from one loader/game folder only. Do not mix with Fabric or a different MC version. Do not install a second copy of a mod with the same ID.

## Switch locally

The default is automatic: a compatible library enables the enhanced screens. In Mods → QShop → Config, choose Automatic or Use original. Client chat command: `/qshopui status`, `/qshopui off`, `/qshopui auto`. On disk: `config/qshop-client.toml`, `[presentation]`, `useSightplaneUi = true|false`. This sets the client's preference for the three family mods together; reopen the shop/box. Uninstalling the visual library also restores the original UI on next game launch. The server does not need the UI library and cannot change this preference.

## Boundary/exceptions

- QShop owns native purchase/sell/barter confirmation, entries with authoritative prices, wallets, inventory, owner/editor identity and all protocol handling. The surface adds no actions or network messages. It keeps the original formatted item, currency and market data where the library should not replace their typography. The original interface remains a full implementation, not an imitation.
- Covered shop screens: catalogue and tabs, buying/selling/trading, live price chart, entry/merchant and shop/tab settings, item picker and NBT tree with modal, and Requester's merchant/offer selection. The newer add-ons also adapt the native Requester and SellBox containers, item/settings tabs, automation and command-only SellBox as appropriate. Third-party JEI-owned windows, world renderers, business commands, NBT editors' native input carets and actual item/price chart rendering retain their owning implementation.
- No optional type appears in the shared QShop or add-on class descriptors. Client-only registration, library ID and public API capability probe precede theme use. Failed/old API is reported locally and falls back. Add-ons also check for the new QShop visual bridge, and do not require a new server protocol.
- Shared UI cases: actual panels get the library border; normal form rows stay clear; explanatory type, standard peer spacing/gutters, same-tier buttons, divider and selection are library roles. Authentic domain-specific colours and icons keep their meaning (e.g. quantities, money, price direction). No new card style for a price.
- Experimental source lives only in the two verified loader targets. In particular there is no Fabric UI Library here; do not label current 1.21.x/26.x release artifacts as carrying this feature. Port the UI library and test a matching game/loader before enabling any future target. 
- Screen input and commit/test coverage remain the responsibility of each participating mod; GUI screenshots alone do not validate transactions.

## Build

Run the Gradle wrapper in either supported platform directory, on the stated Java version: `gradlew build`. In a fully cached environment, use `--offline` and (for Neo) the pre-existing pinned JEI Maven mirror if required via `-PqshopJeiMaven=...`. Builds deliberately have no sources or files from a third-party installed library on their compile classpath. Distribution filenames identify this experiment but compatibility metadata retains the existing server/mod protocol versions.

### Multi-version source isolation

The shared port generator consumes the stock NeoForge 1.21.1 src/main/java tree to produce 1.21.4, 1.21.5 and 1.21.8. Keep that tree stock. The explicit 1.21.1 target substitutes only matching paths from src/sightplaneClient/java and validates each selection before check; other generated targets never see that overlay. Do not add direct imports to the generator input or turn an optional visual feature into a build dependency for unrelated targets.
