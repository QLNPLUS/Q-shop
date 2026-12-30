# Requester visibility

QShop shop JSON supports the optional **requesterVisibility** setting at the shop, tab and trade-entry levels. It does not change the normal QShop or JEI visibility settings.

- **INHERIT** (omitted by default): use the ancestor policy. Without any hidden ancestor the offer is eligible, keeping existing unguarded shops available.
- **SHOWN**: eligible at this level. It cannot override a hidden shop or tab, or a native requirement.
- **HIDDEN**: unavailable in Requester; a hidden shop or tab hides every descendant. Unknown or malformed values fail closed.

## Set it on the server

Use an operator/game-master account (permission level 2 in Forge 1.20.1, NeoForge 1.21.1 and Fabric 1.20.1; the equivalent GAMEMASTERS permission in NeoForge 26.1.2), or the server console. All indexes below are **zero-based** and are the actual persisted tab/entry positions, not their positions in any filtered view.

| Scope | Example |
| --- | --- |
| Shop | **/qshop requester visibility starter shop hidden** |
| Second tab | **/qshop requester visibility starter tab 1 hidden** |
| Third entry in second tab | **/qshop requester visibility starter entry 1 2 shown** |

Use **inherit** to remove an explicit setting. The last example does not make the entry visible while its tab remains hidden. The command updates the active world’s existing **world/serverconfig/qshop/shops/*.json** file (including a legacy filename if that is the loaded source). Settings can also be edited in JSON and applied with the existing QShop reload command or a normal server restart. Existing creative shop/tab/entry dialogs do not have a separate Requester setting control; JSON and the operator command are the authoring options. The normal editor packets were not changed.

## What players can choose

The matching Forge Requester pilot uses QShop’s filtered native shop list and tab/offer grid as a **selector only**. Clicking an offer selects its stable shop/tab/entry IDs; it does not trade, open the ordinary confirmation dialog or expose editor controls. Closing or cancelling uses the addon's return path, not the ordinary trade flow. The server rechecks live access before saving a selection or auto-trading, so a previously configured offer can become unavailable without deleting its configuration. Sent descriptions, icons and quantities belong to eligible rows only; no hidden offer, raw command, requirement ID or another player's balance is in the picker payload. Dynamic display amounts are base values, not live transaction quotes.

Required quests and stages apply at both tab and entry levels, even where ordinary QShop can show a locked card. For a separate editor and machine owner, selection is restricted to what both can access. Automatic work evaluates the **owner**, not the last viewer or editor. When the owner is offline, unguarded offers remain eligible. FTB Quests-only gates can also keep working: the server reads the owner’s current effective FTB team by UUID, then checks already loaded quest progress from that same server. This neither creates teams or progress nor uses a remembered grant. Unknown teams, quests, unavailable providers or invalid progress pause the offer. Stage requirements still require the live owner: KubeJS can override its backing store, GameStages allows listeners to override the result of a native check, and no supported offline authority is established for AStages. Saved vanilla tags and last-known true results do not grant authority. Exhausted known positive purchase limits stay out of the picker; transaction limits, balances, item availability, output capacity and live prices are still validated as transaction conditions.

The setting and server access helper are present across the four QShop targets. The native picker integration is the Forge 1.20.1 prototype. Use it with the matching Requester implementation. Older released Requester builds do not understand this setting, in particular their private offline execution path cannot be stopped by upgrading only QShop. This change does not publish or update any release.
