# QShop × CobbleDollars — NeoForge 1.21.1 preview

- Install this QShop JAR on client and server, replacing the previous QShop JAR.
- Install CobbleDollars 2.0.0+Beta-6.1+1.21.1, Cobblemon, and Kotlin for Forge normally. No bundled third-party JAR, no Lightman's Currency.
- In the **server's** config/qshop-common.toml, set:

      [compat]
      cobbleDollars = true

  Restart the server. Select currency **CobbleDollars** / ID **cobbledollars_native** in the shop. No currencies.json entry or separate QShop wallet is needed. The feature is off by default; client configuration does not override the server.

The native **player balance** is authoritative. QShop still controls prices, item delivery, requirements and purchase limits, and uses ordinary integer prices. Balance changes are forwarded on their native data change within the next server tick; multiple writes in the same tick may collapse to the final balance. Spawning in, returning to a world and opening a shop read the current balance. No data is copied between currencies.

The existing NeoForge 1.21.1 Sell Box and Requester use the same QShop currency API. This preview does not settle the external currency while the owner is offline. One old addon technique is to set back a numeric snapshot; QShop only accepts that kind of silent rollback when it matches the changes in its same-tick settlement. A stale or unmatched rollback is refused and logged instead of overwriting CobbleDollars.

The bridge enforces exact non-negative integers through 9,007,199,254,740,991, the maximum safe integer for the existing binary-compatible QShop API. Larger balances are not rounded into QShop. The UI shows them as unavailable, and QShop does not touch those balances. CobbleDollars itself is not subject to this QShop limit.

When the provider is not installed, doesn't match the pinned ABI, or is disabled, native-currency sales are blocked; ordinary QShop currencies continue independently. The ID cobbledollars_native is reserved. If it already exists as a local user-defined currency, preserve its files and rename it before enabling the native currency, rather than reusing that balance.

This is a test build. Test first on a backup or throwaway instance. External-currency FTB quest rewards, offline automation, and other game/loaders aren't part of this preview.
