# QShop 26.2, 26.3 and 26.4 Beta targets

This is the 2.3.3-beta.1 line for six new targets. Its base is
`f1b9543`, including the separate fitting/scrolling F8 positions and the later
trade dialog and label work. Use a new world per loader and Minecraft version.
Never use an existing player's game directory for smoke tests.

| Minecraft | Fabric API (Loader 0.20.1) | NeoForge | JEI compile API | Client pack |
|---|---|---|---|---|
| 26.2 | 0.161.2+26.2 | 26.2.0.95 | 30.48.0.244 | 88.0 |
| 26.3 | 0.169.4+26.3 | 26.3.0.118 | 31.25.0.136 | 97.1 |
| 26.4 | 0.169.4+26.4 | 26.4.0.31-beta | 32.3.0.7 | 104.0 |

## Build and verify

Use JDK 25 and the wrapper in each `platforms/<loader>-<minecraft>` folder.
For the tested NeoForge binary-patch workflow set the process environment
variable `CI=true` before starting Gradle. Plain Minecraft source recompilation
may hit an upstream HolderSet access issue. The repository root Gradle build
does not build these six targets.

```powershell
# From the desired target directory in an isolated shell
$env:CI = 'true'
.\gradlew.bat check --no-daemon --max-workers=2
```

JEI is compile-only. The default repository is the JEI Maven; an optional
`-PqshopJeiLocalRepo=file:///...` can select a verified Maven mirror without
embedding any of its binaries. There are no KubeJS/FTB provider dependencies
for these targets. The Java-only callback hooks remain available to addons.
Ordinary trades work without optional mods. Unverifiable quest or stage
gates must refuse settlement. Do not advertise provider support based on
compilation or the presence of a callback.

`check` executes seven Java 17 shared-logic suites and inspects the produced
JAR (identity, bytecode, resources, native inventory API and absence of QA
or unsupported provider payloads). It does not boot Minecraft. Pass the exact
same-loader, same-game JAR from `build/libs/` to the two matching addon projects.

## Code map

- `common/src/main` stays Java 17. Legacy per-loader sources remain untouched.
- `platforms/shared-26x/sources.gradle` selects shared files from the original
  loader adapters and resolves an explicit precedence order for overrides.
  `both` and loader-specific overrides apply first; `since-26.3`, exact-game
  and exact-loader/game overrides are selected only where necessary.
- `adapt-sdl.gradle` applies only to 26.3 and 26.4. It translates 29
  comparisons in seven GUI source files to the target's own `InputConstants`
  before frame adaptation. Mouse events retain the native button: left/right
  are 0/1 on 26.2 and 1/3 on SDL; middle remains 2. The keyboard's first
  field is the physical key for comparisons. Preserve the secondary field
  when forwarding events. Escape is 256 vs 41; V is 86 vs 25.
  `check` validates the adapter footprint and scans effective GUI and JEI
  compile inputs for legacy numeric input comparisons. The 26.2 development JARs were
  byte-identical to the pre-SDL-fix baseline `9a1532ce`.
- `adapt-26.4.gradle` adapts the named GUI frame and command registration
  signatures without editing checked-in 26.2/26.3 sources. Always test
  a dedicated server, since unsupported Brigadier arguments, permissions
  or suggestions can pass compilation and fail during command registration.
- NeoForge uses `ResourceHandler<ItemResource>`. Capacity/stock probes abort
  their own transactions. Actual item debits and credits share one root
  transaction. Fabric retains its native `Storage<ItemVariant>` API.
- NeoForge keeps offline wallets in native player data, so a UUID with no
  player file cannot be used to create an offline account. Fabric uses world data.

## Runtime verification boundary

Dedicated developer servers with no optional mods were exercised using
synthetic server-side players and separate local test worlds. Tests checked
the starter shop, partial sell, multi-unit buy, barter, full inventory refusal,
insufficient balance, absent requirements providers and same-world restart.
For NeoForge the probe also saved through native player storage before
offline operations. The probe is external to all generated mod JARs.

Separate integrated client/server tests covered all six targets in English
and 26.4 Fabric in Simplified Chinese with the matching Sell Box and
Requester development builds. They exercised trades, addon menus and
input. These are not exhaustive F8, GUI scaling or optional JEI tests.
Do not pair NeoForge 26.4.0.31-beta with Jade 26.4.1: we observed Jade
fail at startup in this combination. Neither addon is required for QShop.
