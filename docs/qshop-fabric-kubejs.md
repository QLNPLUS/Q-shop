# KubeJS on Fabric 1.20.1 (development)

The optional KubeJS 6 plugin is in QShop itself; use the Fabric KubeJS, Rhino and Architectury packages for Minecraft 1.20.1. No scripts, libraries or test hooks need to be installed to run ordinary QShop. The already published QShop 2.3.0 Fabric file predates this integration.

The script surface follows the Forge 1.20.1 builder-first [QShop KubeJS reference](../KUBEJS_WIKI.md) and [中文参考](../KUBEJS_WIKI_CN.md). Use server scripts for mutations. Register event listeners at script load. If you seed shops with a script after world start, do so after QShop has loaded the world (e.g. on the first server tick), and use a stable shop ID and an existence check.

* `QShop` supplies shop, tab and entry builders, currencies and wallets, trade limits, dynamic volumes/prices and refresh operations.
* `QShopEvents.beforeTrade` is cancelable. A canceled trade does not charge or fire `afterTrade`.
* `QShopEvents.afterTrade` includes actual paid/reward amounts. `QShopEvents.currencyChanged` reports online-player changes. An offline owner need not have a live player/event object.
* Fabric stores per-player limits in QShop's world wallet ledger, not Forge capabilities. Clearing a limit resets that entry's counts for existing online/offline UUIDs without creating player records.
* For FTB quests, online KubeJS stages and offline Requester behavior see [quest integrations](qshop-fabric-quest-integrations.md).

A repeatable fixture is in `platforms/fabric-1.20.1/src/test/fixtures/kubejs/server_scripts/qshop_smoke.js`. Copy it only into the KubeJS server scripts of a fresh isolated world with the default `coins` currency. The log must show `QShop Fabric KubeJS fixture PASS`. It uses a native Fabric test player to exercise production settlement, not a GUI click.
